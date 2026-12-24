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
 * <p>Official Vault Hunters {@code 22.0.3-remastered.7297+} / {@code 3.22.3.7297+} and
 * MasuCraftFixes are yielded to up front in {@code MixinGateRules}. As a belt-and-suspenders
 * safety net for unnumbered or custom Vault forks that also ship a default-priority ({@code 1000})
 * {@code @Redirect} on {@code executeBlocking}, this mixin runs at {@code priority = 900} (without
 * {@code @Final}) and {@code require = 0}: in Sponge Mixin {@code RedirectInjector}, a higher
 * priority wins a {@code @Redirect} conflict during {@code PREINJECT}, so any competing
 * priority-{@code 1000} redirect claims the call site and VHA skips cleanly instead of crashing
 * FML {@code CONSTRUCT}.
 */
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 900)
public abstract class OffThreadDisconnectDeadlockMixin {
    @Shadow
    public ServerPlayer player;

    @Redirect(
            method = "disconnect(Lnet/minecraft/network/chat/Component;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;executeBlocking(Ljava/lang/Runnable;)V"
            ),
            require = 0
    )
    private void vha$deferOffThreadDisconnect(MinecraftServer server, Runnable task) {
        OffThreadDisconnectSupport.scheduleDisconnection(
                server,
                task,
                OffThreadDisconnectSupport.resolvePlayerName(this.player)
        );
    }
}
