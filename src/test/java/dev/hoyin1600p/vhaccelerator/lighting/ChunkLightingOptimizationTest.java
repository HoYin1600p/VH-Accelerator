package dev.hoyin1600p.vhaccelerator.lighting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.SectionTracker;
import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.Test;

class ChunkLightingOptimizationTest {

    @Test
    void sectionStateBitPackingAndLegacyLevelsMatchVanilla() {
        assertEquals(2, LightSectionState.toLegacyLevel(LightSectionState.EMPTY));
        assertFalse(LightSectionState.hasData(LightSectionState.EMPTY));
        assertEquals(0, LightSectionState.neighborCount(LightSectionState.EMPTY));

        for (int count = 0; count <= LightSectionState.MAX_NEIGHBORS; count++) {
            byte lightOnly = LightSectionState.withNeighborCount(LightSectionState.EMPTY, count);
            assertFalse(LightSectionState.hasData(lightOnly));
            assertEquals(count, LightSectionState.neighborCount(lightOnly));
            assertEquals(count == 0 ? 2 : 1, LightSectionState.toLegacyLevel(lightOnly));

            byte withData = LightSectionState.withHasData(lightOnly, true);
            assertTrue(LightSectionState.hasData(withData));
            assertEquals(count, LightSectionState.neighborCount(withData));
            assertEquals(0, LightSectionState.toLegacyLevel(withData));

            byte clearedData = LightSectionState.withHasData(withData, false);
            assertEquals(lightOnly, clearedData);
        }

        assertThrows(
                IllegalArgumentException.class,
                () -> LightSectionState.withNeighborCount(LightSectionState.EMPTY, -1)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> LightSectionState.withNeighborCount(LightSectionState.EMPTY, 27)
        );
    }

