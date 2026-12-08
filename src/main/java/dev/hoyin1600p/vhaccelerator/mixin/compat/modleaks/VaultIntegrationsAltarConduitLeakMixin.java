package dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.compat.modleaks.VaultIntegrationsAltarConduitFix;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes {@code vaultintegrations} (1.0.16-1.0.22) {@code AltarConduitNode}
 * leaking AE2 {@code Grid} / {@code IManagedGridNode} instances on RS network
 * invalidation, double-{@code setupAE} calls, chunk unload, and orphan node
 * updates, while skipping unnecessary AE2 {@code Grid} creation for RS-linked
 * and unbound conduits.
 */
@Pseudo
@Mixin(targets = "iskallia.vaultintegrations.altar.AltarConduitNode", remap = false)
public final class VaultIntegrationsAltarConduitLeakMixin {
    @Inject(
            method = "setupAE(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vha$guardSetupAE(Level level, BlockPos pos, CallbackInfo ci) {
        if (VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(this, level, pos)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "updateAEConnections()Lnet/minecraft/core/BlockPos;",
            at = @At("HEAD"),
            require = 0,
            remap = false
    )
    private void vha$ensureAeNodeForUpdate(CallbackInfoReturnable<BlockPos> cir) {
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(this);
    }

    @Inject(
            method = "onDisconnected(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V",
            at = @At("HEAD"),
            require = 0,
            remap = false
    )
    private void vha$destroyAeNodeOnDisconnect(CallbackInfo ci) {
        VaultIntegrationsAltarConduitFix.destroyAeNode(this);
    }

    @Inject(
            method = "onDisconnected(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/refinedmods/refinedstorage/apiimpl/network/node/NetworkNode;onDisconnected(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V",
                    shift = At.Shift.AFTER,
                    remap = false
            ),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vha$skipBogusRemoveNodeOnLiveDisconnect(CallbackInfo ci) {
        if (VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(this)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "update()V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void vha$guardUnloadedOrOrphanUpdate(CallbackInfo ci) {
        if (VaultIntegrationsAltarConduitFix.handleUnloadedOrOrphanUpdate(this)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "disconnect()V",
            at = @At("TAIL"),
            require = 0,
            remap = false
    )
    private void vha$clearAeNodeAfterDisconnect(CallbackInfo ci) {
        VaultIntegrationsAltarConduitFix.destroyAeNode(this);
    }

    @Inject(
            method = "onConnected(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V",
            at = @At("TAIL"),
            require = 0,
            remap = false
    )
    private void vha$destroyAeNodeOnRsConnect(CallbackInfo ci) {
        VaultIntegrationsAltarConduitFix.destroyAeNode(this);
    }
}
