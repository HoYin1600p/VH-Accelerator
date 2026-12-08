package dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsUnloadedChunkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cancels RS NetworkNodeGraph.invalidate when the controller or origin chunk is not loaded. */
@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.network.NetworkNodeGraph", remap = false)
public abstract class RsNetworkNodeGraphUnloadedMixin {
    @Inject(
            method = "invalidate(Lcom/refinedmods/refinedstorage/api/util/Action;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vhaccelerator$skipUnloadedGraphInvalidate(
            @Coerce Object action,
            Level level,
            BlockPos origin,
            CallbackInfo ci
    ) {
        if (RsUnloadedChunkHandler.shouldSkipGraphInvalidate(this, level, origin)) {
            ci.cancel();
        }
    }
}
