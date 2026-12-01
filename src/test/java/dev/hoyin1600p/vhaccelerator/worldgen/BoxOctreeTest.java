package dev.hoyin1600p.vhaccelerator.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

class BoxOctreeTest {

    @Test
    void boundedOctreeMatchesVanillaVoxelShapeDifferentialFuzzer() {
        Random rng = new Random(0x5EED_B0C7L);
        AABB boundary = new AABB(-80.0, -80.0, -80.0, 80.0, 80.0, 80.0);
        AABB startPiece = new AABB(-6.0, 0.0, -6.0, 6.0, 10.0, 6.0);

        VoxelShape vanillaFree = Shapes.joinUnoptimized(
                Shapes.create(boundary),
                Shapes.create(startPiece),
                BooleanOp.ONLY_FIRST
        );
        BoxOctree octree = new BoxOctree(boundary);
        octree.addBox(startPiece);

        // Insert 48 Jigsaw-sized integer-aligned pieces (forces multi-level octree subdivision)
        // and verify query parity at every step as the octree grows and subdivides.
        int totalQueries = 0;
        for (int step = 0; step < 48; step++) {
            int cx = rng.nextInt(140) - 70;
            int cy = rng.nextInt(140) - 70;
            int cz = rng.nextInt(140) - 70;
            int sx = 2 + rng.nextInt(14);
            int sy = 2 + rng.nextInt(12);
            int sz = 2 + rng.nextInt(14);
            AABB placed = new AABB(cx, cy, cz, cx + sx, cy + sy, cz + sz);

            vanillaFree = Shapes.joinUnoptimized(vanillaFree, Shapes.create(placed), BooleanOp.ONLY_FIRST);
            octree.addBox(placed);

            for (int q = 0; q < 50; q++) {
                int qx = rng.nextInt(180) - 90;
                int qy = rng.nextInt(180) - 90;
                int qz = rng.nextInt(180) - 90;
                int qsx = 1 + rng.nextInt(16);
                int qsy = 1 + rng.nextInt(14);
                int qsz = 1 + rng.nextInt(16);
                AABB candidate = new AABB(qx, qy, qz, qx + qsx, qy + qsy, qz + qsz).deflate(0.25);

                boolean expected = Shapes.joinIsNotEmpty(
                        vanillaFree,
                        Shapes.create(candidate),
                        BooleanOp.ONLY_SECOND
                );
                boolean actual = octree.isOutsideOrIntersects(candidate);
                assertEquals(
                        expected,
                        actual,
                        "Mismatch at step=" + step + " q=" + q + " candidate=" + candidate
                );
                totalQueries++;
            }
        }
        assertEquals(48 * 50, totalQueries);
    }

    @Test
    void unboundedOctreeMatchesVanillaShapesInfinity() {
        Random rng = new Random(0x1AF1_A17EL);
        VoxelShape vanillaFree = Shapes.INFINITY;
        BoxOctree octree = BoxOctree.unbounded();

        // Mix boxes inside and far outside the initial +/-512 root span.
        for (int step = 0; step < 30; step++) {
            int base = (step % 3 == 0) ? 1200 : 120;
            int cx = rng.nextInt(base * 2) - base;
            int cy = rng.nextInt(160) - 80;
            int cz = rng.nextInt(base * 2) - base;
            AABB placed = new AABB(cx, cy, cz, cx + 6 + rng.nextInt(10), cy + 6, cz + 6 + rng.nextInt(10));

            vanillaFree = Shapes.joinUnoptimized(vanillaFree, Shapes.create(placed), BooleanOp.ONLY_FIRST);
            octree.addBox(placed);
        }

        for (int q = 0; q < 600; q++) {
            int base = (q % 3 == 0) ? 1300 : 140;
            int qx = rng.nextInt(base * 2) - base;
            int qy = rng.nextInt(200) - 100;
            int qz = rng.nextInt(base * 2) - base;
            AABB candidate = new AABB(qx, qy, qz, qx + 5, qy + 5, qz + 5).deflate(0.25);

            boolean expected = Shapes.joinIsNotEmpty(
                    vanillaFree,
                    Shapes.create(candidate),
                    BooleanOp.ONLY_SECOND
            );
            boolean actual = octree.isOutsideOrIntersects(candidate);
            assertEquals(expected, actual, "Unbounded mismatch at q=" + q + " candidate=" + candidate);
        }
    }

    @Test
    void touchingFacesAndDegenerateBoxesDoNotIntersect() {
        AABB boundary = new AABB(0.0, 0.0, 0.0, 64.0, 64.0, 64.0);
        BoxOctree octree = new BoxOctree(boundary);
        octree.addBox(new AABB(16.0, 16.0, 16.0, 32.0, 32.0, 32.0));

        // Exact face-touching neighbors on all 6 sides must NOT intersect.
        assertFalse(octree.isOutsideOrIntersects(new AABB(0.0, 16.0, 16.0, 16.0, 32.0, 32.0)));
        assertFalse(octree.isOutsideOrIntersects(new AABB(32.0, 16.0, 16.0, 48.0, 32.0, 32.0)));
        assertFalse(octree.isOutsideOrIntersects(new AABB(16.0, 0.0, 16.0, 32.0, 16.0, 32.0)));
        assertFalse(octree.isOutsideOrIntersects(new AABB(16.0, 32.0, 16.0, 32.0, 48.0, 32.0)));
        assertFalse(octree.isOutsideOrIntersects(new AABB(16.0, 16.0, 0.0, 32.0, 32.0, 16.0)));
        assertFalse(octree.isOutsideOrIntersects(new AABB(16.0, 16.0, 32.0, 32.0, 32.0, 48.0)));

        // Flush with outer boundary is inside (not outside).
        assertFalse(octree.isOutsideOrIntersects(new AABB(0.0, 0.0, 0.0, 16.0, 16.0, 16.0)));

        // Slightly protruding past outer boundary MUST report true.
        assertTrue(octree.isOutsideOrIntersects(new AABB(-0.001, 0.0, 0.0, 16.0, 16.0, 16.0)));
        assertTrue(octree.isOutsideOrIntersects(new AABB(48.0, 48.0, 48.0, 64.001, 64.0, 64.0)));

        // Slight overlap with occupied box MUST report true.
        assertTrue(octree.isOutsideOrIntersects(new AABB(31.999, 16.0, 16.0, 40.0, 32.0, 32.0)));

        // Zero-volume degenerate boxes never intersect.
        assertFalse(octree.isOutsideOrIntersects(new AABB(20.0, 20.0, 20.0, 20.0, 24.0, 24.0)));
    }
}
