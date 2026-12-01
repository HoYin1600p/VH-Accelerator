package dev.hoyin1600p.vhaccelerator.security;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lightweight activation flags and block/cap counters for VHA's packet and NBT
 * crash-exploit hardening (Piece 6).
 *
 * <p>Hot paths only set a plain volatile boolean (already true after first use)
 * and never touch atomic counters unless an invalid or abusive payload is
 * actually intercepted.
 */
public final class CrashHardeningMetrics {
    private static final int MAX_INDIVIDUAL_WARNINGS = 5;

    private static volatile boolean tagParserActive;
    private static volatile boolean translatableActive;
    private static volatile boolean byteBufActive;

    private static final LongAdder SNBT_DEPTH_BLOCKED = new LongAdder();
    private static final LongAdder TRANSLATABLE_TEMPLATE_BLOCKED = new LongAdder();
    private static final LongAdder TRANSLATABLE_VISIT_BLOCKED = new LongAdder();
    private static final LongAdder BYTEBUF_CAPACITY_CAPPED = new LongAdder();
    private static final LongAdder BYTEBUF_INVALID_LENGTH_BLOCKED = new LongAdder();

    private CrashHardeningMetrics() {
    }

    public static void markTagParserActive() {
        if (!tagParserActive) {
            tagParserActive = true;
        }
    }

    public static void markTranslatableActive() {
        if (!translatableActive) {
            translatableActive = true;
        }
    }

    public static void markByteBufActive() {
        if (!byteBufActive) {
            byteBufActive = true;
        }
    }

    public static void recordSnbtDepthBlocked(int maxDepth) {
        SNBT_DEPTH_BLOCKED.increment();
        long total = SNBT_DEPTH_BLOCKED.sum();
        if (total <= MAX_INDIVIDUAL_WARNINGS) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][Hardening] Blocked SNBT payload exceeding nesting depth {} (count={})",
                    maxDepth,
                    total
            );
        }
    }

    public static void recordTranslatableTemplateBlocked(String reason, int observed) {
        TRANSLATABLE_TEMPLATE_BLOCKED.increment();
        long total = TRANSLATABLE_TEMPLATE_BLOCKED.sum();
        if (total <= MAX_INDIVIDUAL_WARNINGS) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][Hardening] Degraded abusive TranslatableComponent template ({}={}, count={})",
                    reason,
                    observed,
                    total
            );
        }
    }

    public static void recordTranslatableVisitBlocked(int depth, int visits) {
        TRANSLATABLE_VISIT_BLOCKED.increment();
        long total = TRANSLATABLE_VISIT_BLOCKED.sum();
        if (total <= MAX_INDIVIDUAL_WARNINGS) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][Hardening] Halted abusive TranslatableComponent visit (depth={}, visits={}, count={})",
                    depth,
                    visits,
                    total
            );
        }
    }

    public static void recordByteBufCapacityCapped(String method, int claimed, int readable) {
        BYTEBUF_CAPACITY_CAPPED.increment();
        long total = BYTEBUF_CAPACITY_CAPPED.sum();
        if (total <= MAX_INDIVIDUAL_WARNINGS) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][Hardening] Capped FriendlyByteBuf.{} pre-allocation from {} to {} readable bytes (count={})",
                    method,
                    claimed,
                    readable,
                    total
            );
        }
    }

    public static void recordByteBufInvalidLengthBlocked(String method, int claimed, int readable) {
        BYTEBUF_INVALID_LENGTH_BLOCKED.increment();
        long total = BYTEBUF_INVALID_LENGTH_BLOCKED.sum();
        if (total <= MAX_INDIVIDUAL_WARNINGS) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][Hardening] Rejected FriendlyByteBuf.{} invalid length {} (readableBytes={}, count={})",
                    method,
                    claimed,
                    readable,
                    total
            );
        }
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                tagParserActive,
                translatableActive,
                byteBufActive,
                SNBT_DEPTH_BLOCKED.sum(),
                TRANSLATABLE_TEMPLATE_BLOCKED.sum(),
                TRANSLATABLE_VISIT_BLOCKED.sum(),
                BYTEBUF_CAPACITY_CAPPED.sum(),
                BYTEBUF_INVALID_LENGTH_BLOCKED.sum()
        );
    }

    public static void resetForTests() {
        tagParserActive = false;
        translatableActive = false;
        byteBufActive = false;
        SNBT_DEPTH_BLOCKED.reset();
        TRANSLATABLE_TEMPLATE_BLOCKED.reset();
        TRANSLATABLE_VISIT_BLOCKED.reset();
        BYTEBUF_CAPACITY_CAPPED.reset();
        BYTEBUF_INVALID_LENGTH_BLOCKED.reset();
    }

    public static void logSummary(String phase) {
        Snapshot s = snapshot();
        if (!s.anyActive() && !s.anyTriggered()) {
            return;
        }
        VHAccelerator.LOGGER.info(
                "[VHA][Hardening] summary ({}): active[tagParser={}, translatable={}, byteBuf={}] "
                        + "blocked[snbtDepth={}, translatableTemplate={}, translatableVisit={}, byteBufInvalidLen={}] "
                        + "capped[byteBufCapacity={}]",
                phase,
                s.tagParserActive(),
                s.translatableActive(),
                s.byteBufActive(),
                s.snbtDepthBlocked(),
                s.translatableTemplateBlocked(),
                s.translatableVisitBlocked(),
                s.byteBufInvalidLengthBlocked(),
                s.byteBufCapacityCapped()
        );
    }

    public record Snapshot(
            boolean tagParserActive,
            boolean translatableActive,
            boolean byteBufActive,
            long snbtDepthBlocked,
            long translatableTemplateBlocked,
            long translatableVisitBlocked,
            long byteBufCapacityCapped,
            long byteBufInvalidLengthBlocked
    ) {
        public boolean anyActive() {
            return tagParserActive || translatableActive || byteBufActive;
        }

        public boolean anyTriggered() {
            return snbtDepthBlocked > 0
                    || translatableTemplateBlocked > 0
                    || translatableVisitBlocked > 0
                    || byteBufCapacityCapped > 0
                    || byteBufInvalidLengthBlocked > 0;
        }
    }
}
