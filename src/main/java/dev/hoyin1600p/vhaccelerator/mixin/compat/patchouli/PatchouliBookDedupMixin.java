package dev.hoyin1600p.vhaccelerator.mixin.compat.patchouli;

import dev.hoyin1600p.vhaccelerator.client.compat.patchouli.PatchouliReloadSlicer;
import dev.hoyin1600p.vhaccelerator.client.compat.patchouli.PatchouliStackDedup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Finishes any queued book reloads before opening a book GUI, and deduplicates
 * empty item NBT tags once {@code ClientBookRegistry#reload(boolean)} returns.
 */
@Pseudo
@Mixin(targets = "vazkii.patchouli.client.book.ClientBookRegistry", remap = false)
public abstract class PatchouliBookDedupMixin {
    @Inject(method = "displayBookGui", at = @At("HEAD"), require = 0, remap = false)
    private void vhaccelerator$finishPendingReloads(CallbackInfo callback) {
        PatchouliReloadSlicer.flushAll();
    }

    @Inject(method = "reload(Z)V", at = @At("RETURN"), require = 0, remap = false)
    private void vhaccelerator$dedupBookStacks(boolean isOverride, CallbackInfo callback) {
        PatchouliStackDedup.scheduleAfterReload();
    }
}
