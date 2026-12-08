package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenExecutors;
import iskallia.vault.init.ModConfigs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ModConfigs.class, remap = false)
public abstract class ModConfigsParallelCacheMixin {
    @Inject(method = "cacheTemplates", at = @At("HEAD"), cancellable = true, remap = false)
    private static void vha$cacheTemplatesParallel(CallbackInfo ci) {
        VaultGenExecutors.cacheTemplatesParallel();
        ci.cancel();
    }
}
