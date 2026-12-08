package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Debounced per-dimension scheduler for late-loaded Refined Storage network graph rebuilds.
 *
 * <p>Coalesces multiple newly loaded nodes adjacent to the same RS controller into a single
 * rebuild after {@link #SETTLE_DELAY_TICKS}, capped at {@link #MAX_DEFER_TICKS} from the first
 * schedule so continuous chunk loading cannot starve reconnection.
 */
public final class RsDelayedReconnectQueue {
    public static final long SETTLE_DELAY_TICKS = 20L;
    public static final long MAX_DEFER_TICKS = 60L;

    @FunctionalInterface
    public interface ReconnectAction {
        void reconnect(Object controllerPos, Object network);
    }

    private static final class PendingEntry {
        final Object controllerPos;
        final long firstScheduledTick;
        WeakReference<Object> networkRef;
        long dueTick;

        PendingEntry(Object controllerPos, Object network, long firstScheduledTick, long dueTick) {
            this.controllerPos = controllerPos;
            this.networkRef = new WeakReference<>(network);
            this.firstScheduledTick = firstScheduledTick;
            this.dueTick = dueTick;
        }
    }

    private final Map<Object, Map<Object, PendingEntry>> pendingByLevel = new HashMap<>();

    /**
     * Schedules or debounces a graph rebuild for {@code (levelKey, controllerPos)}.
     *
     * @return {@code true} if a new entry was queued; {@code false} if coalesced into an existing entry
     *         or rejected due to null arguments.
     */
    public synchronized boolean schedule(
            Object levelKey,
            Object controllerPos,
            Object network,
            long currentGameTime
    ) {
        if (levelKey == null || controllerPos == null || network == null) {
            return false;
        }
        Map<Object, PendingEntry> levelPending = pendingByLevel.computeIfAbsent(levelKey, ignored -> new HashMap<>());
        PendingEntry existing = levelPending.get(controllerPos);
        long targetDue = currentGameTime + SETTLE_DELAY_TICKS;
        if (existing != null) {
            existing.networkRef = new WeakReference<>(network);
            long cappedDue = Math.min(targetDue, existing.firstScheduledTick + MAX_DEFER_TICKS);
            if (cappedDue > existing.dueTick) {
                existing.dueTick = cappedDue;
            }
            return false;
        }
        levelPending.put(controllerPos, new PendingEntry(controllerPos, network, currentGameTime, targetDue));
        return true;
    }

    /**
     * Drains and executes all due reconnect entries for {@code levelKey}. Entries are removed before
     * invoking {@code action} so re-entrant schedules are safe.
     */
    public int drainDue(Object levelKey, long currentGameTime, ReconnectAction action) {
        if (levelKey == null || action == null) {
            return 0;
        }
        List<PendingEntry> due = null;
        synchronized (this) {
            Map<Object, PendingEntry> levelPending = pendingByLevel.get(levelKey);
            if (levelPending == null || levelPending.isEmpty()) {
                return 0;
            }
            Iterator<Map.Entry<Object, PendingEntry>> iterator = levelPending.entrySet().iterator();
            while (iterator.hasNext()) {
                PendingEntry entry = iterator.next().getValue();
                if (entry.dueTick <= currentGameTime) {
                    if (due == null) {
                        due = new ArrayList<>();
                    }
                    due.add(entry);
                    iterator.remove();
                }
            }
            if (levelPending.isEmpty()) {
                pendingByLevel.remove(levelKey);
            }
        }
        if (due == null) {
            return 0;
        }
        int executed = 0;
        for (PendingEntry entry : due) {
            Object network = entry.networkRef.get();
            if (network != null) {
                action.reconnect(entry.controllerPos, network);
                executed++;
            }
        }
        return executed;
    }

    public synchronized void clearLevel(Object levelKey) {
        if (levelKey != null) {
            pendingByLevel.remove(levelKey);
        }
    }

    public synchronized void clear() {
        pendingByLevel.clear();
    }

    public synchronized int pendingCount() {
        int total = 0;
        for (Map<Object, PendingEntry> map : pendingByLevel.values()) {
            total += map.size();
        }
        return total;
    }

    public synchronized int pendingCount(Object levelKey) {
        Map<Object, PendingEntry> map = pendingByLevel.get(levelKey);
        return map != null ? map.size() : 0;
    }
}
