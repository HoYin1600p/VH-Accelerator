package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Pure lifecycle/guard logic for {@link VaultChallengeUnloadGuard}, kept free of direct
 * {@code iskallia.vault.*} bytecode references so it can be unit-tested directly against
 * Minecraft/Forge classes without Vault Hunters on the test classpath.
 */
final class VaultChallengeUnloadPolicy {
    private VaultChallengeUnloadPolicy() {
    }

    static boolean isWorldActive(ServerLevel world, boolean markedForDeletion) {
        if (world == null || markedForDeletion) {
            return false;
        }
        MinecraftServer server = world.getServer();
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
        if (server == null || !server.isRunning() || server.isStopped()) {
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
}
