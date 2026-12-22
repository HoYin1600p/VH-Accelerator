package dev.hoyin1600p.vhaccelerator.advancement;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Turns recursive visibility propagation into a breadth-first pass that evaluates each node
 * once. Valid only while the result for a node does not depend on evaluation order, as during
 * a login pass where progress does not change.
 */
public final class VisibilityWorklist<T> {
    private final ArrayDeque<T> queue = new ArrayDeque<>();
    private final Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private T current;

    /** Queues a node unless it was queued before. */
    public void offer(T node) {
        if (seen.add(node)) {
            queue.add(node);
        }
    }

    /** Next node to evaluate, or {@code null} when done. */
    public T poll() {
        current = queue.poll();
        return current;
    }

    /** True exactly once for the polled node: its evaluation should run now. */
    public boolean claim(T node) {
        if (node != current) {
            return false;
        }
        current = null;
        return true;
    }
}
