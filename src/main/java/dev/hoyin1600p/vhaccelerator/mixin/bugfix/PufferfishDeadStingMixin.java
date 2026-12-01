package dev.hoyin1600p.vhaccelerator.mixin.bugfix;

import dev.hoyin1600p.vhaccelerator.bugfix.VanillaBugFixMetrics;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes MC-155509: dying pufferfish continue to sting and poison players during their
 * death animation because {@code Pufferfish.playerTouch} never checks {@code isAlive()}.
 */
@Mixin(Pufferfish.class)
public abstract class PufferfishDeadStingMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void vha$skipDeadPufferfishSting(Player player, CallbackInfo ci) {
        Pufferfish self = (Pufferfish) (Object) this;
        if (!self.isAlive()) {
            VanillaBugFixMetrics.recordDeadPufferfishStingBlocked();
            ci.cancel();
        }
    }
}
