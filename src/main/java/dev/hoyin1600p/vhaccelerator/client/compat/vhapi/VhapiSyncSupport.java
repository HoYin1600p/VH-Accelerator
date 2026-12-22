package dev.hoyin1600p.vhaccelerator.client.compat.vhapi;

import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.compat.vhapi.VhapiServerLoadState;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Whether VHAPI's client sync would redo work the integrated server already did
 * in this JVM. Stays false until {@link VhapiServerLoadState} reports that the
 * server-side loader ran, so an unknown state never skips.
 */
public final class VhapiSyncSupport {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final AtomicBoolean SKIP_LOGGED = new AtomicBoolean();

    private VhapiSyncSupport() {
    }

    public static void markServerConfigsLoaded() {
        VhapiServerLoadState.markServerConfigsLoaded();
    }

    public static void resetSession() {
        VhapiServerLoadState.resetSession();
    }

    public static boolean shouldSkipDuplicateClientSync() {
        if (!VhapiServerLoadState.isServerConfigsLoaded() || !VHAcceleratorClientConfig.optimizationsEnabled()) {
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
