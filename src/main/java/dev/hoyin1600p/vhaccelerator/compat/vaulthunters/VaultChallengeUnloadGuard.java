package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import iskallia.vault.core.world.storage.VirtualWorld;
import iskallia.vault.world.data.ChallengeData;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

/**
 * Prevents Vault Hunters challenge managers from ticking against a deregistered, deleting, or
 * closed {@link VirtualWorld}.
 *
 * <p>When a Vault {@link VirtualWorld} unloads at {@code TickEvent.Phase.START},
 * {@code VirtualWorlds.unload} removes it from {@code server.levels} and calls
 * {@code world.close()} (closing its {@code ChunkMap} mailboxes and {@code IOWorker}), without
 * detaching active {@link ChallengeManager} listeners first. At {@code TickEvent.Phase.END},
 * {@code CommonEvents.SERVER_TICK} can fire before {@code ChallengeData.onServerTick} and tick
 * managers such as {@code EliteChallengeManager} against the closed world, permanently stalling
 * {@code ServerChunkCache.getChunk} in {@code BlockableEventLoop.managedBlock} until watchdog
 * kills the server. The same deadlock also loops on reboot if saved managers in
 * {@code the_vault_Challenges.dat} re-attach to a {@link VirtualWorld} queued for deletion.</p>
 *
 * <p>It also guards {@code onServerStart} attaches, detaches listeners on
 * {@code ServerStoppedEvent} (needed on Vault builds before {@code 22.0.1-remastered.7249} /
 * {@code 3.22.2.7276}, and safe and idempotent on all Vault builds), and guards delayed animation
 * and raid hatch tasks.</p>
 */
public final class VaultChallengeUnloadGuard {
    private static final int MAX_LOGGED_DIMENSIONS = 256;
    private static final Set<String> LOGGED_REJECTIONS = ConcurrentHashMap.newKeySet();
    private static final AtomicLong PURGED_ON_START = new AtomicLong();
    private static final AtomicLong DETACHED_ON_UNLOAD = new AtomicLong();
    private static final AtomicLong STALE_TICKS_BLOCKED = new AtomicLong();
    private static final AtomicLong ATTACHES_REJECTED = new AtomicLong();
    private static volatile boolean unregisterZoneResolved;
    private static volatile Method unregisterZoneMethod;

    private VaultChallengeUnloadGuard() {
    }

    public static boolean isWorldActiveForChallenge(ServerLevel world) {
        boolean markedForDeletion = world instanceof VirtualWorld virtualWorld
                && virtualWorld.isMarkedForDeletion();
        return VaultChallengeUnloadPolicy.isWorldActive(world, markedForDeletion);
    }

