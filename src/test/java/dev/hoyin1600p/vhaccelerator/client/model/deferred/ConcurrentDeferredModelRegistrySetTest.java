package dev.hoyin1600p.vhaccelerator.client.model.deferred;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class ConcurrentDeferredModelRegistrySetTest {
    private final Map<String, String> eager = new HashMap<>(Map.of("eager", "baked-eager"));

    private ConcurrentDeferredModelRegistry<String, String> registry(List<String> deferred) {
        return new ConcurrentDeferredModelRegistry<>(
                eager,
                deferred,
                key -> "baked-" + key,
                "missing",
                (key, nanos, failed, failure) -> { }
        );
    }

    @Test
    void deferredKeysDropNullsDuplicatesAndEagerEntries() {
        var map = registry(Arrays.asList("a", null, "b", "a", "eager"));

        assertEquals(2, map.initialDeferred());
        assertEquals(3, map.size());
        assertTrue(map.containsKey("a"));
        assertTrue(map.containsKey("b"));
        assertTrue(map.containsKey("eager"));
        assertFalse(map.containsKey(null));
        assertFalse(map.containsKey("absent"));
        assertFalse(map.isDeferred("eager"));
        assertEquals(Set.of("a", "b", "eager"), map.keySet());
        assertEquals("baked-eager", map.get("eager"));
    }

    @Test
    void bakingAndReplacingDeferredKeysNeverCopiesThemIntoTheEagerMap() {
        var map = registry(List.of("a", "b"));

        assertEquals("baked-a", map.get("a"));
        assertEquals("baked-b", map.put("b", "replaced"));

        assertEquals(Set.of("eager"), eager.keySet());
        assertEquals(3, map.size());
        List<String> keys = new ArrayList<>(map.keySet());
        assertEquals(3, keys.size(), "each key is listed once");
        assertEquals(Set.of("a", "b", "eager"), new HashSet<>(keys));
    }

    @Test
    void iteratorRemovalVisitsEveryKeyExactlyOnce() {
        List<String> deferred = new ArrayList<>();
        for (int i = 0; i < 4096; i++) {
            deferred.add("model" + i);
        }
        var map = registry(deferred);
        Set<String> seen = new HashSet<>();

        for (Iterator<String> keys = map.keySet().iterator(); keys.hasNext();) {
            assertTrue(seen.add(keys.next()));
            keys.remove();
        }

        assertEquals(4097, seen.size());
        assertTrue(map.isEmpty());
        assertEquals(4096, map.removedDeferred());
    }

    @Test
    void removingADeferredKeyElsewhereFailsAnOpenIterator() {
        var map = registry(List.of("a", "b"));
        Iterator<String> keys = map.keySet().iterator();
        keys.next();

        assertTrue(map.keySet().remove("a"));

        assertThrows(ConcurrentModificationException.class, keys::next);
    }
}
