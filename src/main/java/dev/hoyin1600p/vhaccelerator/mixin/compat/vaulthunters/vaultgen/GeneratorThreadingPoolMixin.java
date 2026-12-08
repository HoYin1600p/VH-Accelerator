package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenExecutors;
import iskallia.vault.core.world.generator.GeneratorThreading;
import java.util.concurrent.ExecutorService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scales {@code Vault-Gen}'s {@code ThreadPoolExecutor} core size from {@code 1} up to VHA's
 * conservative worker cap ({@code cpus/2} clamped {@code [2..4]}, with
 * {@code allowCoreThreadTimeOut(true)}) so bedrock fills and section placements do not serialize
 * behind a single thread until 135 tasks pile up in {@code OverflowExecutor}'s queue.
 */
@Mixin(value = GeneratorThreading.class, remap = false)
public abstract class GeneratorThreadingPoolMixin {
    @Inject(method = "createGeneratorExecutor", at = @At("RETURN"), remap = false)
    private static void vhaccelerator$scaleGeneratorPool(CallbackInfoReturnable<ExecutorService> cir) {
        VaultGenExecutors.configureGeneratorPool(cir.getReturnValue());
    }
}
