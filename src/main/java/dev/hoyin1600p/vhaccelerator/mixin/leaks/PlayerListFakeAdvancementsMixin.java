package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import dev.hoyin1600p.vhaccelerator.leaks.FakePlayerAdvancementsCleanup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraftforge.common.util.FakePlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps Forge {@link FakePlayer} instances out of {@link PlayerList}'s permanent
 * advancements map and unregisters their advancement criterion listeners.
 */
@Mixin(PlayerList.class)
public abstract class PlayerListFakeAdvancementsMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Inject(method = "getPlayerAdvancements", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$isolateFakePlayerAdvancements(
            ServerPlayer player,
            CallbackInfoReturnable<PlayerAdvancements> cir) {
        if (player instanceof FakePlayer) {
            cir.setReturnValue(FakePlayerAdvancementsCleanup.getOrCreate(
                    (PlayerList) (Object) this, this.server, player));
        }
    }
}
