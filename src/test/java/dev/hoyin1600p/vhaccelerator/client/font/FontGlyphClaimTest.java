package dev.hoyin1600p.vhaccelerator.client.font;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FontGlyphClaimTest {
    private record Provider(String name, Map<Integer, String> glyphs) {
        IntSet supported() {
            return new IntOpenHashSet(glyphs.keySet());
        }
    }

    private static final int SPACE = 32;

    private final Map<Integer, String> claimed = new HashMap<>();

    private Set<Provider> claim(List<Provider> providers) {
        return FontGlyphClaim.claim(
                providers,
                Provider::supported,
                code -> code == SPACE ? "space" : null,
                (provider, code) -> provider.glyphs().get(code),
                (code, glyph) -> assertNull(claimed.put(code, glyph), "claimed twice: " + code));
    }

    @Test
    void earlierProviderInPriorityOrderWins() {
        Provider pack = new Provider("pack", Map.of(65, "pack-A"));
        Provider vanilla = new Provider("vanilla", Map.of(65, "vanilla-A", 66, "vanilla-B"));

        Set<Provider> used = claim(List.of(pack, vanilla));

        assertEquals(Map.of(65, "pack-A", 66, "vanilla-B"), claimed);
        assertEquals(Set.of(pack, vanilla), used);
    }

    @Test
    void fullyShadowedProviderIsNotUsed() {
        Provider pack = new Provider("pack", Map.of(65, "pack-A"));
        Provider shadowed = new Provider("shadowed", Map.of(65, "old-A"));

        assertEquals(Set.of(pack), claim(List.of(pack, shadowed)));
    }

    @Test
    void spaceKeepsTheFixedGlyphAndCreditsTheFirstProvider() {
        Provider first = new Provider("first", Map.of(65, "first-A"));
        Provider second = new Provider("second", Map.of(SPACE, "second-space"));

        Set<Provider> used = claim(List.of(first, second));

        assertEquals("space", claimed.get(SPACE));
        assertEquals(Set.of(first), used);
    }

    @Test
    void spaceIsAbsentWhenNoProviderListsIt() {
        claim(List.of(new Provider("only", Map.of(65, "A"))));

        assertFalse(claimed.containsKey(SPACE));
    }

    @Test
    void listedCodeWithoutAGlyphFallsThrough() {
        Map<Integer, String> holes = new HashMap<>();
        holes.put(65, null);
        Provider first = new Provider("first", holes);
        Provider second = new Provider("second", Map.of(65, "second-A"));

        Set<Provider> used = claim(List.of(first, second));

        assertEquals("second-A", claimed.get(65));
        assertEquals(Set.of(second), used);
    }

    @Test
    void unknownProviderTypesAreNotClaimable() {
        assertFalse(FontGlyphClaim.canClaim(List.of(new Object())));
        assertTrue(FontGlyphClaim.canClaim(List.of()));
    }
}
