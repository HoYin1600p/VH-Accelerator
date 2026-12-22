package dev.hoyin1600p.vhaccelerator.mixin.compat.distanthorizons;

import dev.hoyin1600p.vhaccelerator.compat.optin.ThirdPartyPerfFlags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Distant Horizons 3.3.5: optionally drop its forced full collections on world changes. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.api.internal.SharedApi", remap = false)
public abstract class DistantHorizonsNoExplicitGcMixin {
    @Redirect(
            method = {"setDhWorld", "finishAsyncClientWorldClose"},
            at = @At(value = "INVOKE", target = "Ljava/lang/System;gc()V", remap = false),
            require = 0,
            remap = false
    )
    private static void vha$skipExplicitGc() {
        if (!ThirdPartyPerfFlags.suppressDhExplicitGc()) {
            System.gc();
        }
    }
}
