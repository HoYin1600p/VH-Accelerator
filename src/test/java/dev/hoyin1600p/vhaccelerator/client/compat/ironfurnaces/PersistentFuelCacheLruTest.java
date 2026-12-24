package dev.hoyin1600p.vhaccelerator.client.compat.ironfurnaces;

import static org.junit.jupiter.api.Assertions.*;

import dev.hoyin1600p.vhaccelerator.client.cache.fingerprint.LoginStateFingerprint;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

final class PersistentFuelCacheLruTest {
    private static LoginStateFingerprint.FuelDependencies dependencies(String tags) {
        return new LoginStateFingerprint.FuelDependencies(
                "value-" + tags, "code", tags, "config"
        );
    }

    private static PersistentFuelCache.CachedFuelList variant(String tags, int burnTime) {
        return new PersistentFuelCache.CachedFuelList(
                dependencies(tags),
                List.of(new PersistentFuelCache.FuelEntry("minecraft:coal", burnTime))
        );
    }

    private static List<String> tags(List<PersistentFuelCache.CachedFuelList> slots) {
        return slots.stream().map(slot -> slot.dependencies().tagPayloadHash()).toList();
    }

    @Test
    void keepsThreeDistinctVariantsMostRecentFirst() {
        var slots = PersistentFuelCache.Slots.put(null, variant("a", 1));
        slots = PersistentFuelCache.Slots.put(slots, variant("b", 1));
        slots = PersistentFuelCache.Slots.put(slots, variant("c", 1));
        assertEquals(List.of("c", "b", "a"), tags(slots));

        slots = PersistentFuelCache.Slots.put(slots, variant("d", 1));
        assertEquals(List.of("d", "c", "b"), tags(slots));
        assertEquals(-1, PersistentFuelCache.Slots.indexOf(slots, dependencies("a")));
    }

    @Test
    void reusingOrReplacingAVariantMovesItForwardWithoutDuplicating() {
        var slots = PersistentFuelCache.Slots.put(null, variant("a", 1));
        slots = PersistentFuelCache.Slots.put(slots, variant("b", 1));
        slots = PersistentFuelCache.Slots.put(slots, variant("a", 2));
        assertEquals(List.of("a", "b"), tags(slots));
        assertEquals(2, slots.get(0).entries().get(0).burnTime());
        assertEquals(1, PersistentFuelCache.Slots.indexOf(slots, dependencies("b")));
    }

    @Test
    void slotsRoundTripInOrder() throws IOException {
        var slots = PersistentFuelCache.Slots.put(null, variant("a", 1));
        slots = PersistentFuelCache.Slots.put(slots, variant("b", 2));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            PersistentFuelCache.Slots.write(output, slots);
        }
        assertEquals(slots, PersistentFuelCache.Slots.read(
                new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))
        ));
    }
}
