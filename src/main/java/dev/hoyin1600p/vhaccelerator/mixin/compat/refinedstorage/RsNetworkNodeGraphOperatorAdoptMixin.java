package dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsUnloadedChunkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards RS {@code NetworkNodeGraph$Operator.apply} against unloaded target positions and treats
 * nodes still owned by a different network whose controller chunk is unloaded as a graph edge
 * (cancelling traversal at that boundary instead of dropping blocks or merging foreign networks).
 */
@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.network.NetworkNodeGraph$Operator", remap = false)
public abstract class RsNetworkNodeGraphOperatorAdoptMixin {
    @Inject(
            method = "apply(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vhaccelerator$guardUnloadedPositionsAndForeignOwners(
            Level level,
            BlockPos pos,
            Direction side,
            CallbackInfo ci
    ) {
        if (RsUnloadedChunkHandler.beforeGraphOperatorApply(this, level, pos)) {
            ci.cancel();
        }
    }
}
