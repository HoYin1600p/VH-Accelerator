package dev.hoyin1600p.vhaccelerator.mixin.compat.vhapi;

import dev.hoyin1600p.vhaccelerator.client.compat.vhapi.VhapiSyncSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips VHAPI's duplicate client-side config processor rebuilds when connected
 * to an integrated server that already loaded those configs in this JVM.
 */
@Pseudo
@Mixin(targets = "xyz.iwolfking.vhapi.networking.VHAPISyncDescriptor", remap = false)
public abstract class VhapiSyncSkipMixin {
    @Inject(
            method = "lambda$handle$3",
            at = @At(
                    value = "INVOKE",
                    target = "Lxyz/iwolfking/vhapi/api/loaders/lib/VHAPIDataLoader;gatherConfigsToProcessors()V",
                    remap = false
            ),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vhaccelerator$skipDuplicateSync(CallbackInfo callback) {
        if (VhapiSyncSupport.shouldSkipDuplicateClientSync()) {
            VhapiSyncSupport.logSkipOnce();
            callback.cancel();
        }
    }
}
