package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCommonConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Lock-free diagnostic timing and counter accumulator for Vault Hunters vault generation
 * optimizations, gated by {@code diagnostics.vaultGenTimers} (default {@code false}).
 *
 * <p>When disabled, every hot-path check is a single volatile boolean read with zero allocations
 * and zero logging I/O. When enabled, records per-stage timings and flushes one structured
 * {@code VHA_VAULTGEN_STATS} summary line per generation burst (after a 2-second quiet window on
 * {@code ServerTickEvent}) plus a final cumulative summary on {@code ServerStoppedEvent}.</p>
 */
public final class VaultGenDiagnostics {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    static final long QUIET_WINDOW_NANOS = 2_000_000_000L;
    private static final long SLOW_TEMPLATE_NANOS = 25_000_000L;

    private static volatile boolean enabled = BootstrapCommonConfig.bool("diagnostics", "vaultGenTimers", false);

    private static final AtomicInteger LAZY_POOL_THREADS = new AtomicInteger(0);
    private static final AtomicInteger GENERATOR_POOL_CORE = new AtomicInteger(0);
    private static final AtomicLong LAST_ACTIVITY_NANOS = new AtomicLong(0L);
    private static final AtomicLong BURST_SEQUENCE = new AtomicLong(0L);

    private static final LongAdder LOAD_PALETTE_CALLS = new LongAdder();
    private static final LongAdder LOAD_PALETTE_BLOCKS = new LongAdder();
    private static final LongAdder LOAD_PALETTE_NANOS = new LongAdder();
    private static final LongAdder LOAD_PALETTE_SLOW = new LongAdder();
    private static final AtomicLong LOAD_PALETTE_MAX_NANOS = new AtomicLong(0L);

    private static final LongAdder STREAMING_LOAD_CALLS = new LongAdder();
    private static final LongAdder STREAMING_LOAD_BLOCKS = new LongAdder();
    private static final LongAdder STREAMING_LOAD_FALLBACKS = new LongAdder();
    private static final LongAdder STREAMING_LOAD_NANOS = new LongAdder();
    private static final AtomicLong STREAMING_LOAD_MAX_NANOS = new AtomicLong(0L);

    private static final LongAdder CACHE_TEMPLATES_CALLS = new LongAdder();
    private static final LongAdder CACHE_TEMPLATES_COUNT = new LongAdder();
    private static final LongAdder CACHE_TEMPLATES_NANOS = new LongAdder();

    private static final LongAdder ROOM_PREFETCH_CALLS = new LongAdder();
    private static final LongAdder ROOM_PREFETCH_TEMPLATES = new LongAdder();
    private static final LongAdder ROOM_PREFETCH_NANOS = new LongAdder();

    private static final LongAdder JIGSAW_PREFETCH_CALLS = new LongAdder();
    private static final LongAdder JIGSAW_PREFETCH_TEMPLATES = new LongAdder();
    private static final LongAdder JIGSAW_PREFETCH_SKIPPED_LARGE = new LongAdder();
    private static final LongAdder JIGSAW_PREFETCH_NANOS = new LongAdder();

    private static final LongAdder TILE_COLLECT_CALLS = new LongAdder();
    private static final LongAdder TILE_COLLECT_SECTIONS = new LongAdder();
    private static final LongAdder TILE_COLLECT_TILES = new LongAdder();
    private static final LongAdder TILE_COLLECT_FINISH_NANOS = new LongAdder();

    private static final LongAdder SECTION_SET_CALLS = new LongAdder();
    private static final LongAdder SECTION_SET_BLOCKS = new LongAdder();
    private static final LongAdder SECTION_SET_PASS1_NANOS = new LongAdder();
    private static final LongAdder SECTION_SET_PASS2_NANOS = new LongAdder();
    private static final AtomicLong SECTION_SET_MAX_NANOS = new AtomicLong(0L);

    private static final LongAdder BEDROCK_FILL_CALLS = new LongAdder();
    private static final LongAdder BEDROCK_FILL_BLOCKS = new LongAdder();
    private static final LongAdder BEDROCK_FILL_NANOS = new LongAdder();
    private static final LongAdder BEDROCK_FILL_EMPTY_SKIPS = new LongAdder();
    private static final LongAdder BEDROCK_FILL_UNIFORM_FILLS = new LongAdder();
    private static final AtomicLong BEDROCK_FILL_MAX_NANOS = new AtomicLong(0L);

