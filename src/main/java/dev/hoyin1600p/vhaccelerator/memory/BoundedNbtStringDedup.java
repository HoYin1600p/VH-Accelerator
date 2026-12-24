package dev.hoyin1600p.vhaccelerator.memory;

/**
 * Opt-in deduplication of short NBT keys and ids. A fixed table with one slot
 * per hash bucket: a collision replaces the older string, so memory never
 * exceeds the table and nothing stays pinned once it is displaced. Off unless
 * {@code -Dvhaccelerator.nbtStringDedup=true}.
 *
 * <p>Threads may race on a slot. Strings are immutable and safe to publish, and
 * every read is compared by value, so a race only costs a missed duplicate.
 */
public final class BoundedNbtStringDedup {
    static final String PROPERTY = "vhaccelerator.nbtStringDedup";
    static final int MAX_ENTRIES = 16_384;
    static final int MAX_LENGTH = 64;

    private static final BoundedNbtStringDedup SHARED = new BoundedNbtStringDedup(
            Boolean.getBoolean(PROPERTY), MAX_ENTRIES, MAX_LENGTH);

    /** Null while disabled. */
    private final String[] slots;
    private final int maxLength;

    BoundedNbtStringDedup(boolean enabled, int maxEntries, int maxLength) {
        this.slots = enabled ? new String[maxEntries] : null;
        this.maxLength = maxLength;
    }

    public static boolean enabled() {
        return SHARED.slots != null;
    }

    /** Returns a string equal to {@code value}, shared with earlier callers when possible. */
    public static String dedup(String value) {
        return SHARED.canonicalize(value);
    }

    String canonicalize(String value) {
        String[] table = slots;
        if (table == null || value == null || value.length() > maxLength) {
            return value;
        }
        int hash = value.hashCode();
        int slot = Math.floorMod(hash ^ (hash >>> 16), table.length);
        String held = table[slot];
        if (value.equals(held)) {
            return held;
        }
        table[slot] = value;
        return value;
    }

    int size() {
        int size = 0;
        if (slots != null) {
            for (String slot : slots) {
                if (slot != null) {
                    size++;
                }
            }
        }
        return size;
    }
}
