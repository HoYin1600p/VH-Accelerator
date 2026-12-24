package dev.hoyin1600p.vhaccelerator.mixin.client;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.RawGlyph;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.client.font.FontGlyphClaim;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.MissingGlyph;
import net.minecraft.client.gui.font.glyphs.WhiteGlyph;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces FontSet's "ask every provider about every code point" loop with
 * {@link FontGlyphClaim} when all providers are vanilla types. Named after the
 * work item; the loop lives in FontSet, not FontManager.
 */
@Mixin(FontSet.class)
public abstract class FontManagerReverseClaimMixin {
    @Shadow @Final private List<GlyphProvider> providers;
    @Shadow @Final private Int2ObjectMap<BakedGlyph> glyphs;
    @Shadow @Final private Int2ObjectMap<GlyphInfo> glyphInfos;
    @Shadow @Final private Int2ObjectMap<IntList> glyphsByWidth;
    @Shadow private BakedGlyph missingGlyph;
    @Shadow private BakedGlyph whiteGlyph;

    @Shadow protected abstract void closeProviders();
    @Shadow protected abstract void closeTextures();
    @Shadow protected abstract BakedGlyph stitch(RawGlyph glyph);
    @Shadow protected abstract GlyphInfo getGlyphInfoForSpace(int codePoint);

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$claimGlyphs(List<GlyphProvider> incoming, CallbackInfo callback) {
        if (!VHAcceleratorClientConfig.optimizationsEnabled() || !FontGlyphClaim.canClaim(incoming)) {
            return;
        }
        callback.cancel();
        closeProviders();
        closeTextures();
        glyphs.clear();
        glyphInfos.clear();
        glyphsByWidth.clear();
        missingGlyph = stitch(MissingGlyph.INSTANCE);
        whiteGlyph = stitch(WhiteGlyph.INSTANCE);
        Set<GlyphProvider> used = FontGlyphClaim.<GlyphProvider, GlyphInfo>claim(
                incoming,
                provider -> provider.getSupportedGlyphs(),
                codePoint -> getGlyphInfoForSpace(codePoint),
                (provider, codePoint) -> provider.getGlyph(codePoint),
                (codePoint, glyph) -> {
                    if (glyph != MissingGlyph.INSTANCE) {
                        int width = Mth.ceil(glyph.getAdvance(false));
                        IntList sameWidth = glyphsByWidth.get(width);
                        if (sameWidth == null) {
                            sameWidth = new IntArrayList();
                            glyphsByWidth.put(width, sameWidth);
                        }
                        sameWidth.add(codePoint);
                    }
                });
        for (GlyphProvider provider : incoming) {
            if (used.contains(provider)) {
                providers.add(provider);
            }
        }
    }
}
