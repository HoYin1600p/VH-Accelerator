package dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsUnloadedChunkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips ticking RS Networks whose controller chunk is unloaded and resets run/throttle state for reload recovery. */
@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.network.Network", remap = false)
public abstract class RsNetworkUnloadedSkipMixin {
    @Shadow
    @Final
    private Level level;

    @Shadow
    @Final
    private BlockPos pos;

    @Shadow
    private boolean amILoaded;

    @Shadow
    private boolean couldRun;

    @Shadow
    private boolean throttlingDisabled;

    @Shadow
    private int ticksSinceUpdateChanged;

    @Shadow
    private int ticksSinceEnergyTypeChanged;

    @Inject(method = "update()V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void vhaccelerator$skipUnloadedNetworkUpdate(CallbackInfo ci) {
        if (!RsUnloadedChunkHandler.shouldTickNetwork(this.level, this.pos)) {
            if (RsUnloadedChunkHandler.isServerThreadUnloaded(this.level, this.pos)) {
                this.amILoaded = false;
                this.couldRun = false;
                this.throttlingDisabled = true;
                this.ticksSinceUpdateChanged = 0;
                this.ticksSinceEnergyTypeChanged = 0;
            }
            ci.cancel();
        }
    }
}
