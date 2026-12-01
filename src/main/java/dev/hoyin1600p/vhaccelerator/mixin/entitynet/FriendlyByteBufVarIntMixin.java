package dev.hoyin1600p.vhaccelerator.mixin.entitynet;

import dev.hoyin1600p.vhaccelerator.network.EntityAndNetworkMetrics;
import dev.hoyin1600p.vhaccelerator.network.VarIntSupport;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pure-Java Krypton/Velocity {@code VarInt} size lookup table and bit-packed
 * multi-byte writes on {@link FriendlyByteBuf}.
 */
@Mixin(FriendlyByteBuf.class)
public abstract class FriendlyByteBufVarIntMixin {
    @Inject(method = "getVarIntSize", at = @At("HEAD"), cancellable = true)
    private static void vha$lookupVarIntSize(int value, CallbackInfoReturnable<Integer> cir) {
        EntityAndNetworkMetrics.markVarIntSizeActive();
        cir.setReturnValue(VarIntSupport.getVarIntSize(value));
    }

    @Inject(method = "writeVarInt", at = @At("HEAD"), cancellable = true)
    private void vha$fastWriteVarInt(int value, CallbackInfoReturnable<FriendlyByteBuf> cir) {
        EntityAndNetworkMetrics.markVarIntWriteActive();
        VarIntSupport.writeVarInt((ByteBuf) (Object) this, value);
        cir.setReturnValue((FriendlyByteBuf) (Object) this);
    }
}
