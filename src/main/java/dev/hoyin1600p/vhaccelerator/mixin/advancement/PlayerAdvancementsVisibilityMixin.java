package dev.hoyin1600p.vhaccelerator.mixin.advancement;

import dev.hoyin1600p.vhaccelerator.advancement.VisibilityWorklist;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import net.minecraft.advancements.Advancement;
import net.minecraft.server.PlayerAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * During the login pass, defers vanilla's recursive visibility propagation into a worklist so
 * each advancement runs vanilla's own {@code ensureVisibility} body exactly once.
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsVisibilityMixin {
    @Unique
    private VisibilityWorklist<Advancement> vha$visibilityPass;

    @Shadow
    private void ensureVisibility(Advancement advancement) {
        throw new AssertionError();
    }

    @Inject(method = "ensureAllVisible", at = @At("HEAD"), require = 0)
    private void vha$beginVisibilityPass(CallbackInfo ci) {
        this.vha$visibilityPass = VHAcceleratorConfig.COMMON_SPEC.isLoaded()
                && VHAcceleratorConfig.commonOptimizationsEnabled()
                ? new VisibilityWorklist<>()
                : null;
    }

    @Inject(method = "ensureVisibility", at = @At("HEAD"), cancellable = true, require = 0)
    private void vha$deferVisibility(Advancement advancement, CallbackInfo ci) {
        VisibilityWorklist<Advancement> pass = this.vha$visibilityPass;
        if (pass != null && !pass.claim(advancement)) {
            pass.offer(advancement);
            ci.cancel();
        }
    }

    @Inject(method = "ensureAllVisible", at = @At("RETURN"), require = 0)
    private void vha$drainVisibilityPass(CallbackInfo ci) {
        VisibilityWorklist<Advancement> pass = this.vha$visibilityPass;
        if (pass == null) {
            return;
        }
        try {
            for (Advancement next = pass.poll(); next != null; next = pass.poll()) {
                this.ensureVisibility(next);
            }
        } finally {
            this.vha$visibilityPass = null;
        }
    }
}
