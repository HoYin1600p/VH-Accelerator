package dev.hoyin1600p.vhaccelerator.worldgen;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lightweight activation and work counters for Piece 9
 * (Structure Layout BoxOctree &amp; Noisium Direct Chunk-Fill Writes).
 */
public final class StructureAndChunkGenMetrics {
    private static final LongAdder OCTREES_CREATED = new LongAdder();
    private static final LongAdder OCTREE_QUERIES = new LongAdder();
    private static final LongAdder OCTREE_CARVES = new LongAdder();
    private static final LongAdder DIRECT_CHUNKS_FILLED = new LongAdder();
    private static final LongAdder DIRECT_SECTIONS_RECALCED = new LongAdder();
    private static final LongAdder DIRECT_BLOCK_WRITES = new LongAdder();

    private StructureAndChunkGenMetrics() {
    }

    public static void recordOctreeCreated() {
        OCTREES_CREATED.increment();
    }

    public static void recordOctreeQuery() {
        OCTREE_QUERIES.increment();
    }

    public static void recordOctreeCarve() {
        OCTREE_CARVES.increment();
    }

    public static void recordDirectChunkFill(int sectionsRecalced, long blockWrites) {
        DIRECT_CHUNKS_FILLED.increment();
        DIRECT_SECTIONS_RECALCED.add(sectionsRecalced);
        DIRECT_BLOCK_WRITES.add(blockWrites);
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                OCTREES_CREATED.sum(),
                OCTREE_QUERIES.sum(),
                OCTREE_CARVES.sum(),
                DIRECT_CHUNKS_FILLED.sum(),
                DIRECT_SECTIONS_RECALCED.sum(),
                DIRECT_BLOCK_WRITES.sum()
        );
    }

    public static void resetForTests() {
        OCTREES_CREATED.reset();
        OCTREE_QUERIES.reset();
        OCTREE_CARVES.reset();
        DIRECT_CHUNKS_FILLED.reset();
        DIRECT_SECTIONS_RECALCED.reset();
        DIRECT_BLOCK_WRITES.reset();
    }

    public static void logSummary(String phase) {
        Snapshot s = snapshot();
        if (!s.anyActivity()) {
            return;
        }
        VHAccelerator.LOGGER.info(
                "[VHA][StructGen] summary ({}): jigsawOctree[trees={}, queries={}, carves={}] "
                        + "noisiumFill[chunks={}, sectionsRecalced={}, directBlockWrites={}]",
                phase,
                s.octreesCreated(),
                s.octreeQueries(),
                s.octreeCarves(),
                s.directChunksFilled(),
                s.directSectionsRecalced(),
                s.directBlockWrites()
        );
    }

    public record Snapshot(
            long octreesCreated,
            long octreeQueries,
            long octreeCarves,
            long directChunksFilled,
            long directSectionsRecalced,
            long directBlockWrites
    ) {
        public boolean anyActivity() {
            return octreesCreated > 0
                    || octreeQueries > 0
                    || octreeCarves > 0
                    || directChunksFilled > 0
                    || directSectionsRecalced > 0
                    || directBlockWrites > 0;
        }
    }
}
