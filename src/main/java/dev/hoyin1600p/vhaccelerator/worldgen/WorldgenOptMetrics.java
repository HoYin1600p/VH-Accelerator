package dev.hoyin1600p.vhaccelerator.worldgen;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Low-overhead diagnostic counters for Piece 5 worldgen & TerraBlender
 * optimizations. Updated only at tree/chunk/rule creation boundaries so hot
 * per-block and per-sample loops perform zero atomic operations.
 */
public final class WorldgenOptMetrics {
    private static final AtomicLong FLAT_TREES_BUILT = new AtomicLong();
    private static final AtomicLong FLAT_TREE_NODES = new AtomicLong();
    private static final AtomicLong COLUMN_SAMPLERS_ENABLED = new AtomicLong();
    private static final AtomicLong COLUMN_INVARIANT_CHANNELS = new AtomicLong();
    private static final AtomicLong NOISE_CHUNK_MEMO_HITS = new AtomicLong();
    private static final AtomicLong TERRABLENDER_RULES_CREATED = new AtomicLong();
    private static final AtomicLong TERRABLENDER_NAMESPACES_AVAILABLE = new AtomicLong();
    private static final AtomicLong TERRABLENDER_NAMESPACES_COMPILED = new AtomicLong();
    private static final AtomicBoolean LOGGED_FIRST_FLAT_TREE = new AtomicBoolean();
    private static final AtomicBoolean LOGGED_FIRST_COLUMN_SAMPLER = new AtomicBoolean();
    private static final AtomicBoolean LOGGED_FIRST_TERRABLENDER = new AtomicBoolean();

    private WorldgenOptMetrics() {
    }

    public static void recordFlatTreeBuilt(int nodeCount, int leafCount) {
        long trees = FLAT_TREES_BUILT.incrementAndGet();
        FLAT_TREE_NODES.addAndGet(nodeCount);
        if (LOGGED_FIRST_FLAT_TREE.compareAndSet(false, true)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][Worldgen] FlatClimateTree active (first tree: {} nodes, {} leaves; totalTrees={})",
                    nodeCount,
                    leafCount,
                    trees
            );
        }
    }

    public static void recordColumnSamplerEnabled(int invariantMask) {
        int channels = Integer.bitCount(invariantMask);
        long count = COLUMN_SAMPLERS_ENABLED.incrementAndGet();
        COLUMN_INVARIANT_CHANNELS.addAndGet(channels);
        if (LOGGED_FIRST_COLUMN_SAMPLER.compareAndSet(false, true)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][Worldgen] Climate.Sampler 2D column cache active (first chunk: {}/6 height-invariant channels, mask=0x{}; totalSamplers={})",
                    channels,
                    Integer.toHexString(invariantMask),
                    count
            );
        }
    }

    public static void recordNoiseChunkMemoHits(int hits) {
        if (hits > 0) {
            NOISE_CHUNK_MEMO_HITS.addAndGet(hits);
        }
    }

    public static void recordTerraBlenderRuleCreated(int availableNamespaces) {
        long count = TERRABLENDER_RULES_CREATED.incrementAndGet();
        TERRABLENDER_NAMESPACES_AVAILABLE.addAndGet(availableNamespaces);
        if (LOGGED_FIRST_TERRABLENDER.compareAndSet(false, true)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][Worldgen] Lazy TerraBlender NamespacedSurfaceRule active (first chunk: {} registered namespaces; totalRules={})",
                    availableNamespaces,
                    count
            );
        }
    }

    public static void recordTerraBlenderNamespaceCompiled() {
        TERRABLENDER_NAMESPACES_COMPILED.incrementAndGet();
    }

    public static long flatTreesBuilt() {
        return FLAT_TREES_BUILT.get();
    }

    public static long flatTreeNodes() {
        return FLAT_TREE_NODES.get();
    }

    public static long columnSamplersEnabled() {
        return COLUMN_SAMPLERS_ENABLED.get();
    }

    public static long columnInvariantChannels() {
        return COLUMN_INVARIANT_CHANNELS.get();
    }

    public static long noiseChunkMemoHits() {
        return NOISE_CHUNK_MEMO_HITS.get();
    }

    public static long terraBlenderRulesCreated() {
        return TERRABLENDER_RULES_CREATED.get();
    }

    public static long terraBlenderNamespacesCompiled() {
        return TERRABLENDER_NAMESPACES_COMPILED.get();
    }

    public static String summaryLine(String phase) {
        return "[VHA][Worldgen] (" + phase + ") flatTrees=" + FLAT_TREES_BUILT.get()
                + " (nodes=" + FLAT_TREE_NODES.get() + ")"
                + ", columnSamplers=" + COLUMN_SAMPLERS_ENABLED.get()
                + " (invariantChannels=" + COLUMN_INVARIANT_CHANNELS.get() + ")"
                + ", noiseChunkMemoHits=" + NOISE_CHUNK_MEMO_HITS.get()
                + ", terraBlenderRules=" + TERRABLENDER_RULES_CREATED.get()
                + " (compiled=" + TERRABLENDER_NAMESPACES_COMPILED.get()
                + "/" + TERRABLENDER_NAMESPACES_AVAILABLE.get() + ")";
    }

    public static void logSummary(String phase) {
        VHAccelerator.LOGGER.info(summaryLine(phase));
    }

    public static void resetForTest() {
        FLAT_TREES_BUILT.set(0L);
        FLAT_TREE_NODES.set(0L);
        COLUMN_SAMPLERS_ENABLED.set(0L);
        COLUMN_INVARIANT_CHANNELS.set(0L);
        NOISE_CHUNK_MEMO_HITS.set(0L);
        TERRABLENDER_RULES_CREATED.set(0L);
        TERRABLENDER_NAMESPACES_AVAILABLE.set(0L);
        TERRABLENDER_NAMESPACES_COMPILED.set(0L);
        LOGGED_FIRST_FLAT_TREE.set(false);
        LOGGED_FIRST_COLUMN_SAMPLER.set(false);
        LOGGED_FIRST_TERRABLENDER.set(false);
    }
}
