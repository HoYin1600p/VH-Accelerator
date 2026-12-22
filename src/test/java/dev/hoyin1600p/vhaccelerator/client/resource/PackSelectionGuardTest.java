package dev.hoyin1600p.vhaccelerator.client.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PackSelectionGuardTest {
    private static final List<String> BEFORE = List.of("vanilla", "mod_resources", "file/a.zip");

    @Test
    void identicalOrderedSelectionSkips() {
        assertTrue(PackSelectionGuard.shouldSkipReload(BEFORE, new ArrayList<>(BEFORE)));
    }

    @Test
    void reorderedSelectionReloads() {
        assertFalse(PackSelectionGuard.shouldSkipReload(
                BEFORE, List.of("vanilla", "file/a.zip", "mod_resources")));
    }

    @Test
    void addedOrRemovedPackReloads() {
        assertFalse(PackSelectionGuard.shouldSkipReload(BEFORE, List.of("vanilla", "mod_resources")));
        assertFalse(PackSelectionGuard.shouldSkipReload(
                BEFORE, List.of("vanilla", "mod_resources", "file/a.zip", "file/b.zip")));
    }

    @Test
    void unknownEarlierSelectionReloads() {
        assertFalse(PackSelectionGuard.shouldSkipReload(null, BEFORE));
    }

    @Test
    void snapshotIgnoresLaterChanges() {
        List<String> live = new ArrayList<>(BEFORE);
        List<String> snapshot = PackSelectionGuard.snapshot(live);
        live.add("file/b.zip");

        assertEquals(BEFORE, snapshot);
    }
}
