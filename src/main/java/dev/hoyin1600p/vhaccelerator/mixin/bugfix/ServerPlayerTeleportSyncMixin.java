package dev.hoyin1600p.vhaccelerator.mixin.bugfix;

import dev.hoyin1600p.vhaccelerator.bugfix.VanillaBugFixMetrics;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes MC-124177: {@code ServerPlayer.teleportTo(ServerLevel, ...)} sends a respawn
 * packet on cross-dimension teleports without re-syncing player abilities, active mob
 * effects, or resetting {@code lastSentExp}/{@code lastSentHealth}/{@code lastSentFood},
 * causing missing XP bars, lost potion HUDs, and broken flight after dimension travel.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTeleportSyncMixin {
    @Shadow
    public ServerGamePacketListenerImpl connection;

    @Shadow
    private float lastSentHealth;

    @Shadow
    private int lastSentFood;

    @Shadow
    private int lastSentExp;

    @Inject(
            method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/players/PlayerList;sendAllPlayerInfo(Lnet/minecraft/server/level/ServerPlayer;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void vha$resyncStateAfterCrossDimTeleport(
            ServerLevel targetLevel,
            double x,
            double y,
            double z,
            float yRot,
            float xRot,
            CallbackInfo ci
    ) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (this.connection == null) {
            return;
        }
        this.connection.send(new ClientboundPlayerAbilitiesPacket(self.getAbilities()));
        int effects = 0;
        for (MobEffectInstance effect : self.getActiveEffects()) {
            this.connection.send(new ClientboundUpdateMobEffectPacket(self.getId(), effect));
            effects++;
        }
        this.lastSentExp = -1;
        this.lastSentHealth = -1.0F;
        this.lastSentFood = -1;
        VanillaBugFixMetrics.recordTeleportSync(effects);
    }
}
