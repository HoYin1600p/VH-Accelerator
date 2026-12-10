package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.core.world.data.tile.PartialBlock;
import iskallia.vault.core.world.data.tile.PartialBlockState;
import iskallia.vault.core.world.data.tile.PartialTile;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Fail-safe, zero-overhead bridge for {@code iskallia.vault.core.vault.wave.LegacySpawnerTiles}
 * introduced in Vault Hunters {@code 22.0.1-remastered.7271}, which upgrades legacy
 * {@code ispawner:spawner} tiles in structure templates to {@code the_vault:vault_spawner}.
 *
 * <p>On pre-7271 Vault builds where {@code LegacySpawnerTiles} does not exist, every check
 * short-circuits to a single constant boolean with zero allocations or reflection calls.
 * When {@code LegacySpawnerTiles} is present, {@link #mayUpgradeState(PartialBlockState)}
 * pre-filters palette entries once per template (allocating a fresh {@code PartialBlock} per
 * palette check, matching stock Vault and avoiding any concurrent {@code getRegistryIndex()}
 * memoization race) so non-spawner tiles incur zero {@code MethodHandle} dispatch. If
 * {@code LegacySpawnerTiles} is present on the classpath (or fails to load with a
 * {@link LinkageError}) and {@code upgrade(PartialTile)} cannot be bound, {@link #isFailClosed()}
 * returns {@code true} so callers fall back to stock {@code StructureTemplate} loading rather than
 * silently skipping spawner upgrades.</p>
 */
public final class LegacySpawnerTileBridge {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");

    static final String LEGACY_SPAWNER_TILES_CLASS =
            "iskallia.vault.core.vault.wave.LegacySpawnerTiles";
    static final String LEGACY_SPAWNER_DATA_CLASS =
            "iskallia.vault.core.vault.wave.LegacySpawnerData";
    private static final String PARTIAL_TILE_CLASS =
            "iskallia.vault.core.world.data.tile.PartialTile";

    private static final MethodType OBJECT_UNARY =
            MethodType.methodType(Object.class, Object.class);

    private static final LegacySpawnerTileBridge DEFAULT = probeDefault();

    private final boolean declared;
    private final boolean available;
    private final MethodHandle upgradeHandle;
    private final Predicate<Object> stateFilter;

    private LegacySpawnerTileBridge(
            boolean declared,
            MethodHandle upgradeHandle,
            Predicate<Object> stateFilter) {
        MethodHandle validHandle = adaptUpgradeHandle(upgradeHandle);
        this.declared = declared;
        this.upgradeHandle = validHandle;
        this.available = validHandle != null;
        this.stateFilter = this.available ? stateFilter : null;
    }

    /** Package-private factory for unit tests without runtime Vault classes. */
    static LegacySpawnerTileBridge forTest(
            boolean declared,
            MethodHandle upgradeHandle,
            Predicate<Object> stateFilter) {
        return new LegacySpawnerTileBridge(declared, upgradeHandle, stateFilter);
    }

    private static LegacySpawnerTileBridge probeDefault() {
        boolean declared = false;
        MethodHandle handle = null;
        Predicate<Object> filter = null;
        try {
            ClassLoader loader = LegacySpawnerTileBridge.class.getClassLoader();
            Class<?> tilesClass;
            try {
                tilesClass = Class.forName(LEGACY_SPAWNER_TILES_CLASS, false, loader);
                declared = true;
            } catch (ClassNotFoundException absent) {
                return new LegacySpawnerTileBridge(false, null, null);
            } catch (RuntimeException | LinkageError broken) {
                // Class exists or failed verification/linking; treat as declared so loaders fail closed.
                declared = true;
                LOGGER.warn(
                        "LegacySpawnerTiles probe failed with {}; falling back to stock StructureTemplate loading",
                        broken.getClass().getSimpleName(),
                        broken
                );
                return new LegacySpawnerTileBridge(true, null, null);
            }

            try {
                Class<?> partialTileClass = Class.forName(PARTIAL_TILE_CLASS, false, loader);
                MethodType expectedType = MethodType.methodType(partialTileClass, partialTileClass);
                handle = MethodHandles.publicLookup().findStatic(tilesClass, "upgrade", expectedType);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                handle = null;
                LOGGER.warn(
                        "LegacySpawnerTiles class detected but upgrade(PartialTile) could not be bound; "
                                + "falling back to stock StructureTemplate loading",
                        failure
                );
            }

            if (handle != null) {
                filter = probeLegacySpawnerFilter(loader);
                LOGGER.info("LegacySpawnerTiles bridge active (declared=true, active=true, prefilter={})",
                        filter != null);
            }
        } catch (RuntimeException | LinkageError unexpected) {
            declared = true;
            handle = null;
            filter = null;
            LOGGER.warn(
                    "Unexpected failure probing LegacySpawnerTiles; falling back to stock StructureTemplate loading",
                    unexpected
            );
        }
        return new LegacySpawnerTileBridge(declared, handle, filter);
    }

    private static Predicate<Object> probeLegacySpawnerFilter(ClassLoader loader) {
        try {
            Class<?> dataClass = Class.forName(LEGACY_SPAWNER_DATA_CLASS, true, loader);
            Field idField = dataClass.getField("LEGACY_SPAWNER_ID");
            if (!Modifier.isStatic(idField.getModifiers())
                    || !ResourceLocation.class.isAssignableFrom(idField.getType())) {
                return null;
            }
            Object value = idField.get(null);
            if (value instanceof ResourceLocation id) {
                // Allocate a fresh PartialBlock per palette entry (matching stock LegacySpawnerTiles.upgrade)
                // to avoid sharing a single PartialBlock across parallel template loads.
                return stateObj -> stateObj instanceof PartialBlockState state
                        && state.getBlock() != null
                        && PartialBlock.of(id).isSubsetOf(state.getBlock());
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Optional fast-path pre-filter only; falling back to null still invokes upgrade() safely.
        }
        return null;
    }

    private static MethodHandle adaptUpgradeHandle(MethodHandle handle) {
        if (handle == null) {
            return null;
        }
        MethodType type = handle.type();
        if (type.parameterCount() != 1
                || type.returnType().isPrimitive()
                || type.parameterType(0).isPrimitive()
                || type.returnType() != type.parameterType(0)) {
            return null;
        }
        return handle.asType(OBJECT_UNARY);
    }

    public static boolean isDeclared() {
        return DEFAULT.declared;
    }

    public static boolean isActive() {
        return DEFAULT.available;
    }

    /**
     * Returns {@code true} when {@code LegacySpawnerTiles} exists on the runtime classpath
     * (meaning Vault expects legacy spawner upgrades during template loading) but
     * {@code upgrade(PartialTile)} could not be bound. Callers must fall back to stock Vault
     * template loading when this returns {@code true}.
     */
    public static boolean isFailClosed() {
        return DEFAULT.isUnavailableWhenDeclared();
    }

    public static boolean mayUpgradeState(PartialBlockState state) {
        return DEFAULT.stateMayUpgrade(state);
    }

    public static PartialTile upgrade(PartialTile tile) {
        return (PartialTile) DEFAULT.upgradeObject(tile);
    }

    boolean isDeclaredInstance() {
        return this.declared;
    }

    boolean isAvailableInstance() {
        return this.available;
    }

    boolean isUnavailableWhenDeclared() {
        return this.declared && !this.available;
    }

    boolean hasPalettePreFilter() {
        return this.stateFilter != null;
    }

    boolean stateMayUpgrade(Object state) {
        if (!this.available || state == null) {
            return false;
        }
        return this.stateFilter == null || this.stateFilter.test(state);
    }

    Object upgradeObject(Object tile) {
        if (!this.available || tile == null) {
            return tile;
        }
        try {
            return this.upgradeHandle.invokeExact(tile);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException("LegacySpawnerTiles.upgrade failed", t);
        }
    }
}
