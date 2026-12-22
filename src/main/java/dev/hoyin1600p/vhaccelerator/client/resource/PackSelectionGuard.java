package dev.hoyin1600p.vhaccelerator.client.resource;

import java.util.Collection;
import java.util.List;

/** Decides whether a pack selection change needs a resource reload. */
public final class PackSelectionGuard {
    private PackSelectionGuard() {
    }

    /** Ordered pack ids as they are now; later changes to {@code selectedIds} do not affect it. */
    public static List<String> snapshot(Collection<String> selectedIds) {
        return List.copyOf(selectedIds);
    }

    /** True only for the same ids in the same order; an unknown earlier state never skips. */
    public static boolean shouldSkipReload(List<String> before, Collection<String> after) {
        return before != null && after != null && before.equals(List.copyOf(after));
    }
}
