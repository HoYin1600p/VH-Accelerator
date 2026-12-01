package dev.hoyin1600p.vhaccelerator.mixin.compat.terrablender;

import dev.hoyin1600p.vhaccelerator.worldgen.LazyNamespacedSurfaceRule;
import java.util.Map;
import net.minecraft.world.level.levelgen.SurfaceRules;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces TerraBlender's eager {@code NamespacedSurfaceRuleSource.apply(Context)}
 * with {@link LazyNamespacedSurfaceRule}, compiling mod namespace surface rules
 * only when a biome from that namespace is actually encountered in the chunk
 * and inline-caching the last {@code Holder<Biome>} by identity.
 */
@Pseudo
@Mixin(targets = "terrablender.worldgen.surface.NamespacedSurfaceRuleSource", remap = false)
public final class TerraBlenderSurfaceRuleMixin {
    @Shadow
    @Final
    private SurfaceRules.RuleSource base;

    @Shadow
    @Final
    private Map<String, SurfaceRules.RuleSource> sources;

    @Inject(
            method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)"
                    + "Lnet/minecraft/world/level/levelgen/SurfaceRules$SurfaceRule;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void vha$lazyNamespacedRule(
            SurfaceRules.Context context,
            CallbackInfoReturnable<SurfaceRules.SurfaceRule> cir
    ) {
        if (this.base != null) {
            cir.setReturnValue(new LazyNamespacedSurfaceRule(context, this.base, this.sources));
        }
    }
}