    private static final Object FLUSH_LOCK = new Object();
    private static Snapshot lastBurstBaseline = Snapshot.ZERO;

    private VaultGenDiagnostics() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void recordLazyPoolCreated(int threads) {
        LAZY_POOL_THREADS.set(threads);
        if (enabled || BootstrapDebugDiagnostics.enabled()) {
            LOGGER.info("VHA_VAULTGEN_POOL lazyLoadingThreads={} priority={}",
                    threads, VaultGenExecutors.WORKER_THREAD_PRIORITY);
        }
    }

    public static void recordGeneratorPoolConfigured(int coreThreads, int maxThreads) {
        GENERATOR_POOL_CORE.set(coreThreads);
        if (enabled || BootstrapDebugDiagnostics.enabled()) {
            LOGGER.info("VHA_VAULTGEN_GEN_POOL coreThreads={} maxThreads={}", coreThreads, maxThreads);
        }
    }

    public static void recordRoomCachePrefetch(int submittedTemplates, long elapsedNanos) {
        recordRoomCachePrefetch(submittedTemplates, -1, elapsedNanos);
    }

    public static void recordRoomCachePrefetch(int submittedTemplates, int radius, long elapsedNanos) {
        if (enabled) {
            ROOM_PREFETCH_CALLS.increment();
            ROOM_PREFETCH_TEMPLATES.add(submittedTemplates);
            ROOM_PREFETCH_NANOS.add(elapsedNanos);
            markActivity();
        }
        if (enabled || BootstrapDebugDiagnostics.enabled()) {
            LOGGER.info("VHA_VAULTGEN_ROOM_PREFETCH submittedTemplates={} radius={} elapsedMs={} lazyPoolThreads={}",
                    submittedTemplates, radius, formatMs(elapsedNanos), LAZY_POOL_THREADS.get());
        }
    }

    public static void recordJigsawPrefetch(int submittedTemplates, int skippedLargePools, long elapsedNanos) {
        if (enabled) {
            JIGSAW_PREFETCH_CALLS.increment();
            JIGSAW_PREFETCH_TEMPLATES.add(submittedTemplates);
            JIGSAW_PREFETCH_SKIPPED_LARGE.add(skippedLargePools);
            JIGSAW_PREFETCH_NANOS.add(elapsedNanos);
            markActivity();
        }
        if (BootstrapDebugDiagnostics.enabled() && submittedTemplates > 0) {
            LOGGER.info("VHA_VAULTGEN_JIGSAW_PREFETCH submittedTemplates={} skippedLargePools={} elapsedMs={}",
                    submittedTemplates, skippedLargePools, formatMs(elapsedNanos));
        }
    }

    public static void recordStreamingLoad(int blockCount, long elapsedNanos) {
        if (!enabled) {
            return;
        }
        STREAMING_LOAD_CALLS.increment();
        STREAMING_LOAD_BLOCKS.add(blockCount);
        STREAMING_LOAD_NANOS.add(elapsedNanos);
        updateMax(STREAMING_LOAD_MAX_NANOS, elapsedNanos);
        markActivity();
    }

    public static void recordStreamingLoadFallback(String templatePath) {
        if (enabled) {
            STREAMING_LOAD_FALLBACKS.increment();
            markActivity();
        }
        if (enabled || BootstrapDebugDiagnostics.enabled()) {
            LOGGER.info("VHA_VAULTGEN_STREAMING_FALLBACK path={}", templatePath);
        }
    }

    public static void recordLoadPalette(int blockCount, long elapsedNanos) {
        if (!enabled) {
            return;
        }
        LOAD_PALETTE_CALLS.increment();
        LOAD_PALETTE_BLOCKS.add(blockCount);
        LOAD_PALETTE_NANOS.add(elapsedNanos);
        if (elapsedNanos >= SLOW_TEMPLATE_NANOS) {
            LOAD_PALETTE_SLOW.increment();
        }
        updateMax(LOAD_PALETTE_MAX_NANOS, elapsedNanos);
        markActivity();
    }

