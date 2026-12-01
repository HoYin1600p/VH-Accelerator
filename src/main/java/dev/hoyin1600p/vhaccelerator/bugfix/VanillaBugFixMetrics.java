package dev.hoyin1600p.vhaccelerator.bugfix;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Diagnostic metrics for Piece 11 curated non-render vanilla gameplay & engine bug fixes.
 */
public final class VanillaBugFixMetrics {
    private static final LongAdder TELEPORT_SYNCS = new LongAdder();
    private static final LongAdder TELEPORT_EFFECTS_RESENT = new LongAdder();
    private static final LongAdder SPECTATOR_SLEEP_WAKES = new LongAdder();
    private static final LongAdder DEAD_PUFFERFISH_STINGS_BLOCKED = new LongAdder();
    private static final LongAdder DEAD_MOB_TARGETS_CLEARED = new LongAdder();
    private static final LongAdder FISHING_PULL_ATTRIBUTIONS = new LongAdder();

    private VanillaBugFixMetrics() {
    }

    public static void recordTeleportSync(int effectsResent) {
        TELEPORT_SYNCS.increment();
        if (effectsResent > 0) {
            TELEPORT_EFFECTS_RESENT.add(effectsResent);
        }
    }

    public static void recordSpectatorSleepWake() {
        SPECTATOR_SLEEP_WAKES.increment();
    }

    public static void recordDeadPufferfishStingBlocked() {
        DEAD_PUFFERFISH_STINGS_BLOCKED.increment();
    }

    public static void recordDeadMobTargetCleared() {
        DEAD_MOB_TARGETS_CLEARED.increment();
    }

    public static void recordFishingPullAttribution() {
        FISHING_PULL_ATTRIBUTIONS.increment();
    }

    public static void logSummary(String reason) {
        VHAccelerator.LOGGER.info(
                "[VHA][BugFixes] summary ({}): teleportSyncs={} (effectsResent={}), "
                        + "spectatorSleepWakes={}, deadPufferfishBlocked={}, "
                        + "deadMobTargetsCleared={}, fishingPullAttributions={}",
                reason,
                TELEPORT_SYNCS.sum(),
                TELEPORT_EFFECTS_RESENT.sum(),
                SPECTATOR_SLEEP_WAKES.sum(),
                DEAD_PUFFERFISH_STINGS_BLOCKED.sum(),
                DEAD_MOB_TARGETS_CLEARED.sum(),
                FISHING_PULL_ATTRIBUTIONS.sum()
        );
    }

    public static void reset() {
        TELEPORT_SYNCS.reset();
        TELEPORT_EFFECTS_RESENT.reset();
        SPECTATOR_SLEEP_WAKES.reset();
        DEAD_PUFFERFISH_STINGS_BLOCKED.reset();
        DEAD_MOB_TARGETS_CLEARED.reset();
        FISHING_PULL_ATTRIBUTIONS.reset();
    }
}
