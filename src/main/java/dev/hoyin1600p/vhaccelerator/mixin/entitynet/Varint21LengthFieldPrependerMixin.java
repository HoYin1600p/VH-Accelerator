package dev.hoyin1600p.vhaccelerator.mixin.entitynet;

import dev.hoyin1600p.vhaccelerator.network.VarIntSupport;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Varint21LengthFieldPrepender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates the per-packet {@code FriendlyByteBuf} wrapper allocation in
 * {@link Varint21LengthFieldPrepender#encode}.
 */
@Mixin(Varint21LengthFieldPrepender.class)
public abstract class Varint21LengthFieldPrependerMixin {
    @Inject(
            method = "encode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Lio/netty/buffer/ByteBuf;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void vha$encodeWithoutWrapper(
            ChannelHandlerContext ctx,
            ByteBuf msg,
            ByteBuf out,
            CallbackInfo ci
    ) {
        VarIntSupport.encodeVarInt21Frame(msg, out);
        ci.cancel();
    }
}