    public static void recordCacheTemplates(int templateCount, long elapsedNanos) {
        if (!enabled) {
            return;
        }
        CACHE_TEMPLATES_CALLS.increment();
        CACHE_TEMPLATES_COUNT.add(templateCount);
        CACHE_TEMPLATES_NANOS.add(elapsedNanos);
        markActivity();
        LOGGER.info("VHA_VAULTGEN_CACHE_TEMPLATES templates={} elapsedMs={} lazyPoolThreads={}",
                templateCount, formatMs(elapsedNanos), LAZY_POOL_THREADS.get());
    }

    public static void recordTileCollect(int sectionCount, int tileCount, long finishNanos) {
        if (!enabled) {
            return;
        }
        TILE_COLLECT_CALLS.increment();
        TILE_COLLECT_SECTIONS.add(sectionCount);
        TILE_COLLECT_TILES.add(tileCount);
        TILE_COLLECT_FINISH_NANOS.add(finishNanos);
        markActivity();
    }

    public static void recordSectionSet(int placedBlocks, long pass1Nanos, long pass2Nanos) {
        if (!enabled) {
            return;
        }
        SECTION_SET_CALLS.increment();
        SECTION_SET_BLOCKS.add(placedBlocks);
        SECTION_SET_PASS1_NANOS.add(pass1Nanos);
        SECTION_SET_PASS2_NANOS.add(pass2Nanos);
        updateMax(SECTION_SET_MAX_NANOS, pass1Nanos + pass2Nanos);
        markActivity();
    }

    public static void recordBedrockFill(int filledBlocks, long elapsedNanos) {
        recordBedrockFill(filledBlocks, elapsedNanos, false, false);
    }

    public static void recordBedrockFill(int filledBlocks, long elapsedNanos, boolean skippedEmptyClear) {
        recordBedrockFill(filledBlocks, elapsedNanos, skippedEmptyClear, false);
    }

    public static void recordBedrockFill(
            int filledBlocks,
            long elapsedNanos,
            boolean skippedEmptyClear,
            boolean usedUniformFill) {
        if (!enabled) {
            return;
        }
        BEDROCK_FILL_CALLS.increment();
        BEDROCK_FILL_BLOCKS.add(filledBlocks);
        BEDROCK_FILL_NANOS.add(elapsedNanos);
        if (skippedEmptyClear) {
            BEDROCK_FILL_EMPTY_SKIPS.increment();
        }
        if (usedUniformFill) {
            BEDROCK_FILL_UNIFORM_FILLS.increment();
        }
        updateMax(BEDROCK_FILL_MAX_NANOS, elapsedNanos);
        markActivity();
    }

    public static void onServerTickEnd() {
        if (!enabled) {
            return;
        }
        long last = LAST_ACTIVITY_NANOS.get();
        if (last == 0L) {
            return;
        }
        long now = System.nanoTime();
        if (now - last < QUIET_WINDOW_NANOS) {
            return;
        }
        flushBurstIfQuiet(now);
    }

    static String flushBurstIfQuiet(long nowNanos) {
        synchronized (FLUSH_LOCK) {
            long last = LAST_ACTIVITY_NANOS.get();
            if (last == 0L || nowNanos - last < QUIET_WINDOW_NANOS) {
                return null;
            }
            Snapshot current = snapshot();
            Snapshot delta = current.deltaSince(lastBurstBaseline);
            LAST_ACTIVITY_NANOS.compareAndSet(last, 0L);
            if (!delta.anyActivity()) {
                return null;
            }
            lastBurstBaseline = current;
            long seq = BURST_SEQUENCE.incrementAndGet();
            String line = formatLine("burst#" + seq, delta);
            LOGGER.info("{}", line);
            return line;
        }
    }

