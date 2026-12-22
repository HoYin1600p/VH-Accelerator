package dev.hoyin1600p.vhaccelerator.tick;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import java.util.Locale;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lightweight activation and work-saved counters for Piece 8
 * (Curated Lithium Server Tick &amp; Allocation Suite).
 */
public final class ServerTickMetrics {
    private static final LongAdder BLOCK_UPDATES_SKIPPED_EMPTY = new LongAdder();
    private static final LongAdder MOBS_SKIPPED_EMPTY = new LongAdder();
    private static final LongAdder BLOCK_UPDATES_SCANNED = new LongAdder();
    private static final LongAdder ACTIVE_MOBS_SCANNED = new LongAdder();
    private static final LongAdder TOTAL_NAV_MOBS_SEEN = new LongAdder();
    private static final LongAdder EQUIPMENT_ENUM_CLONES_ELIDED = new LongAdder();
    private static final LongAdder DIRECTION_ENUM_CLONES_ELIDED = new LongAdder();
    private static final LongAdder EMPTY_BRAIN_PROVIDER_REUSED = new LongAdder();
    private static final LongAdder BRAIN_CODEC_PARSE_BYPASSED = new LongAdder();

    private ServerTickMetrics() {
    }

    public static void recordBlockUpdateSkippedEmpty(int totalNavigatingMobs) {
        if (!BootstrapDebugDiagnostics.enabled()) {
            return;
        }
        BLOCK_UPDATES_SKIPPED_EMPTY.increment();
        MOBS_SKIPPED_EMPTY.add(totalNavigatingMobs);
    }

    public static void recordBlockUpdateScanned(int activeMobs, int totalNavigatingMobs) {
        if (!BootstrapDebugDiagnostics.enabled()) {
            return;
        }
        BLOCK_UPDATES_SCANNED.increment();
        ACTIVE_MOBS_SCANNED.add(activeMobs);
        TOTAL_NAV_MOBS_SEEN.add(totalNavigatingMobs);
    }

    public static void recordEquipmentEnumCloneElided() {
        if (!BootstrapDebugDiagnostics.enabled()) {
            return;
        }
        EQUIPMENT_ENUM_CLONES_ELIDED.increment();
    }

    public static void recordDirectionEnumCloneElided() {
        if (!BootstrapDebugDiagnostics.enabled()) {
            return;
        }
        DIRECTION_ENUM_CLONES_ELIDED.increment();
    }

    public static void recordEmptyBrainProviderReused() {
        if (!BootstrapDebugDiagnostics.enabled()) {
            return;
        }
        EMPTY_BRAIN_PROVIDER_REUSED.increment();
    }

    public static void recordBrainCodecParseBypassed() {
        if (!BootstrapDebugDiagnostics.enabled()) {
            return;
        }
        BRAIN_CODEC_PARSE_BYPASSED.increment();
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                BLOCK_UPDATES_SKIPPED_EMPTY.sum(),
                MOBS_SKIPPED_EMPTY.sum(),
                BLOCK_UPDATES_SCANNED.sum(),
                ACTIVE_MOBS_SCANNED.sum(),
                TOTAL_NAV_MOBS_SEEN.sum(),
                EQUIPMENT_ENUM_CLONES_ELIDED.sum(),
                DIRECTION_ENUM_CLONES_ELIDED.sum(),
                EMPTY_BRAIN_PROVIDER_REUSED.sum(),
                BRAIN_CODEC_PARSE_BYPASSED.sum()
        );
    }

    public static void resetForTests() {
        BLOCK_UPDATES_SKIPPED_EMPTY.reset();
        MOBS_SKIPPED_EMPTY.reset();
        BLOCK_UPDATES_SCANNED.reset();
        ACTIVE_MOBS_SCANNED.reset();
        TOTAL_NAV_MOBS_SEEN.reset();
        EQUIPMENT_ENUM_CLONES_ELIDED.reset();
        DIRECTION_ENUM_CLONES_ELIDED.reset();
        EMPTY_BRAIN_PROVIDER_REUSED.reset();
        BRAIN_CODEC_PARSE_BYPASSED.reset();
    }

    public static void logSummary(String phase) {
        Snapshot s = snapshot();
        if (!s.anyActivity()) {
            return;
        }
        long totalVanillaNavChecks = s.mobsSkippedEmpty() + s.totalNavMobsSeen();
        long actualNavChecks = s.activeMobsScanned();
        double navSkippedPct = totalVanillaNavChecks > 0
                ? 100.0 * (1.0 - ((double) actualNavChecks / totalVanillaNavChecks))
                : 0.0;
        VHAccelerator.LOGGER.info(
                "[VHA][ServerTick] summary ({}): navBlockUpdates[skippedEmpty={}, scanned={}, mobChecks={}/{} ({}% skipped)] "
                        + "enumClonesElided[equipment={}, direction={}] fastBrain[emptyProvider={}, codecBypassed={}]",
                phase,
                s.blockUpdatesSkippedEmpty(),
                s.blockUpdatesScanned(),
                actualNavChecks,
                totalVanillaNavChecks,
                String.format(Locale.ROOT, "%.1f", navSkippedPct),
                s.equipmentEnumClonesElided(),
                s.directionEnumClonesElided(),
                s.emptyBrainProviderReused(),
                s.brainCodecParseBypassed()
        );
    }

    public record Snapshot(
            long blockUpdatesSkippedEmpty,
            long mobsSkippedEmpty,
            long blockUpdatesScanned,
            long activeMobsScanned,
            long totalNavMobsSeen,
            long equipmentEnumClonesElided,
            long directionEnumClonesElided,
            long emptyBrainProviderReused,
            long brainCodecParseBypassed
    ) {
        public boolean anyActivity() {
            return blockUpdatesSkippedEmpty > 0
                    || blockUpdatesScanned > 0
                    || equipmentEnumClonesElided > 0
                    || directionEnumClonesElided > 0
                    || emptyBrainProviderReused > 0
                    || brainCodecParseBypassed > 0;
        }
    }
}
