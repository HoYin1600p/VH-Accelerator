package dev.hoyin1600p.vhaccelerator.mixin.compat.quark;

import dev.hoyin1600p.vhaccelerator.compat.quark.QuarkModuleOrderSupport;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ensures Quark's {@code ModuleFinder.getFoundModules()} returns modules in deterministic
 * class-name order rather than {@code HashMap} identity-hash order.
 */
@Pseudo
@Mixin(targets = "vazkii.quark.base.module.ModuleFinder", remap = false)
public abstract class QuarkModuleOrderMixin {
    @Inject(
            method = "getFoundModules()Ljava/util/Map;",
            at = @At("RETURN"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vhaccelerator$sortFoundModules(CallbackInfoReturnable<Map<?, ?>> cir) {
        Map<?, ?> found = cir.getReturnValue();
        if (found != null) {
            cir.setReturnValue(QuarkModuleOrderSupport.sortByClassName(found));
        }
    }
}
