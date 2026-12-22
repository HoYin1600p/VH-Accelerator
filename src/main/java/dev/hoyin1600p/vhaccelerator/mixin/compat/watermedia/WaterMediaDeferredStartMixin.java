package dev.hoyin1600p.vhaccelerator.mixin.compat.watermedia;

import dev.hoyin1600p.vhaccelerator.compat.optin.WaterMediaStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/** WaterMedia 2.1.36: optionally start it without blocking mod construction. */
@Pseudo
@Mixin(targets = "org.watermedia.loaders.ForgeMCLoader", remap = false)
public abstract class WaterMediaDeferredStartMixin {
    @Redirect(
            method = "<init>",
            at = @At(value = "INVOKE", target = "Lorg/watermedia/WaterMedia;start()V", remap = false),
            require = 0,
            remap = false
    )
    private static void vha$startWaterMedia(@Coerce Object waterMedia) {
        WaterMediaStart.run(waterMedia);
    }
}