    public static String logSummary(String phase) {
        if (!enabled) {
            return null;
        }
        synchronized (FLUSH_LOCK) {
            Snapshot current = snapshot();
            if (!current.anyActivity()) {
                return null;
            }
            Snapshot remainingBurst = current.deltaSince(lastBurstBaseline);
            if (remainingBurst.anyActivity()) {
                lastBurstBaseline = current;
                long seq = BURST_SEQUENCE.incrementAndGet();
                LOGGER.info("{}", formatLine("burst#" + seq, remainingBurst));
            }
            LAST_ACTIVITY_NANOS.set(0L);
            String line = formatLine(phase, current);
            LOGGER.info("{}", line);
            return line;
        }
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                LAZY_POOL_THREADS.get(),
                GENERATOR_POOL_CORE.get(),
                LOAD_PALETTE_CALLS.sum(),
                LOAD_PALETTE_BLOCKS.sum(),
                LOAD_PALETTE_NANOS.sum(),
                LOAD_PALETTE_SLOW.sum(),
                LOAD_PALETTE_MAX_NANOS.get(),
                STREAMING_LOAD_CALLS.sum(),
                STREAMING_LOAD_BLOCKS.sum(),
                STREAMING_LOAD_FALLBACKS.sum(),
                STREAMING_LOAD_NANOS.sum(),
                STREAMING_LOAD_MAX_NANOS.get(),
                CACHE_TEMPLATES_CALLS.sum(),
                CACHE_TEMPLATES_COUNT.sum(),
                CACHE_TEMPLATES_NANOS.sum(),
                ROOM_PREFETCH_CALLS.sum(),
                ROOM_PREFETCH_TEMPLATES.sum(),
                ROOM_PREFETCH_NANOS.sum(),
                JIGSAW_PREFETCH_CALLS.sum(),
                JIGSAW_PREFETCH_TEMPLATES.sum(),
                JIGSAW_PREFETCH_SKIPPED_LARGE.sum(),
                JIGSAW_PREFETCH_NANOS.sum(),
                TILE_COLLECT_CALLS.sum(),
                TILE_COLLECT_SECTIONS.sum(),
                TILE_COLLECT_TILES.sum(),
                TILE_COLLECT_FINISH_NANOS.sum(),
                SECTION_SET_CALLS.sum(),
                SECTION_SET_BLOCKS.sum(),
                SECTION_SET_PASS1_NANOS.sum(),
                SECTION_SET_PASS2_NANOS.sum(),
                SECTION_SET_MAX_NANOS.get(),
                BEDROCK_FILL_CALLS.sum(),
                BEDROCK_FILL_BLOCKS.sum(),
                BEDROCK_FILL_NANOS.sum(),
                BEDROCK_FILL_EMPTY_SKIPS.sum(),
                BEDROCK_FILL_UNIFORM_FILLS.sum(),
                BEDROCK_FILL_MAX_NANOS.get());
    }

    public static void resetForTests() {
        synchronized (FLUSH_LOCK) {
            LAZY_POOL_THREADS.set(0);
            GENERATOR_POOL_CORE.set(0);
            LAST_ACTIVITY_NANOS.set(0L);
            BURST_SEQUENCE.set(0L);
            LOAD_PALETTE_CALLS.reset();
            LOAD_PALETTE_BLOCKS.reset();
            LOAD_PALETTE_NANOS.reset();
            LOAD_PALETTE_SLOW.reset();
            LOAD_PALETTE_MAX_NANOS.set(0L);
            STREAMING_LOAD_CALLS.reset();
            STREAMING_LOAD_BLOCKS.reset();
            STREAMING_LOAD_FALLBACKS.reset();
            STREAMING_LOAD_NANOS.reset();
            STREAMING_LOAD_MAX_NANOS.set(0L);
            CACHE_TEMPLATES_CALLS.reset();
            CACHE_TEMPLATES_COUNT.reset();
            CACHE_TEMPLATES_NANOS.reset();
            ROOM_PREFETCH_CALLS.reset();
            ROOM_PREFETCH_TEMPLATES.reset();
            ROOM_PREFETCH_NANOS.reset();
            JIGSAW_PREFETCH_CALLS.reset();
            JIGSAW_PREFETCH_TEMPLATES.reset();
            JIGSAW_PREFETCH_SKIPPED_LARGE.reset();
            JIGSAW_PREFETCH_NANOS.reset();
            TILE_COLLECT_CALLS.reset();
            TILE_COLLECT_SECTIONS.reset();
            TILE_COLLECT_TILES.reset();
            TILE_COLLECT_FINISH_NANOS.reset();
            SECTION_SET_CALLS.reset();
            SECTION_SET_BLOCKS.reset();
            SECTION_SET_PASS1_NANOS.reset();
            SECTION_SET_PASS2_NANOS.reset();
            SECTION_SET_MAX_NANOS.set(0L);
            BEDROCK_FILL_CALLS.reset();
            BEDROCK_FILL_BLOCKS.reset();
            BEDROCK_FILL_NANOS.reset();
            BEDROCK_FILL_EMPTY_SKIPS.reset();
            BEDROCK_FILL_UNIFORM_FILLS.reset();
            BEDROCK_FILL_MAX_NANOS.set(0L);
            lastBurstBaseline = Snapshot.ZERO;
        }
    }

    private static void markActivity() {
        long now = System.nanoTime();
        LAST_ACTIVITY_NANOS.set(now == 0L ? 1L : now);
    }

    private static void updateMax(AtomicLong max, long value) {
        long prev;
        do {
            prev = max.get();
            if (value <= prev) {
                return;
            }
        } while (!max.compareAndSet(prev, value));
    }

    private static String formatLine(String phase, Snapshot s) {
        return String.format(
                Locale.ROOT,
                "VHA_VAULTGEN_STATS phase=%s lazyPoolThreads=%d genPoolCore=%d "
                        + "loadPalette[calls=%d, blocks=%d, totalMs=%s, maxMs=%s, slowGt25ms=%d] "
                        + "streamingLoad[calls=%d, blocks=%d, fallbacks=%d, totalMs=%s, maxMs=%s] "
                        + "cacheTemplates[calls=%d, templates=%d, totalMs=%s] "
                        + "roomPrefetch[calls=%d, templates=%d, totalMs=%s] "
                        + "jigsawPrefetch[calls=%d, templates=%d, skippedLargePools=%d, totalMs=%s] "
                        + "tileSlice[calls=%d, sections=%d, tiles=%d, finishMs=%s] "
                        + "sectionSet[calls=%d, blocks=%d, pass1Ms=%s, pass2Ms=%s, totalMs=%s, maxMs=%s] "
                        + "bedrockFill[calls=%d, blocks=%d, emptySkips=%d, uniformFills=%d, totalMs=%s, maxMs=%s]",
                phase,
                s.lazyPoolThreads(),
                s.generatorPoolCore(),
                s.loadPaletteCalls(),
                s.loadPaletteBlocks(),
                formatMs(s.loadPaletteNanos()),
                formatMs(s.loadPaletteMaxNanos()),
                s.loadPaletteSlow(),
                s.streamingLoadCalls(),
                s.streamingLoadBlocks(),
                s.streamingLoadFallbacks(),
                formatMs(s.streamingLoadNanos()),
                formatMs(s.streamingLoadMaxNanos()),
                s.cacheTemplatesCalls(),
                s.cacheTemplatesCount(),
                formatMs(s.cacheTemplatesNanos()),
                s.roomPrefetchCalls(),
                s.roomPrefetchTemplates(),
                formatMs(s.roomPrefetchNanos()),
                s.jigsawPrefetchCalls(),
                s.jigsawPrefetchTemplates(),
                s.jigsawPrefetchSkippedLarge(),
                formatMs(s.jigsawPrefetchNanos()),
                s.tileCollectCalls(),
                s.tileCollectSections(),
                s.tileCollectTiles(),
                formatMs(s.tileCollectFinishNanos()),
                s.sectionSetCalls(),
                s.sectionSetBlocks(),
                formatMs(s.sectionSetPass1Nanos()),
                formatMs(s.sectionSetPass2Nanos()),
                formatMs(s.sectionSetPass1Nanos() + s.sectionSetPass2Nanos()),
                formatMs(s.sectionSetMaxNanos()),
                s.bedrockFillCalls(),
                s.bedrockFillBlocks(),
                s.bedrockFillEmptySkips(),
                s.bedrockFillUniformFills(),
                formatMs(s.bedrockFillNanos()),
                formatMs(s.bedrockFillMaxNanos()));
    }

    private static String formatMs(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0d);
    }

    public record Snapshot(
            int lazyPoolThreads,
            int generatorPoolCore,
            long loadPaletteCalls,
            long loadPaletteBlocks,
            long loadPaletteNanos,
            long loadPaletteSlow,
            long loadPaletteMaxNanos,
            long streamingLoadCalls,
            long streamingLoadBlocks,
            long streamingLoadFallbacks,
            long streamingLoadNanos,
            long streamingLoadMaxNanos,
            long cacheTemplatesCalls,
            long cacheTemplatesCount,
            long cacheTemplatesNanos,
            long roomPrefetchCalls,
            long roomPrefetchTemplates,
            long roomPrefetchNanos,
            long jigsawPrefetchCalls,
            long jigsawPrefetchTemplates,
            long jigsawPrefetchSkippedLarge,
            long jigsawPrefetchNanos,
            long tileCollectCalls,
            long tileCollectSections,
            long tileCollectTiles,
            long tileCollectFinishNanos,
            long sectionSetCalls,
            long sectionSetBlocks,
            long sectionSetPass1Nanos,
            long sectionSetPass2Nanos,
            long sectionSetMaxNanos,
            long bedrockFillCalls,
            long bedrockFillBlocks,
            long bedrockFillNanos,
            long bedrockFillEmptySkips,
            long bedrockFillUniformFills,
            long bedrockFillMaxNanos) {
        static final Snapshot ZERO = new Snapshot(
                0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0,
                0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0);

        public boolean anyActivity() {
            return loadPaletteCalls > 0
                    || streamingLoadCalls > 0
                    || streamingLoadFallbacks > 0
                    || cacheTemplatesCalls > 0
                    || roomPrefetchCalls > 0
                    || jigsawPrefetchCalls > 0
                    || tileCollectCalls > 0
                    || sectionSetCalls > 0
                    || bedrockFillCalls > 0;
        }

        Snapshot deltaSince(Snapshot base) {
            return new Snapshot(
                    lazyPoolThreads,
                    generatorPoolCore,
                    loadPaletteCalls - base.loadPaletteCalls,
                    loadPaletteBlocks - base.loadPaletteBlocks,
                    loadPaletteNanos - base.loadPaletteNanos,
                    loadPaletteSlow - base.loadPaletteSlow,
                    loadPaletteMaxNanos,
                    streamingLoadCalls - base.streamingLoadCalls,
                    streamingLoadBlocks - base.streamingLoadBlocks,
                    streamingLoadFallbacks - base.streamingLoadFallbacks,
                    streamingLoadNanos - base.streamingLoadNanos,
                    streamingLoadMaxNanos,
                    cacheTemplatesCalls - base.cacheTemplatesCalls,
                    cacheTemplatesCount - base.cacheTemplatesCount,
                    cacheTemplatesNanos - base.cacheTemplatesNanos,
                    roomPrefetchCalls - base.roomPrefetchCalls,
                    roomPrefetchTemplates - base.roomPrefetchTemplates,
                    roomPrefetchNanos - base.roomPrefetchNanos,
                    jigsawPrefetchCalls - base.jigsawPrefetchCalls,
                    jigsawPrefetchTemplates - base.jigsawPrefetchTemplates,
                    jigsawPrefetchSkippedLarge - base.jigsawPrefetchSkippedLarge,
                    jigsawPrefetchNanos - base.jigsawPrefetchNanos,
                    tileCollectCalls - base.tileCollectCalls,
                    tileCollectSections - base.tileCollectSections,
                    tileCollectTiles - base.tileCollectTiles,
                    tileCollectFinishNanos - base.tileCollectFinishNanos,
                    sectionSetCalls - base.sectionSetCalls,
                    sectionSetBlocks - base.sectionSetBlocks,
                    sectionSetPass1Nanos - base.sectionSetPass1Nanos,
                    sectionSetPass2Nanos - base.sectionSetPass2Nanos,
                    sectionSetMaxNanos,
                    bedrockFillCalls - base.bedrockFillCalls,
                    bedrockFillBlocks - base.bedrockFillBlocks,
                    bedrockFillNanos - base.bedrockFillNanos,
                    bedrockFillEmptySkips - base.bedrockFillEmptySkips,
                    bedrockFillUniformFills - base.bedrockFillUniformFills,
                    bedrockFillMaxNanos);
        }
    }
}
