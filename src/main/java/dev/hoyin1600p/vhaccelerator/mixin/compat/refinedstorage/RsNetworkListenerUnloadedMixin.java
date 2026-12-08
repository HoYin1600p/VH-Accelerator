package dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsUnloadedChunkHandler;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips unloaded INetworkNode ticks in RS NetworkListener.onLevelTick and drains debounced
 * late-load reconnects at tick tail.
 */
@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.network.NetworkListener", remap = false)
public abstract class RsNetworkListenerUnloadedMixin {
    @Redirect(
            method = "onLevelTick(Lnet/minecraftforge/event/TickEvent$WorldTickEvent;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/refinedmods/refinedstorage/api/network/node/INetworkNode;update()V",
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private void vhaccelerator$tickLoadedNode(@Coerce Object node) {
        RsUnloadedChunkHandler.tickLoadedNode(node);
    }

    @Inject(
            method = "onLevelTick(Lnet/minecraftforge/event/TickEvent$WorldTickEvent;)V",
            at = @At("TAIL"),
            require = 0,
            remap = false
    )
    private void vhaccelerator$drainDelayedReconnects(TickEvent.WorldTickEvent event, CallbackInfo ci) {
        RsUnloadedChunkHandler.onLevelTickEnd(event);
    }
}
