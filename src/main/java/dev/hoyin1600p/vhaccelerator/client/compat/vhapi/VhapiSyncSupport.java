package dev.hoyin1600p.vhaccelerator.client.compat.vhapi;

import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Whether VHAPI's client sync would redo work the integrated server already did
 * in this JVM. Stays false until a hook on VHAPI's server-side loader reports
 * that the configs were loaded, so an unknown state never skips.
 */
public final class VhapiSyncSupport {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final AtomicBoolean SKIP_LOGGED = new AtomicBoolean();
    private static final AtomicBoolean STOP_LISTENER_REGISTERED = new AtomicBoolean();
    private static volatile boolean serverConfigsLoaded;

    private VhapiSyncSupport() {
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

    public static void resetSession() {
        serverConfigsLoaded = false;
    }

    public static boolean shouldSkipDuplicateClientSync() {
        if (!serverConfigsLoaded || !VHAcceleratorClientConfig.optimizationsEnabled()) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.hasSingleplayerServer();
    }

    public static boolean isSkipActive() {
        return shouldSkipDuplicateClientSync();
    }

    public static void logSkipOnce() {
        if (SKIP_LOGGED.compareAndSet(false, true)) {
            LOGGER.info("Skipped VHAPI's duplicate client config processing in singleplayer");
        }
    }
}
