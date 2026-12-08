package dev.hoyin1600p.vhaccelerator.mixin.bugfix;

import dev.hoyin1600p.vhaccelerator.bugfix.OffThreadDisconnectSupport;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Prevents watchdog deadlocks when {@link ServerGamePacketListenerImpl#disconnect} is called
 * from a non-server worker thread while the server thread is waiting on that worker.
 *
 * <p>Deliberately inherits {@code defaultRequire = 1} from {@code vhaccelerator.mixins.json}
 * so any unexpected third-party redirect conflict on {@code executeBlocking} fails fast instead
 * of silently dropping deadlock protection (MasuCraftFixes is explicitly yielded to in
 * {@code MixinGateRules}).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class OffThreadDisconnectDeadlockMixin {
    @Shadow
    public ServerPlayer player;

    @Redirect(
            method = "disconnect(Lnet/minecraft/network/chat/Component;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;executeBlocking(Ljava/lang/Runnable;)V"
            )
    )
    private void vha$deferOffThreadDisconnect(MinecraftServer server, Runnable task) {
        OffThreadDisconnectSupport.scheduleDisconnection(
                server,
                task,
                OffThreadDisconnectSupport.resolvePlayerName(this.player)
        );
    }
}
