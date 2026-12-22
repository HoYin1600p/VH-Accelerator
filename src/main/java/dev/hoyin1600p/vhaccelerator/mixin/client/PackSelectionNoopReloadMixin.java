package dev.hoyin1600p.vhaccelerator.mixin.client;

import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.client.resource.PackSelectionGuard;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.OptionsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips the reload after the resource pack screen when the active packs are
 * unchanged. Hooks OptionsScreen, which receives that screen's result, so F3+T
 * and every other reload path are untouched.
 */
@Mixin(OptionsScreen.class)
public abstract class PackSelectionNoopReloadMixin {
    @Unique
    private List<String> vhaccelerator$selectionBefore;

    // Runs again on return from the pack screen, after that result was handled.
    @Inject(method = "init", at = @At("RETURN"), require = 0)
    private void vhaccelerator$rememberSelection(CallbackInfo callback) {
        vhaccelerator$selectionBefore = PackSelectionGuard.snapshot(
                Minecraft.getInstance().getResourcePackRepository().getSelectedIds());
    }

    @Redirect(
            method = "updatePackList",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;reloadResourcePacks()Ljava/util/concurrent/CompletableFuture;"),
            require = 0
    )
    private CompletableFuture<Void> vhaccelerator$skipNoopReload(Minecraft minecraft) {
        if (VHAcceleratorClientConfig.optimizationsEnabled()
                && PackSelectionGuard.shouldSkipReload(vhaccelerator$selectionBefore,
                        minecraft.getResourcePackRepository().getSelectedIds())) {
            return CompletableFuture.completedFuture(null);
        }
        return minecraft.reloadResourcePacks();
    }
}
