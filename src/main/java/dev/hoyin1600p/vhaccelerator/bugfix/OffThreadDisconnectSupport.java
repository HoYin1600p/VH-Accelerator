package dev.hoyin1600p.vhaccelerator.bugfix;

import com.mojang.authlib.GameProfile;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.thread.BlockableEventLoop;

/**
 * Prevents a deadlock when {@code ServerGamePacketListenerImpl.disconnect(Component)} is
 * invoked from a worker thread (for example, a Vault Hunters concurrent ticking thread)
 * while the main server thread is blocked waiting for those worker threads to finish.
 *
 * <p>Vanilla calls {@code server.executeBlocking(connection::handleDisconnection)}, which
 * blocks the calling thread until the main server thread processes the queued runnable.
 * When the main server thread is simultaneously waiting for that worker thread, the server
 * deadlocks until killed by the watchdog. Deferring off-thread disconnect finalization via
 * {@link BlockableEventLoop#execute(Runnable)} avoids the cycle while preserving exact
 * synchronous vanilla behavior for on-thread disconnects.
 */
public final class OffThreadDisconnectSupport {
    private static final LongAdder DEFERRED_DISCONNECTS = new LongAdder();

    private OffThreadDisconnectSupport() {
    }

    public static void scheduleDisconnection(
            MinecraftServer server,
            Runnable task,
            String playerName
    ) {
        scheduleDisconnection((BlockableEventLoop<?>) server, task, playerName);
    }

    static void scheduleDisconnection(
            BlockableEventLoop<?> eventLoop,
            Runnable task,
            String playerName
    ) {
        if (eventLoop == null || task == null) {
            return;
        }
        if (eventLoop.isSameThread()) {
            eventLoop.executeBlocking(task);
            return;
        }
        DEFERRED_DISCONNECTS.increment();
        String safeName = (playerName == null || playerName.isEmpty()) ? "<unknown>" : playerName;
        VHAccelerator.LOGGER.info(
                "[VHA][BugFix] Deferred off-thread disconnect finalization for {} (from thread '{}') to server thread",
                safeName,
                Thread.currentThread().getName()
        );
        eventLoop.execute(task);
    }

    public static String resolvePlayerName(ServerPlayer player) {
        if (player == null) {
            return "<unknown>";
        }
        GameProfile profile = player.getGameProfile();
        if (profile != null && profile.getName() != null && !profile.getName().isEmpty()) {
            return profile.getName();
        }
        return player.getStringUUID();
    }

    public static long deferredDisconnects() {
        return DEFERRED_DISCONNECTS.sum();
    }

    public static void resetForTest() {
        DEFERRED_DISCONNECTS.reset();
    }
}
