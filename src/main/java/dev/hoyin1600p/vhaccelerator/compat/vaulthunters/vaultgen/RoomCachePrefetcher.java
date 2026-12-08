package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import iskallia.vault.core.Version;
import iskallia.vault.core.data.key.TemplateKey;
import iskallia.vault.core.random.ChunkRandom;
import iskallia.vault.core.util.RegionPos;
import iskallia.vault.core.vault.Vault;
import iskallia.vault.core.vault.VaultLevel;
import iskallia.vault.core.vault.VaultUtils;
import iskallia.vault.core.vault.WorldManager;
import iskallia.vault.core.world.generator.GridGenerator;
import iskallia.vault.core.world.generator.VaultGenerator;
import iskallia.vault.core.world.generator.layout.ClassicVaultLayout;
import iskallia.vault.core.world.generator.layout.GridLayout;
import iskallia.vault.core.world.generator.layout.VaultGridLayout;
import iskallia.vault.core.world.generator.layout.VaultLayout;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import iskallia.vault.core.world.template.context.TemplatePoolContext;
import iskallia.vault.core.world.template.data.TemplateEntry;
import iskallia.vault.core.world.template.data.TemplatePool;
import iskallia.vault.init.ModConfigs;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Read-only asynchronous room-template prefetcher run immediately before
 * {@code RoomCache.initServer} begins its sequential grid resolution loop.
 *
 * <p>Uses a local throwaway {@link ChunkRandom} per cell matching
 * {@code DiscoveredRoomStat.getCachedRoomTemplate}'s exact seed formula, never mutates the
 * {@link Vault}, {@code PortalLogic}, or {@code ConcurrentGridCache}, and never fires layout
 * events. Submitting all selected root {@link StructureTemplate}s asynchronously before
 * {@code RoomCache.initServer} loops allows all worker threads on
 * {@code StructureTemplate.LAZY_LOADING_EXECUTOR} to decode {@code .nbt} files concurrently
 * instead of serializing behind one {@code CompletableFuture.get()} per room.</p>
 */
public final class RoomCachePrefetcher {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final long ROOM_SEED_SALT = 1234567890L;
    private static final int MAX_LEVEL_LOCK_RETRIES = 10;

    private RoomCachePrefetcher() {
    }

    public static void prefetchVaultRooms(Vault vault) {
        if (vault == null || VaultUtils.isCakeVault(vault)) {
            return;
        }
        boolean recordTiming = VaultGenDiagnostics.isEnabled() || BootstrapDebugDiagnostics.enabled();
        long startNanos = recordTiming ? System.nanoTime() : 0L;
        int submitted = 0;
        int resolvedRadius = -1;
        try {
            WorldManager worldManager = vault.get(Vault.WORLD);
            if (worldManager == null) {
                return;
            }
            VaultGenerator rawGenerator = worldManager.get(WorldManager.GENERATOR);
            if (!(rawGenerator instanceof GridGenerator generator)) {
                return;
            }
            GridLayout rawLayout = generator.get(GridGenerator.LAYOUT);
            if (!(rawLayout instanceof ClassicVaultLayout classic)) {
                return;
            }
            Integer cellXObj = generator.get(GridGenerator.CELL_X);
            Integer cellZObj = generator.get(GridGenerator.CELL_Z);
            Version version = vault.get(Vault.VERSION);
            Long seedObj = vault.get(Vault.SEED);
            if (cellXObj == null || cellZObj == null || version == null || seedObj == null) {
                return;
            }

            int cellX = cellXObj;
            int cellZ = cellZObj;
            long seed = seedObj;
            VaultLevel levelObj = vault.get(Vault.LEVEL);
            int vaultLevel = levelObj != null ? levelObj.get() : 0;
            int radius = VaultUtils.getVaultRadius((VaultGridLayout) classic, vault);
            if (radius < 0) {
                return;
            }
            resolvedRadius = radius;

            Set<StructureTemplate> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int rx = -radius; rx <= radius; rx++) {
                for (int rz = -radius; rz <= radius; rz++) {
                    RegionPos region = RegionPos.of(rx, rz, cellX, cellZ);
                    VaultLayout.PieceType type = classic.getType(vault, region);
                    if (type == null) {
                        continue;
                    }
                    boolean isRoomOrStart = type == VaultLayout.PieceType.ROOM || type.isStart();
                    boolean isSpawnTunnel = !isRoomOrStart
                            && (Math.abs(rx) + Math.abs(rz) == 1)
                            && (type == VaultLayout.PieceType.TUNNEL_X || type == VaultLayout.PieceType.TUNNEL_Z);
                    if (!isRoomOrStart && !isSpawnTunnel) {
                        continue;
                    }

                    ChunkRandom random = ChunkRandom.any();
                    random.setRegionSeed(seed, rx, rz, ROOM_SEED_SALT);
                    TemplatePool pool = classic.getTemplatePool(type, vault, region, random);
                    if (pool == null) {
                        continue;
                    }

                    TemplatePoolContext ctx = TemplatePoolContext.of(vault)
                            .setRegion(region)
                            .setPieceType(type);
                    TemplateEntry entry = pool.getRandomFlat(version, random, ctx).orElse(null);
                    if (type == VaultLayout.PieceType.ROOM
                            && entry != null
                            && ModConfigs.ROOM_LEVEL_LOCK != null) {
                        int attempts = 0;
                        while (entry != null
                                && entry.getTemplate() != null
                                && !ModConfigs.ROOM_LEVEL_LOCK.isAllowed(entry.getTemplate().getId(), vaultLevel)
                                && attempts < MAX_LEVEL_LOCK_RETRIES) {
                            entry = pool.getRandomFlat(version, random, ctx).orElse(null);
                            attempts++;
                        }
                    }

                    if (entry == null) {
                        continue;
                    }
                    TemplateKey key = entry.getTemplate();
                    if (key == null) {
                        continue;
                    }
                    Template template = key.get(version);
                    if (template instanceof StructureTemplate structureTemplate
                            && structureTemplate instanceof StructureTemplatePrefetchAccess prefetchAccess
                            && seen.add(structureTemplate)) {
                        var future = prefetchAccess.vha$prefetchAsync();
                        if (JigsawTemplatePrefetcher.isEnabled()) {
                            future.thenRun(() -> JigsawTemplatePrefetcher
                                    .prefetchChildrenFromLoadedTemplate(structureTemplate, version));
                        }
                        submitted++;
                    }
                }
            }
        } catch (RuntimeException failure) {
            LOGGER.debug("RoomCache template prefetch skipped cleanly after runtime exception", failure);
        } finally {
            if (startNanos != 0L && submitted > 0) {
                VaultGenDiagnostics.recordRoomCachePrefetch(submitted, resolvedRadius, System.nanoTime() - startNanos);
            }
        }
    }
}
