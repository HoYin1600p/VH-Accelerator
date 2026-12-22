package dev.hoyin1600p.vhaccelerator.mixin.network;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.network.NettyFlushConsolidationSupport;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opt-in Netty flush consolidation hook on {@link Connection#channelActive} (default off). */
@Mixin(Connection.class)
public abstract class ConnectionFlushConsolidationMixin {
    @Inject(method = "channelActive", at = @At("TAIL"), require = 0)
    private void vhaccelerator$installFlushConsolidation(ChannelHandlerContext ctx, CallbackInfo callback) {
        if (!BootstrapCompareMode.enabled() && ctx != null && ctx.channel() != null) {
            NettyFlushConsolidationSupport.install(ctx.channel().pipeline());
        }
    }
}
