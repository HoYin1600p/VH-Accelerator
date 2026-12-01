package dev.hoyin1600p.vhaccelerator.mixin.entitynet;

import dev.hoyin1600p.vhaccelerator.network.VarIntSupport;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import net.minecraft.network.Varint21FrameDecoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates per-packet {@code byte[3]}, {@code Unpooled.wrappedBuffer}, and
 * {@code FriendlyByteBuf} allocations in {@link Varint21FrameDecoder#decode}.
 */
@Mixin(Varint21FrameDecoder.class)
public abstract class Varint21FrameDecoderMixin {
    @Inject(method = "decode", at = @At("HEAD"), cancellable = true)
    private void vha$decodeWithoutAllocs(
            ChannelHandlerContext ctx,
            ByteBuf in,
            List<Object> out,
            CallbackInfo ci
    ) {
        VarIntSupport.decodeVarInt21Frame(in, out);
        ci.cancel();
    }
}
