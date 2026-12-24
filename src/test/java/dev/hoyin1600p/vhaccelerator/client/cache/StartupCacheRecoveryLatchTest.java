package dev.hoyin1600p.vhaccelerator.client.cache;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class StartupCacheRecoveryLatchTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void cleanLaunchesNeverEnterRecovery() {
        Path directory = this.temporaryDirectory.resolve("cache/vhaccelerator");
        StartupCacheRecoveryLatch first = new StartupCacheRecoveryLatch(directory);
        assertFalse(first.beginLaunch());
        assertTrue(Files.exists(marker(directory)));
        first.markLaunchComplete();
        assertFalse(Files.exists(marker(directory)));

        assertFalse(new StartupCacheRecoveryLatch(directory).beginLaunch());
    }

    @Test
    void anUnfinishedLaunchPutsOnlyTheNextCompletedOneInRecovery() {
        assertFalse(new StartupCacheRecoveryLatch(this.temporaryDirectory).beginLaunch());

        StartupCacheRecoveryLatch recovery = new StartupCacheRecoveryLatch(this.temporaryDirectory);
        assertTrue(recovery.beginLaunch());
        assertTrue(recovery.isRecoveryMode());
        recovery.markLaunchComplete();
        assertTrue(recovery.isRecoveryMode(), "Recovery lasts for the whole launch");

        assertFalse(new StartupCacheRecoveryLatch(this.temporaryDirectory).beginLaunch());
    }

    @Test
    void aSecondBeginDoesNotSeeItsOwnMarker() {
        StartupCacheRecoveryLatch latch = new StartupCacheRecoveryLatch(this.temporaryDirectory);
        assertFalse(latch.beginLaunch());
        assertFalse(latch.beginLaunch());
        assertFalse(latch.isRecoveryMode());
    }

    @Test
    void completionWithoutBeginLeavesTheMarker() throws Exception {
        Files.writeString(marker(this.temporaryDirectory), "stale");
        new StartupCacheRecoveryLatch(this.temporaryDirectory).markLaunchComplete();
        assertTrue(Files.exists(marker(this.temporaryDirectory)));
    }

    private static Path marker(Path directory) {
        return directory.resolve(StartupCacheRecoveryLatch.MARKER_NAME);
    }
}