    public static boolean shouldRejectAttach(ServerLevel world, ChallengeManager manager) {
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled()) {
            return false;
        }
        if (isWorldActiveForChallenge(world)) {
            return false;
        }
        boolean markDeleted = VaultChallengeUnloadPolicy.shouldMarkDeletedOnInactiveWorld(world);
        if (markDeleted && manager != null) {
            manager.setDeleted(true);
        }
        ATTACHES_REJECTED.incrementAndGet();
        String dimName = dimensionName(world);
        String reason = markDeleted
                ? "world is inactive/deleting"
                : "server is stopping/inactive or world is null; room not deleted";
        if (markFirstRejection(dimName)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][VaultCompat] Skipped attaching ChallengeManager {} to world {} ({})",
                    manager != null ? manager.getUuid() : "null",
                    dimName,
                    reason);
        } else {
            VHAccelerator.LOGGER.debug(
                    "[VHA][VaultCompat] Skipped attaching ChallengeManager {} to world {} ({})",
                    manager != null ? manager.getUuid() : "null",
                    dimName,
                    reason);
        }
        return true;
    }

    public static boolean shouldSkipInactiveWorldAction(ServerLevel world, String source) {
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled() || isWorldActiveForChallenge(world)) {
            return false;
        }
        recordBlockedAnimationAction(world, source);
        return true;
    }

    public static Runnable wrapWorldTask(ServerLevel world, Runnable task, String source) {
        return VaultChallengeUnloadPolicy.wrapWorldTask(
                VHAcceleratorConfig::fixVaultChallengeUnloadHangEnabled,
                () -> isWorldActiveForChallenge(world),
                () -> recordBlockedAnimationAction(world, source),
                task);
    }

    public static TickTask wrapWorldTickTask(ServerLevel world, TickTask task, String source) {
        return VaultChallengeUnloadPolicy.wrapTickTask(
                VHAcceleratorConfig::fixVaultChallengeUnloadHangEnabled,
                () -> isWorldActiveForChallenge(world),
                () -> recordBlockedAnimationAction(world, source),
                task);
    }

    public static BiConsumer<UUID, ChallengeManager> wrapServerStartAttach(
            MinecraftServer server,
            BiConsumer<UUID, ChallengeManager> original) {
        return VaultChallengeUnloadPolicy.wrapServerStartAttach(
                VHAcceleratorConfig::fixVaultChallengeUnloadHangEnabled,
                () -> VaultChallengeUnloadPolicy.isServerActive(server),
                manager -> {
                    ServerLevel world = worldOf(server, manager);
                    return world == null || shouldRejectAttach(world, manager);
                },
                original);
    }

    private static ServerLevel worldOf(MinecraftServer server, ChallengeManager manager) {
        return manager != null && manager.dimension != null ? server.getLevel(manager.dimension) : null;
    }

    private static String dimensionName(ServerLevel world) {
        return world != null ? world.dimension().location().toString() : "null";
    }

    private static void recordBlockedAnimationAction(ServerLevel world, String source) {
        String dimName = dimensionName(world);
        if (markFirstRejection(source + ":" + dimName)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][VaultCompat] Skipped {} on inactive/closing dimension {}", source, dimName);
        } else {
            VHAccelerator.LOGGER.debug(
                    "[VHA][VaultCompat] Skipped {} on inactive/closing dimension {}", source, dimName);
        }
    }

    private static boolean markFirstRejection(String key) {
        if (LOGGED_REJECTIONS.size() >= MAX_LOGGED_DIMENSIONS) {
            LOGGED_REJECTIONS.clear();
        }
        return LOGGED_REJECTIONS.add(key);
    }

    public static Consumer<TickEvent.ServerTickEvent> wrapServerTickListener(
            ChallengeManager manager,
            ServerLevel world,
            Consumer<TickEvent.ServerTickEvent> original) {
        return VaultChallengeUnloadPolicy.wrapTick(
                VHAcceleratorConfig::fixVaultChallengeUnloadHangEnabled,
                () -> manager == null || manager.isDeleted(),
                () -> isWorldActiveForChallenge(world),
                () -> detachStaleManager(manager, world),
                original);
    }

    public static void onServerStarting(ServerStartingEvent event) {
        LOGGED_REJECTIONS.clear();
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled()) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null || server.overworld() == null) {
            return;
        }
        try {
            Map<UUID, ChallengeManager> managers = managersOf(ChallengeData.get(server));
            if (managers == null) {
                return;
            }
            int purged = purgeStaleManagers(server, managers);
            if (purged > 0) {
                PURGED_ON_START.addAndGet(purged);
                VHAccelerator.LOGGER.info(
                        "[VHA][VaultCompat] Purged {} orphaned ChallengeManager(s) on server start for missing/deleting Vault dimensions",
                        purged);
            }
        } catch (RuntimeException failure) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][VaultCompat] Skipped server-start ChallengeData purge: {}",
                    failure.toString());
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        LOGGED_REJECTIONS.clear();
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled()) {
            return;
        }
        MinecraftServer server = event != null ? event.getServer() : null;
        if (server == null || server.overworld() == null) {
            return;
        }
        try {
            ChallengeData data = ChallengeData.get(server);
            Map<UUID, ChallengeManager> managers = managersOf(data);
            if (managers == null) {
                return;
            }
            // Release listeners only: the saved managers are live challenge rooms.
            int detached = VaultChallengeUnloadPolicy.detachAllWithoutRemoving(
                    managers, VaultChallengeUnloadGuard::safeDetachOnly);
            if (detached > 0) {
                VHAccelerator.LOGGER.info(
                        "[VHA][VaultCompat] Detached {} ChallengeManager(s) on server stop",
                        detached);
            }
        } catch (RuntimeException failure) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][VaultCompat] Skipped server-stop ChallengeData detach: {}",
                    failure.toString());
        }
    }

    static int purgeStaleManagers(MinecraftServer server, Map<UUID, ChallengeManager> managers) {
        if (!VaultChallengeUnloadPolicy.isServerActive(server)) {
            return 0;
        }
        return VaultChallengeUnloadPolicy.detachMatching(
                managers,
                manager -> {
                    ServerLevel world = worldOf(server, manager);
                    return manager.isDeleted() || !isWorldActiveForChallenge(world);
                },
                manager -> {
                    ServerLevel world = worldOf(server, manager);
                    manager.setDeleted(true);
                    if (VaultChallengeUnloadPolicy.shouldCallOnRemoveOnBootPurge(world)) {
                        safeRemoveAndDetach(server, manager);
                    } else {
                        safeUnregisterZoneAndDetach(server, manager);
                    }
                });
    }

    public static void onServerWorldUnload(ServerLevel unloadingLevel) {
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled()) {
            return;
        }
        if (!VaultChallengeUnloadPolicy.shouldDetachOnWorldUnload(unloadingLevel)) {
            return;
        }
        MinecraftServer server = unloadingLevel.getServer();
        if (server == null || server.overworld() == null) {
            return;
        }
        ChallengeData data = ChallengeData.get(server);
        Map<UUID, ChallengeManager> managers = managersOf(data);
        if (managers == null) {
            return;
        }
        Set<UUID> affectedPlayers = new HashSet<>();
        int detached = detachManagersForDimension(
                server,
                unloadingLevel.dimension(),
                managers,
                affectedPlayers);
        if (detached > 0) {
            DETACHED_ON_UNLOAD.addAndGet(detached);
            for (UUID playerId : affectedPlayers) {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null) {
                    try {
                        data.sendUpdatesToClient(player);
                    } catch (RuntimeException ignored) {
                        // Best-effort HUD refresh during dimension unload.
                    }
                }
            }
            VHAccelerator.LOGGER.info(
                    "[VHA][VaultCompat] Detached {} ChallengeManager(s) before closing dimension {}",
                    detached,
                    unloadingLevel.dimension().location());
        }
    }

    static Map<UUID, ChallengeManager> managersOf(ChallengeData data) {
        if (data instanceof ChallengeDataManagersAccess access) {
            return access.vhaccelerator$getChallengeManagers();
        }
        return null;
    }

    static int detachManagersForDimension(
            MinecraftServer server,
            ResourceKey<Level> unloadingDimension,
            Map<UUID, ChallengeManager> managers,
            Set<UUID> affectedPlayers) {
        if (unloadingDimension == null) {
            return 0;
        }
        return VaultChallengeUnloadPolicy.detachMatching(
                managers,
                manager -> unloadingDimension.equals(manager.dimension),
                manager -> {
                    if (affectedPlayers != null && manager.players != null) {
                        affectedPlayers.addAll(manager.players);
                    }
                    manager.setDeleted(true);
                    safeRemoveAndDetach(server, manager);
                });
    }

    private static void detachStaleManager(ChallengeManager manager, ServerLevel world) {
        STALE_TICKS_BLOCKED.incrementAndGet();
        boolean markDeleted = VaultChallengeUnloadPolicy.shouldMarkDeletedOnInactiveWorld(world);
        if (manager != null) {
            if (markDeleted) {
                manager.setDeleted(true);
            }
            try {
                manager.onDetach();
            } catch (RuntimeException failure) {
                VHAccelerator.LOGGER.warn(
                        "[VHA][VaultCompat] Error detaching stale ChallengeManager {}: {}",
                        manager.getUuid(),
                        failure.toString());
            }
        }
        VHAccelerator.LOGGER.info(
                markDeleted
                        ? "[VHA][VaultCompat] Blocked stale ChallengeManager {} tick on unloaded/closing dimension {}"
                        : "[VHA][VaultCompat] Detached ChallengeManager {} listeners without deleting the room"
                                + " (server stopping/inactive or world is null), dimension {}",
                manager != null ? manager.getUuid() : "null",
                dimensionName(world));
    }

    private static void safeRemoveAndDetach(MinecraftServer server, ChallengeManager manager) {
        if (server != null) {
            try {
                manager.onRemove(server);
            } catch (RuntimeException ignored) {
                // Best-effort zone/controller cleanup during unload or boot purge.
            }
        }
        safeDetachOnly(manager);
    }

    private static void safeUnregisterZoneAndDetach(MinecraftServer server, ChallengeManager manager) {
        if (server != null && manager != null) {
            Method method = resolveUnregisterZoneMethod();
            if (method != null) {
                try {
                    method.invoke(manager, server);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Best-effort WorldZonesData cleanup without loading chunks in a deleting vault.
                }
            }
        }
        safeDetachOnly(manager);
    }

    private static Method resolveUnregisterZoneMethod() {
        if (!unregisterZoneResolved) {
            Method resolved = null;
            try {
                resolved = ChallengeManager.class.getDeclaredMethod("unregisterZone", MinecraftServer.class);
                resolved.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Unknown Vault build without unregisterZone; step aside cleanly.
            }
            unregisterZoneMethod = resolved;
            unregisterZoneResolved = true;
        }
        return unregisterZoneMethod;
    }

    private static void safeDetachOnly(ChallengeManager manager) {
        try {
            manager.onDetach();
        } catch (RuntimeException ignored) {
            // Best-effort listener release.
        }
    }

    static long purgedOnStartForTests() {
        return PURGED_ON_START.get();
    }

    static long detachedOnUnloadForTests() {
        return DETACHED_ON_UNLOAD.get();
    }

    static long staleTicksBlockedForTests() {
        return STALE_TICKS_BLOCKED.get();
    }

    static long attachesRejectedForTests() {
        return ATTACHES_REJECTED.get();
    }

    static void resetMetricsForTests() {
        LOGGED_REJECTIONS.clear();
        PURGED_ON_START.set(0);
        DETACHED_ON_UNLOAD.set(0);
        STALE_TICKS_BLOCKED.set(0);
        ATTACHES_REJECTED.set(0);
    }
}