    @Test
    void packedSectionTrackerMatchesVanillaSectionTrackerAndLeavesZeroLeakAfterUnload() {
        VanillaReferenceTracker vanilla = new VanillaReferenceTracker();
        PackedSectionTracker packed = new PackedSectionTracker();
        Random rng = new Random(0xC0FFEE162253L);

        // Simulate tall-next-to-short chunks loading and unloading across a border.
        for (int step = 0; step < 300; step++) {
            int cx = rng.nextInt(5) - 2;
            int cy = rng.nextInt(6) - 1;
            int cz = rng.nextInt(5) - 2;
            long pos = SectionPos.asLong(cx, cy, cz);
            boolean makeEmpty = rng.nextBoolean();

            vanilla.updateSectionStatus(pos, makeEmpty);
            packed.updateSectionStatus(pos, makeEmpty);

            for (int x = -3; x <= 3; x++) {
                for (int y = -2; y <= 6; y++) {
                    for (int z = -3; z <= 3; z++) {
                        long probe = SectionPos.asLong(x, y, z);
                        int curStep = step;
                        int px = x;
                        int py = y;
                        int pz = z;
                        assertEquals(
                                vanilla.getLevel(probe),
                                packed.getLevel(probe),
                                () -> "Level mismatch at step " + curStep + " pos (" + px + "," + py + "," + pz + ")"
                        );
                    }
                }
            }
        }

        // Unload every section and verify zero entries remain in either tracker.
        for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 4; y++) {
                for (int z = -2; z <= 2; z++) {
                    long pos = SectionPos.asLong(x, y, z);
                    vanilla.updateSectionStatus(pos, true);
                    packed.updateSectionStatus(pos, true);
                }
            }
        }

        assertEquals(0, packed.storedCount(), "Unloading all sections must leave zero leaked states");
        assertEquals(0, packed.dataSectionSet.size());
        assertEquals(0, vanilla.storedCount());
    }

    @Test
    void fullLightLayerDetectionRejectsNullEmptyAndShadedSections() {
        assertFalse(LightDataLayers.isAllFullLight(null));
        assertFalse(LightDataLayers.isAllFullLight(new DataLayer()));
        assertFalse(LightDataLayers.isAllFullLight(new DataLayer(new byte[2048])));

        DataLayer full = LightDataLayers.fullLightLayer();
        assertTrue(LightDataLayers.isAllFullLight(full));
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    assertEquals(15, full.get(x, y, z));
                }
            }
        }

        // A single shaded block (e.g., under a floating roof) must force full propagation.
        full.set(7, 3, 11, 14);
        assertFalse(LightDataLayers.isAllFullLight(full));
    }

    @Test
    void commonLightingClassesHaveNoClientBytecodeReferences() throws Exception {
        for (String name : List.of(
                "lighting/LightSectionState",
                "lighting/LightDataLayers",
                "lighting/LightSectionStorageAccess",
                "mixin/lighting/LayerLightSectionStorageMixin",
                "mixin/lighting/SkyLightSectionStorageMixin"
        )) {
            try (InputStream input = getClass().getResourceAsStream(
                    "/dev/hoyin1600p/vhaccelerator/" + name + ".class"
            )) {
                if (input == null) {
                    throw new AssertionError("Missing class resource: " + name);
                }
                String bytes = new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
                assertFalse(bytes.contains("net/minecraft/client/"), name + " references client MC classes");
                assertFalse(bytes.contains("vhaccelerator/client/"), name + " references VHA client classes");
            }
        }
    }

    private static final class PackedSectionTracker {
        private final Long2ByteOpenHashMap states = new Long2ByteOpenHashMap();
        final LongSet dataSectionSet = new LongOpenHashSet();
        private final LongSet activeLayers = new LongOpenHashSet();

        PackedSectionTracker() {
            states.defaultReturnValue(LightSectionState.EMPTY);
        }

        void updateSectionStatus(long pos, boolean isEmpty) {
            byte prev = states.get(pos);
            byte next = LightSectionState.withHasData(prev, !isEmpty);
            if (prev == next) {
                return;
            }
            if (isEmpty) {
                dataSectionSet.remove(pos);
            } else {
                dataSectionSet.add(pos);
            }
            putState(pos, next);
            int delta = isEmpty ? -1 : 1;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx != 0 || dy != 0 || dz != 0) {
                            long neighbor = SectionPos.offset(pos, dx, dy, dz);
                            byte nPrev = states.get(neighbor);
                            putState(
                                    neighbor,
                                    LightSectionState.withNeighborCount(
                                            nPrev,
                                            LightSectionState.neighborCount(nPrev) + delta
                                    )
                            );
                        }
                    }
                }
            }
        }

        private void putState(long pos, byte state) {
            if (state != LightSectionState.EMPTY) {
                if (states.put(pos, state) == LightSectionState.EMPTY) {
                    activeLayers.add(pos);
                }
            } else if (states.remove(pos) != LightSectionState.EMPTY) {
                activeLayers.remove(pos);
            }
        }

        int getLevel(long pos) {
            return LightSectionState.toLegacyLevel(states.get(pos));
        }

        int storedCount() {
            assertEquals(states.size(), activeLayers.size());
            return states.size();
        }
    }

    private static final class VanillaReferenceTracker extends SectionTracker {
        private final LongSet dataSections = new LongOpenHashSet();
        private final LongSet toMarkData = new LongOpenHashSet();
        private final LongSet toMarkNoData = new LongOpenHashSet();
        private final LongSet activeLayers = new LongOpenHashSet();

        VanillaReferenceTracker() {
            super(3, 16, 256);
        }

        void updateSectionStatus(long pos, boolean isEmpty) {
            boolean hasData = dataSections.contains(pos);
            if (!hasData && !isEmpty) {
                toMarkData.add(pos);
                checkEdge(Long.MAX_VALUE, pos, 0, true);
            }
            if (hasData && isEmpty) {
                toMarkNoData.add(pos);
                checkEdge(Long.MAX_VALUE, pos, 2, false);
            }
            if (hasWork()) {
                runUpdates(Integer.MAX_VALUE);
            }
        }

        @Override
        protected int getLevelFromSource(long pos) {
            if (toMarkNoData.contains(pos)) {
                return 2;
            }
            return !dataSections.contains(pos) && !toMarkData.contains(pos) ? 2 : 0;
        }

        @Override
        protected int getLevel(long pos) {
            if (pos == Long.MAX_VALUE) {
                return 2;
            }
            if (dataSections.contains(pos)) {
                return 0;
            }
            return activeLayers.contains(pos) ? 1 : 2;
        }

        @Override
        protected void setLevel(long pos, int level) {
            int prev = getLevel(pos);
            if (prev != 0 && level == 0) {
                dataSections.add(pos);
                toMarkData.remove(pos);
            }
            if (prev == 0 && level != 0) {
                dataSections.remove(pos);
                toMarkNoData.remove(pos);
            }
            if (prev >= 2 && level != 2) {
                activeLayers.add(pos);
            }
            if (prev != 2 && level >= 2) {
                activeLayers.remove(pos);
            }
        }

        int storedCount() {
            return activeLayers.size();
        }
    }
}
