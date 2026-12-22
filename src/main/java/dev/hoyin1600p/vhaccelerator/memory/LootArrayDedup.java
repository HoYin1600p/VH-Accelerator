package dev.hoyin1600p.vhaccelerator.memory;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * Opt-in sharing of loot condition and function arrays that hold the same
 * instances in the same order, which mostly means the empty arrays. A fixed
 * table of weak references: a collision replaces the older entry and nothing
 * outlives the loot tables that use it. Off unless
 * {@code -Dvhaccelerator.dedupLootArrays=true}. Returned arrays are shared, so
 * callers must replace them rather than write into them.
 */
public final class LootArrayDedup {
    static final String PROPERTY = "vhaccelerator.dedupLootArrays";
    static final int MAX_ENTRIES = 4_096;
    static final int MAX_LENGTH = 16;

    private static final LootArrayDedup SHARED =
            new LootArrayDedup(Boolean.getBoolean(PROPERTY), MAX_ENTRIES);

    /** Null while disabled. */
    private final AtomicReferenceArray<WeakReference<Object[]>> slots;

    LootArrayDedup(boolean enabled, int maxEntries) {
        this.slots = enabled ? new AtomicReferenceArray<>(maxEntries) : null;
    }

    public static boolean enabled() {
        return SHARED.slots != null;
    }

    public static LootItemCondition[] conditions(LootItemCondition[] conditions) {
        return SHARED.canonicalize(conditions);
    }

    public static LootItemFunction[] functions(LootItemFunction[] functions) {
        return SHARED.canonicalize(functions);
    }

    @SuppressWarnings("unchecked")
    <T> T[] canonicalize(T[] array) {
        if (slots == null || array == null || array.length > MAX_LENGTH) {
            return array;
        }
        int hash = array.getClass().hashCode();
        for (T element : array) {
            hash = 31 * hash + System.identityHashCode(element);
        }
        int slot = Math.floorMod(hash ^ (hash >>> 16), slots.length());
        WeakReference<Object[]> reference = slots.get(slot);
        Object[] held = reference == null ? null : reference.get();
        if (held != null && sameInstances(held, array)) {
            return (T[]) held;
        }
        slots.set(slot, new WeakReference<>(array));
        return array;
    }

    private static boolean sameInstances(Object[] held, Object[] array) {
        if (held.getClass() != array.getClass() || held.length != array.length) {
            return false;
        }
        for (int index = 0; index < held.length; index++) {
            if (held[index] != array[index]) {
                return false;
            }
        }
        return true;
    }
}
