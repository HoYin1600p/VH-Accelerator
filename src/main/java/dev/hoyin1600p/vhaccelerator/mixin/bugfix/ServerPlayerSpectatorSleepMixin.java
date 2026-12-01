package dev.hoyin1600p.vhaccelerator.mixin.bugfix;

import dev.hoyin1600p.vhaccelerator.bugfix.VanillaBugFixMetrics;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes MC-119417: switching a sleeping player to Spectator mode leaves them stuck in
 * the sleeping pose because {@code ServerPlayer.setGameMode} dismounts passengers and
 * vehicles but does not wake the player.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerSpectatorSleepMixin {
    @Inject(
            method = "setGameMode",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;stopRiding()V"
            )
    )
    private void vha$wakeBeforeSpectator(GameType gameMode, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (self.isSleeping()) {
            self.stopSleepInBed(true, true);
            VanillaBugFixMetrics.recordSpectatorSleepWake();
        }
    }
}
