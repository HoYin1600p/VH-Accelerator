package dev.hoyin1600p.vhaccelerator.leaks;

import com.google.common.collect.Interner;
import com.google.common.collect.Interners;

/**
 * Supplies the weak interner for {@code TagKey} (MC-248621): equal keys still resolve to one
 * instance while anything references it, but unused keys become collectable.
 */
public final class TagKeyInternerSupport {
    private TagKeyInternerSupport() {
    }

    public static <E> Interner<E> newWeakInterner() {
        return Interners.newWeakInterner();
    }
}
