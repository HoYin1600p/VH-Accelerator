package dev.hoyin1600p.vhaccelerator.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BoundedNbtStringDedupTest {
    @Test
    void repeatedShortStringsShareOneInstance() {
        BoundedNbtStringDedup dedup = enabled(BoundedNbtStringDedup.MAX_ENTRIES);
        String first = new String("minecraft:stone");

        assertSame(first, dedup.canonicalize(first));
        assertSame(first, dedup.canonicalize(new String("minecraft:stone")));
        assertEquals(1, dedup.size());
    }

    @Test
    void lengthLimitIsInclusive() {
        BoundedNbtStringDedup dedup = enabled(BoundedNbtStringDedup.MAX_ENTRIES);
        String atLimit = "a".repeat(BoundedNbtStringDedup.MAX_LENGTH);
        String overLimit = "b".repeat(BoundedNbtStringDedup.MAX_LENGTH + 1);

        dedup.canonicalize(atLimit);
        assertSame(atLimit, dedup.canonicalize(new String(atLimit)));

        dedup.canonicalize(overLimit);
        String copy = new String(overLimit);
        assertSame(copy, dedup.canonicalize(copy));
        assertEquals(1, dedup.size());
    }

    @Test
    void capIsNeverExceeded() {
        BoundedNbtStringDedup dedup = enabled(16);
        for (int index = 0; index < 10_000; index++) {
            String value = "key" + index;
            assertEquals(value, dedup.canonicalize(value));
        }

        assertTrue(dedup.size() <= 16);
    }

    @Test
    void disabledModePassesEveryInstanceThrough() {
        BoundedNbtStringDedup dedup = new BoundedNbtStringDedup(
                false, BoundedNbtStringDedup.MAX_ENTRIES, BoundedNbtStringDedup.MAX_LENGTH);
        String first = new String("id");
        String second = new String("id");

        assertSame(first, dedup.canonicalize(first));
        assertNotSame(first, dedup.canonicalize(second));
        assertSame(second, dedup.canonicalize(second));
        assertEquals(0, dedup.size());
    }

    private static BoundedNbtStringDedup enabled(int maxEntries) {
        return new BoundedNbtStringDedup(true, maxEntries, BoundedNbtStringDedup.MAX_LENGTH);
    }
}
