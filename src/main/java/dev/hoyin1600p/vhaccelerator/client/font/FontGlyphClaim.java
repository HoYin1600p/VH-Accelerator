package dev.hoyin1600p.vhaccelerator.client.font;

import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Single-pass glyph claiming for a font's provider list. The list arrives in
 * priority order (Minecraft reverses the definitions first), and the first
 * provider with a glyph owns the code point. Each provider is only asked about
 * the code points it reports, so providers must not under-report them.
 */
public final class FontGlyphClaim {
    /** Providers whose supported set covers every glyph they can return. */
    private static final Set<String> CONSISTENT_PROVIDERS = Set.of(
            "com.mojang.blaze3d.font.TrueTypeGlyphProvider",
            "net.minecraft.client.gui.font.providers.BitmapProvider",
            "net.minecraft.client.gui.font.providers.LegacyUnicodeBitmapsProvider");

    @FunctionalInterface
    public interface Lookup<P, G> {
        G glyph(P provider, int codePoint);
    }

    @FunctionalInterface
    public interface Sink<G> {
        void claimed(int codePoint, G glyph);
    }

    private FontGlyphClaim() {
    }

    public static boolean canClaim(List<?> providers) {
        for (Object provider : providers) {
            if (!CONSISTENT_PROVIDERS.contains(provider.getClass().getName())) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param fixed glyph for code points the game defines itself (space,
     *              zero-width joiner); null otherwise. As in vanilla, such a
     *              glyph is credited to the first provider in the list.
     * @return the providers that own at least one code point
     */
    public static <P, G> Set<P> claim(
            List<P> providers,
            Function<? super P, ? extends IntSet> supported,
            IntFunction<? extends G> fixed,
            Lookup<? super P, ? extends G> lookup,
            Sink<? super G> sink
    ) {
        IntOpenHashSet claimed = new IntOpenHashSet();
        Set<P> used = new HashSet<>();
        for (P provider : providers) {
            for (IntIterator codes = supported.apply(provider).iterator(); codes.hasNext(); ) {
                int codePoint = codes.nextInt();
                if (claimed.contains(codePoint)) {
                    continue;
                }
                P owner = provider;
                G glyph = fixed.apply(codePoint);
                if (glyph != null) {
                    owner = providers.get(0);
                } else {
                    glyph = lookup.glyph(provider, codePoint);
                }
                if (glyph != null) {
                    claimed.add(codePoint);
                    used.add(owner);
                    sink.claimed(codePoint, glyph);
                }
            }
        }
        return used;
    }
}
