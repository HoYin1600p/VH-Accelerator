package dev.hoyin1600p.vhaccelerator.client.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakFixMetrics;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.lang.reflect.Field;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.world.WorldEvent;

/**
 * Client-side cleanup hooks for Piece 4 mod-specific memory leaks:
 * <ul>
 *   <li>SophisticatedCore {@code ItemStackKey.CACHE}: only cleared on
 *       {@code ServerTickEvent}, causing unbounded growth on multiplayer clients.</li>
 *   <li>Jade {@code mcp.mobius.waila.overlay.RayTracing.INSTANCE.target}: retains
 *       the last {@code EntityHitResult} (and its {@code ClientLevel}) after leaving
 *       a world.</li>
 * </ul>
 */
public final class ModLeakCleanupClient {
    private static final String SOPHISTICATED_ITEM_STACK_KEY =
            "net.p3pp3rf1y.sophisticatedcore.inventory.ItemStackKey";
    private static final String JADE_RAY_TRACING =
            "mcp.mobius.waila.overlay.RayTracing";

    private static volatile boolean sophisticatedResolved;
    private static volatile Map<?, ?> sophisticatedCache;

    private static volatile boolean jadeResolved;
    private static volatile Object jadeInstance;
    private static volatile Field jadeTargetField;

    private ModLeakCleanupClient() {
    }

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getSingleplayerServer() != null) {
            // Singleplayer already fires ServerTickEvent which clears ItemStackKey.CACHE.
            return;
        }
        clearSophisticatedCacheIfNonEmpty();
    }

    public static void onClientWorldUnload(WorldEvent.Unload event) {
        if (!VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            return;
        }
        if (event.getWorld() == null || !event.getWorld().isClientSide()) {
            return;
        }
        clearSophisticatedCacheIfNonEmpty();
        clearJadeRayTracingTarget();
        ModLeakFixMetrics.logSummary("client_world_unload");
    }

    public static void onClientLoggedOut(ClientPlayerNetworkEvent.LoggedOutEvent event) {
        if (!VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            return;
        }
        clearSophisticatedCacheIfNonEmpty();
        clearJadeRayTracingTarget();
    }

    public static int clearSophisticatedCacheIfNonEmpty() {
        return clearCacheMap(resolveSophisticatedCache());
    }

    static int clearCacheMap(Map<?, ?> cache) {
        if (cache == null || cache.isEmpty()) {
            return 0;
        }
        int size = cache.size();
        cache.clear();
        ModLeakFixMetrics.recordSophisticatedClientCacheClear(size);
        return size;
    }

    public static boolean clearJadeRayTracingTarget() {
        resolveJade();
        return clearTargetField(jadeInstance, jadeTargetField);
    }

    static boolean clearTargetField(Object instance, Field targetField) {
        if (instance == null || targetField == null) {
            return false;
        }
        try {
            if (targetField.get(instance) == null) {
                return false;
            }
            targetField.set(instance, null);
            ModLeakFixMetrics.recordJadeTargetClear();
            return true;
        } catch (IllegalAccessException | RuntimeException failure) {
            VHAccelerator.LOGGER.debug(
                    "[VHA][ModLeaks] Could not clear Jade RayTracing.target",
                    failure
            );
            return false;
        }
    }

    private static Map<?, ?> resolveSophisticatedCache() {
        if (!sophisticatedResolved) {
            try {
                Class<?> cls = Class.forName(
                        SOPHISTICATED_ITEM_STACK_KEY,
                        false,
                        ModLeakCleanupClient.class.getClassLoader()
                );
                Field field = cls.getDeclaredField("CACHE");
                field.setAccessible(true);
                Object value = field.get(null);
                if (value instanceof Map<?, ?> map) {
                    sophisticatedCache = map;
                }
            } catch (ClassNotFoundException | NoSuchFieldException | IllegalAccessException | LinkageError ignored) {
                sophisticatedCache = null;
            }
            sophisticatedResolved = true;
        }
        return sophisticatedCache;
    }

    private static void resolveJade() {
        if (jadeResolved) {
            return;
        }
        try {
            Class<?> cls = Class.forName(
                    JADE_RAY_TRACING,
                    false,
                    ModLeakCleanupClient.class.getClassLoader()
            );
            Field instanceField = cls.getDeclaredField("INSTANCE");
            instanceField.setAccessible(true);
            Field targetField = cls.getDeclaredField("target");
            targetField.setAccessible(true);
            Object instance = instanceField.get(null);
            if (instance != null) {
                jadeInstance = instance;
                jadeTargetField = targetField;
            }
        } catch (ClassNotFoundException | NoSuchFieldException | IllegalAccessException | LinkageError ignored) {
            jadeInstance = null;
            jadeTargetField = null;
        }
        jadeResolved = true;
    }
}
