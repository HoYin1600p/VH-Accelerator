package dev.hoyin1600p.vhaccelerator.compat.vhapi;

import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;

/**
 * Common-safe state flag tracking whether VHAPI's server-side data loader has
 * loaded configs in this JVM. Kept free of client classes so dedicated servers
 * can invoke {@link #markServerConfigsLoaded()} safely.
 */
public final class VhapiServerLoadState {
    private static final AtomicBoolean STOP_LISTENER_REGISTERED = new AtomicBoolean();
    private static volatile boolean serverConfigsLoaded;

    private VhapiServerLoadState() {
    }

    public static void markServerConfigsLoaded() {
        if (STOP_LISTENER_REGISTERED.compareAndSet(false, true)) {
            try {
                MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> resetSession());
            } catch (RuntimeException | LinkageError ignored) {
                // Safe in non-Forge unit tests.
            }
        }
        serverConfigsLoaded = true;
    }

    public static boolean isServerConfigsLoaded() {
        return serverConfigsLoaded;
    }

    public static void resetSession() {
        serverConfigsLoaded = false;
    }
}
