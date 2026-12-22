/*
 * SPDX-License-Identifier: MIT
 *
 * Crash-recovery latch inspired by the MIT-licensed LightLoad mod; written for
 * VH Accelerator.
 */
package dev.hoyin1600p.vhaccelerator.client.cache;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Remembers whether the previous launch finished loading. A marker exists from
 * {@link #beginLaunch} to {@link #markLaunchComplete}; finding one at the start
 * of a launch means the previous one crashed or was closed while loading, and
 * this launch is in recovery mode: persistent caches should not be read.
 */
public final class StartupCacheRecoveryLatch {
    static final String MARKER_NAME = "launch-in-progress.marker";
    private static StartupCacheRecoveryLatch shared;

    private final Path marker;
    private boolean begun;
    private volatile boolean armed;
    private volatile boolean recoveryMode;

    StartupCacheRecoveryLatch(Path cacheDirectory) {
        this.marker = cacheDirectory.resolve(MARKER_NAME);
    }

    /** The latch over this game directory's cache. */
    public static synchronized StartupCacheRecoveryLatch shared() {
        if (shared == null) {
            shared = new StartupCacheRecoveryLatch(
                    FMLPaths.GAMEDIR.get().resolve("cache").resolve("vhaccelerator"));
        }
        return shared;
    }

    /** Writes the marker; true when the previous launch left one behind. */
    public synchronized boolean beginLaunch() {
        if (begun) {
            return recoveryMode;
        }
        begun = true;
        recoveryMode = Files.exists(marker);
        try {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, Instant.now().toString());
            armed = true;
        } catch (IOException failure) {
            VHAccelerator.LOGGER.warn(
                    "Could not write the launch marker; a crash during this launch will not be detected",
                    failure);
        }
        return recoveryMode;
    }

    /** Lock-free check for caches; false when the latch has not been started (e.g. tests or servers). */
    public static boolean inRecoveryMode() {
        StartupCacheRecoveryLatch instance = shared;
        return instance != null && instance.recoveryMode;
    }

    public boolean isRecoveryMode() {
        return recoveryMode;
    }

    /** Clears this launch's marker. Cheap to call repeatedly. */
    public void markLaunchComplete() {
        if (!armed) {
            return;
        }
        synchronized (this) {
            if (!armed) {
                return;
            }
            armed = false;
            try {
                Files.deleteIfExists(marker);
            } catch (IOException failure) {
                VHAccelerator.LOGGER.warn(
                        "Could not clear the launch marker; the next launch will be in recovery mode",
                        failure);
            }
        }
    }
}
