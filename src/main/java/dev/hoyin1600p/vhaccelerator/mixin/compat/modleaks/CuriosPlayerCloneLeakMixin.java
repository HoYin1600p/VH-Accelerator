package dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakFixMetrics;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes Curios 5.0.9.2's {@code CuriosEventHandler.playerClone} calling
 * {@link Player#revive()} instead of {@link Player#reviveCaps()} and never
 * calling {@link Player#invalidateCaps()} afterward, which leaves dead/cloned
 * player capabilities permanently revived.
 */
@Pseudo
@Mixin(targets = "top.theillusivec4.curios.common.event.CuriosEventHandler", remap = false)
public final class CuriosPlayerCloneLeakMixin {
    @Redirect(
            method = "playerClone(Lnet/minecraftforge/event/entity/player/PlayerEvent$Clone;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;revive()V"
            ),
            remap = false,
            require = 0
    )
    private void vha$reviveCapsOnly(Player original) {
        original.reviveCaps();
        ModLeakFixMetrics.recordCuriosCloneRevive();
    }

    @Inject(
            method = "playerClone(Lnet/minecraftforge/event/entity/player/PlayerEvent$Clone;)V",
            at = @At("TAIL"),
            remap = false,
            require = 0
    )
    private void vha$invalidateOriginalCaps(PlayerEvent.Clone event, CallbackInfo ci) {
        Player original = event.getOriginal();
        if (original != null) {
            original.invalidateCaps();
            ModLeakFixMetrics.recordCuriosCloneInvalidate();
        }
    }
}
