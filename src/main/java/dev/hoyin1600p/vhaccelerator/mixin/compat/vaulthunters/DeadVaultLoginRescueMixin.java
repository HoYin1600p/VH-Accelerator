package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.DeadVaultLoginRescue;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Intercepts the saved login dimension in {@link PlayerList#placeNewPlayer} so players
 * returning to a missing, deleting, or finished Vault dimension are relocated to a safe
 * spawn destination before vanilla falls back to overworld at raw Vault coordinates.
 */
@Mixin(PlayerList.class)
public abstract class DeadVaultLoginRescueMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @ModifyVariable(
            method = "placeNewPlayer",
            at = @At("STORE"),
            ordinal = 0
    )
    private ResourceKey<Level> vha$rescueDeadVaultLoginDimension(
            ResourceKey<Level> savedDimension,
            Connection connection,
            ServerPlayer player
    ) {
        return DeadVaultLoginRescue.resolveLoginDimension(this.server, player, savedDimension);
    }
}
