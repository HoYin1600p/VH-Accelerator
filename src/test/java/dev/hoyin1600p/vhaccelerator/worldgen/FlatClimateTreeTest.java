package dev.hoyin1600p.vhaccelerator.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.util.Pair;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.level.biome.Climate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class FlatClimateTreeTest {
    @BeforeEach
    void resetMetrics() {
        WorldgenOptMetrics.resetForTest();
    }

    @Test
    void matchesVanillaClimateRTreeBitForBitAcrossTenThousandRandomAndTieQueries() throws Exception {
        Random rng = new Random(0x564841_2026L);
        List<Pair<Climate.ParameterPoint, String>> entries = new ArrayList<>();

        // Add explicit exact-tie pairs at identical coordinates with distinct names.
        Climate.ParameterPoint shared = Climate.parameters(
                Climate.Parameter.span(-0.2F, 0.2F),
                Climate.Parameter.span(-0.2F, 0.2F),
                Climate.Parameter.span(-0.2F, 0.2F),
                Climate.Parameter.span(-0.2F, 0.2F),
                Climate.Parameter.point(0.0F),
                Climate.Parameter.span(-0.2F, 0.2F),
                0.0F
        );
        entries.add(Pair.of(shared, "tie_alpha"));
        entries.add(Pair.of(shared, "tie_beta"));

        for (int i = 0; i < 248; i++) {
            Climate.ParameterPoint point = Climate.parameters(
                    randomSpan(rng),
                    randomSpan(rng),
                    randomSpan(rng),
                    randomSpan(rng),
                    rng.nextBoolean() ? Climate.Parameter.point(0.0F) : randomSpan(rng),
                    randomSpan(rng),
                    rng.nextInt(4) == 0 ? (rng.nextFloat() * 0.4F) : 0.0F
            );
            entries.add(Pair.of(point, "biome_" + i));
        }

        Climate.ParameterList<String> parameterList = new Climate.ParameterList<>(entries);
        Field indexField = Climate.ParameterList.class.getDeclaredField("index");
        indexField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Climate.RTree<String> vanillaTree = (Climate.RTree<String>) indexField.get(parameterList);

        FlatClimateTree<String> flatTree = FlatClimateTree.fromTree(vanillaTree);
        assertNotNull(flatTree);
        assertEquals(250, flatTree.leafCount());
        assertTrue(flatTree.nodeCount() > 250);
        assertEquals(1L, WorldgenOptMetrics.flatTreesBuilt());

        // Sequential queries verify stateful lastResult tie-breaking parity too.
        for (int q = 0; q < 10_000; q++) {
            Climate.TargetPoint target = (q % 50 == 0)
                    ? Climate.target(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F)
                    : Climate.target(
                            (rng.nextFloat() * 2.4F) - 1.2F,
                            (rng.nextFloat() * 2.4F) - 1.2F,
                            (rng.nextFloat() * 2.4F) - 1.2F,
                            (rng.nextFloat() * 2.4F) - 1.2F,
                            (rng.nextFloat() * 2.4F) - 1.2F,
                            (rng.nextFloat() * 2.4F) - 1.2F
                    );
            String expected = parameterList.findValueIndex(target);
            String actual = flatTree.search(target);
            assertEquals(expected, actual, "Mismatch at query #" + q + " target=" + target);
        }
    }

    @Test
    void handlesSingleLeafTree() throws Exception {
        Climate.ParameterPoint only = Climate.parameters(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        Climate.ParameterList<String> list = new Climate.ParameterList<>(List.of(Pair.of(only, "solo")));
        Field indexField = Climate.ParameterList.class.getDeclaredField("index");
        indexField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Climate.RTree<String> vanillaTree = (Climate.RTree<String>) indexField.get(list);

        FlatClimateTree<String> flat = FlatClimateTree.fromTree(vanillaTree);
        assertNotNull(flat);
        assertEquals(1, flat.leafCount());
        assertEquals("solo", flat.search(Climate.target(0.5F, -0.5F, 0.1F, 0.2F, 0.3F, -0.1F)));
    }

    private static Climate.Parameter randomSpan(Random rng) {
        float a = (rng.nextFloat() * 2.0F) - 1.0F;
        float b = (rng.nextFloat() * 2.0F) - 1.0F;
        return Climate.Parameter.span(Math.min(a, b), Math.max(a, b));
    }
}
