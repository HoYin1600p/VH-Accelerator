package dev.hoyin1600p.vhaccelerator.backport.modernfix.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.datafixers.util.Pair;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.level.biome.Climate;
import org.junit.jupiter.api.Test;

final class ClimateRTreeBuilderParityTest {
    @Test
    void matchesVanillaRTreeOnRandomizedPoints() throws Exception {
        Random random = new Random(20261222L);
        List<Pair<Climate.ParameterPoint, Integer>> points = new ArrayList<>(120);
        for (int i = 0; i < 120; i++) {
            points.add(Pair.of(randomPoint(random), i));
        }
        Climate.ParameterList<Integer> vanilla = new Climate.ParameterList<>(points);
        Climate.ParameterList<Integer> fast = withTree(points, ClimateRTreeBuilder.create(points));
        for (int q = 0; q < 500; q++) {
            Climate.TargetPoint target = randomTarget(random);
            assertEquals(
                    vanilla.findValueIndex(target),
                    fast.findValueIndex(target),
                    "Mismatch on randomized query " + q
            );
        }
    }

    @Test
    void matchesVanillaRTreeOnTieHeavyPoints() throws Exception {
        Random random = new Random(99173L);
        float[] coords = {-1.0F, -0.3F, 0.0F, 0.3F, 1.0F};
        List<Pair<Climate.ParameterPoint, Integer>> points = new ArrayList<>(50);
        for (int i = 0; i < 50; i++) {
            float t1 = coords[random.nextInt(5)];
            float t2 = coords[random.nextInt(5)];
            float h1 = coords[random.nextInt(5)];
            float h2 = coords[random.nextInt(5)];
            float c1 = coords[random.nextInt(5)];
            float c2 = coords[random.nextInt(5)];
            float e1 = coords[random.nextInt(5)];
            float e2 = coords[random.nextInt(5)];
            points.add(Pair.of(new Climate.ParameterPoint(
                    Climate.Parameter.span(Math.min(t1, t2), Math.max(t1, t2)),
                    Climate.Parameter.span(Math.min(h1, h2), Math.max(h1, h2)),
                    Climate.Parameter.span(Math.min(c1, c2), Math.max(c1, c2)),
                    Climate.Parameter.span(Math.min(e1, e2), Math.max(e1, e2)),
                    Climate.Parameter.point(coords[random.nextInt(5)]),
                    Climate.Parameter.point(coords[random.nextInt(5)]),
                    Climate.quantizeCoord(random.nextInt(3) * 0.25F)
            ), i));
        }
        Climate.ParameterList<Integer> vanilla = new Climate.ParameterList<>(points);
        Climate.ParameterList<Integer> fast = withTree(points, ClimateRTreeBuilder.create(points));
        for (int q = 0; q < 200; q++) {
            Climate.TargetPoint target = Climate.target(
                    coords[random.nextInt(5)],
                    coords[random.nextInt(5)],
                    coords[random.nextInt(5)],
                    coords[random.nextInt(5)],
                    coords[random.nextInt(5)],
                    coords[random.nextInt(5)]
            );
            assertEquals(
                    vanilla.findValueIndex(target),
                    fast.findValueIndex(target),
                    "Mismatch on tie-heavy query " + q
            );
        }
    }

    private static Climate.ParameterList<Integer> withTree(
            List<Pair<Climate.ParameterPoint, Integer>> points,
            Climate.RTree<Integer> tree
    ) throws Exception {
        Climate.ParameterList<Integer> list = new Climate.ParameterList<>(points);
        Field indexField = Climate.ParameterList.class.getDeclaredField("index");
        indexField.setAccessible(true);
        indexField.set(list, tree);
        return list;
    }

    private static Climate.ParameterPoint randomPoint(Random r) {
        return new Climate.ParameterPoint(
                span(r), span(r), span(r), span(r), span(r), span(r), Climate.quantizeCoord(r.nextFloat())
        );
    }

    private static Climate.Parameter span(Random r) {
        float a = r.nextFloat() * 2.0F - 1.0F;
        float b = r.nextFloat() * 2.0F - 1.0F;
        return Climate.Parameter.span(Math.min(a, b), Math.max(a, b));
    }

    private static Climate.TargetPoint randomTarget(Random r) {
        return Climate.target(
                r.nextFloat() * 2.0F - 1.0F,
                r.nextFloat() * 2.0F - 1.0F,
                r.nextFloat() * 2.0F - 1.0F,
                r.nextFloat() * 2.0F - 1.0F,
                r.nextFloat() * 2.0F - 1.0F,
                r.nextFloat() * 2.0F - 1.0F
        );
    }
}
