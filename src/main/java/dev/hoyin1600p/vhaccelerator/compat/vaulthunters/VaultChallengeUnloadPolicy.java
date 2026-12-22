package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;

/**
 * Pure lifecycle/guard logic for {@link VaultChallengeUnloadGuard}, kept free of direct
 * {@code iskallia.vault.*} bytecode references so it can be unit-tested directly against
 * Minecraft/Forge classes without Vault Hunters on the test classpath.
 */
final class VaultChallengeUnloadPolicy {
    private VaultChallengeUnloadPolicy() {
    }

    static boolean isServerActive(MinecraftServer server) {
        return server != null && server.isRunning() && !server.isStopped();
    }

    /**
     * Vault's {@code ChallengeData.onServerTick} removes deleted managers and runs their
     * {@code onRemove}, so a world that only looks inactive because the server is stopping must
     * not mark its challenge rooms deleted.
     */
    static boolean shouldMarkDeletedOnInactiveWorld(ServerLevel world) {
        return world != null && isServerActive(world.getServer());
    }

    static boolean isWorldActive(ServerLevel world, boolean markedForDeletion) {
        if (world == null || markedForDeletion) {
            return false;
        }
        MinecraftServer server = world.getServer();
        // Not isRunning(): console 'stop' clears it before the final tick and save; closed worlds fail getLevel.
        if (server == null || server.isStopped()) {
            return false;
        }
        return server.getLevel(world.dimension()) == world;
    }

    /**
     * Returns {@code true} only for a live Vault dimension teardown ({@code VirtualWorlds.unload}),
     * which removes the dimension from {@code server.levels} before posting
     * {@code WorldEvent.Unload}. Normal dedicated-server shutdown and singleplayer save-and-quit
     * post {@code WorldEvent.Unload} after {@code server.isRunning()} becomes {@code false} and
     * while the level is still present in {@code server.levels}; those must never destroy live
     * challenge rooms.
     */
    static boolean shouldDetachOnWorldUnload(ServerLevel unloadingLevel) {
        if (unloadingLevel == null) {
            return false;
        }
        MinecraftServer server = unloadingLevel.getServer();
        if (!isServerActive(server)) {
            return false;
        }
        return server.getLevel(unloadingLevel.dimension()) != unloadingLevel;
    }

    /**
     * During boot purge, only invoke {@code ChallengeManager#onRemove} when the dimension is
     * completely absent from {@code server.levels}. If the {@code VirtualWorld} is still loaded
     * (only queued for deletion), calling {@code onRemove} would load controller chunks and modify
     * blocks inside a vault that is about to be deleted on tick 1.
     */
    static boolean shouldCallOnRemoveOnBootPurge(ServerLevel loadedLevel) {
        return loadedLevel == null;
    }

    static <T> Consumer<T> wrapTick(
            BooleanSupplier guardEnabled,
            BooleanSupplier managerAlreadyDeleted,
            BooleanSupplier worldActive,
            Runnable detachStale,
            Consumer<T> original) {
        return event -> {
            if (!guardEnabled.getAsBoolean()) {
                original.accept(event);
                return;
            }
            if (managerAlreadyDeleted.getAsBoolean() || !worldActive.getAsBoolean()) {
                detachStale.run();
                return;
            }
            original.accept(event);
        };
    }

    static Runnable wrapWorldTask(
            BooleanSupplier guardEnabled,
            BooleanSupplier worldActive,
            Runnable onSkipped,
            Runnable original) {
        if (original == null) {
            return () -> {};
        }
        return () -> {
            if (!guardEnabled.getAsBoolean() || worldActive.getAsBoolean()) {
                original.run();
            } else if (onSkipped != null) {
                onSkipped.run();
            }
        };
    }

    static TickTask wrapTickTask(
            BooleanSupplier guardEnabled,
            BooleanSupplier worldActive,
            Runnable onSkipped,
            TickTask task) {
        if (task == null) {
            return null;
        }
        return new TickTask(task.getTick(), wrapWorldTask(guardEnabled, worldActive, onSkipped, task));
    }

    static <K, M> BiConsumer<K, M> wrapServerStartAttach(
            BooleanSupplier guardEnabled,
            BooleanSupplier serverActive,
            Predicate<M> shouldReject,
            BiConsumer<K, M> original) {
        if (original == null) {
            return (key, manager) -> {};
        }
        return (key, manager) -> {
            if (!guardEnabled.getAsBoolean()) {
                original.accept(key, manager);
                return;
            }
            if (manager == null || !serverActive.getAsBoolean()) {
                return;
            }
            if (shouldReject != null && shouldReject.test(manager)) {
                return;
            }
            original.accept(key, manager);
        };
    }

    static <M> int detachMatching(
            Map<UUID, M> managers,
            Predicate<M> shouldDetach,
            Consumer<M> detachAction) {
        if (managers == null || managers.isEmpty()) {
            return 0;
        }
        int detached = 0;
        Iterator<Map.Entry<UUID, M>> iterator = managers.entrySet().iterator();
        while (iterator.hasNext()) {
            M manager = iterator.next().getValue();
            if (manager == null) {
                iterator.remove();
                continue;
            }
            if (shouldDetach.test(manager)) {
                detachAction.accept(manager);
                iterator.remove();
                detached++;
            }
        }
        return detached;
    }

    static <M> int detachAllWithoutRemoving(Map<UUID, M> managers, Consumer<M> detachAction) {
        if (managers == null || managers.isEmpty() || detachAction == null) {
            return 0;
        }
        int detached = 0;
        // Snapshot: detaching may touch the map, and List.copyOf would reject null values.
        for (M manager : new ArrayList<>(managers.values())) {
            if (manager != null) {
                detachAction.accept(manager);
                detached++;
            }
        }
        return detached;
    }
}
