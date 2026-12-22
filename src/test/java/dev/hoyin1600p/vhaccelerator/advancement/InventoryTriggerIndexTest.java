package dev.hoyin1600p.vhaccelerator.advancement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class InventoryTriggerIndexTest {
    /** "item:name" is indexed under "item"; a name without a colon is always tested. */
    private static final Function<String, Collection<?>> ANCHORS = listener -> {
        int split = listener.indexOf(':');
        return split < 0 ? null : List.of(listener.substring(0, split).intern());
    };

    @Test
    void scansEverythingUntilAnAddWasObserved() {
        assertNull(InventoryTriggerIndex.candidates(new Object(), Set.of("stone:a"), "stone", ANCHORS));
    }

    @Test
    void returnsMatchingAndUnindexableListeners() {
        Object owner = new Object();
        Set<String> listeners = new LinkedHashSet<>(List.of("stone:a", "dirt:b", "multi"));
        InventoryTriggerIndex.listenerAdded(owner);

        assertEquals(List.of("multi", "stone:a"),
                InventoryTriggerIndex.candidates(owner, listeners, "stone", ANCHORS));
        assertEquals(List.of("multi"),
                InventoryTriggerIndex.candidates(owner, listeners, "sand", ANCHORS));
    }

    @Test
    void honoursRemovalsAndRebuildsAfterAdds() {
        Object owner = new Object();
        Set<String> listeners = new LinkedHashSet<>(List.of("stone:a", "multi"));
        InventoryTriggerIndex.listenerAdded(owner);
        InventoryTriggerIndex.candidates(owner, listeners, "stone", ANCHORS);

        listeners.remove("stone:a");
        assertEquals(List.of("multi"),
                InventoryTriggerIndex.candidates(owner, listeners, "stone", ANCHORS));

        listeners.add("stone:c");
        InventoryTriggerIndex.listenerAdded(owner);
        assertEquals(List.of("multi", "stone:c"),
                InventoryTriggerIndex.candidates(owner, listeners, "stone", ANCHORS));

        InventoryTriggerIndex.listenersCleared(owner);
        assertNull(InventoryTriggerIndex.candidates(owner, listeners, "stone", ANCHORS));
    }
}
