package dev.hoyin1600p.vhaccelerator.network;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Low-overhead diagnostic metrics for Piece 10 entity movement/tracking and
 * pure-Java Krypton networking fast paths.
 */
public final class EntityAndNetworkMetrics {
    private static final LongAdder ZERO_COLLIDE_ELIDED = new LongAdder();
    private static final LongAdder TRACKED_RANGE_FAST_PATH = new LongAdder();
    private static final LongAdder FRAMES_DECODED = new LongAdder();
    private static final LongAdder FRAMES_ENCODED = new LongAdder();

    // One-shot flags avoid atomic contention inside ultra-hot per-VarInt calls.
    private static boolean varIntSizeActive;
    private static boolean varIntWriteActive;

    private EntityAndNetworkMetrics() {
    }

    public static void recordZeroCollideElided() {
        ZERO_COLLIDE_ELIDED.increment();
    }

    public static void recordTrackedRangeFastPath() {
        TRACKED_RANGE_FAST_PATH.increment();
    }

    public static void markVarIntSizeActive() {
        if (!varIntSizeActive) {
            varIntSizeActive = true;
        }
    }

    public static void markVarIntWriteActive() {
        if (!varIntWriteActive) {
            varIntWriteActive = true;
        }
    }

    public static void recordFrameDecoded() {
        FRAMES_DECODED.increment();
    }

    public static void recordFrameEncoded() {
        FRAMES_ENCODED.increment();
    }

    public static void logSummary(String reason) {
        long zeroCollide = ZERO_COLLIDE_ELIDED.sum();
        long trackedRange = TRACKED_RANGE_FAST_PATH.sum();
        long decoded = FRAMES_DECODED.sum();
        long encoded = FRAMES_ENCODED.sum();
        VHAccelerator.LOGGER.info(
                "[VHA][EntityNet] summary ({}): zeroCollideElided={}, trackedRangeFastPath={}, "
                        + "varInt[sizeActive={}, writeActive={}], framing[decoded={}, encoded={}]",
                reason,
                zeroCollide,
                trackedRange,
                varIntSizeActive,
                varIntWriteActive,
                decoded,
                encoded
        );
    }

    public static void reset() {
        ZERO_COLLIDE_ELIDED.reset();
        TRACKED_RANGE_FAST_PATH.reset();
        FRAMES_DECODED.reset();
        FRAMES_ENCODED.reset();
    }
}
