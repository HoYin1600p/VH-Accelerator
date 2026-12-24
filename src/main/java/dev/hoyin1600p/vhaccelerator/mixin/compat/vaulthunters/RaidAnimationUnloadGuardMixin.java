package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadGuard;
import iskallia.vault.core.vault.challenge.raid.RaidAnimation;
import iskallia.vault.util.ServerScheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Wraps {@link RaidAnimation}'s {@link ServerScheduler} hatch tasks (including the delay-0
 * {@code setBlock} and delayed sound/template steps) so tasks never touch an inactive or closed
 * {@code VirtualWorld} after a raid vault unloads.
 */
@Mixin(value = RaidAnimation.class, remap = false)
public abstract class RaidAnimationUnloadGuardMixin {
    @Redirect(
            method = "onTick",
            at = @At(
                    value = "INVOKE",
                    target = "Liskallia/vault/util/ServerScheduler;schedule(ILjava/lang/Runnable;)V"
            ),
            require = 0
    )
    private void vhaccelerator$guardScheduledHatchTask(
            ServerScheduler scheduler,
            int delay,
            Runnable task,
            ServerLevel world,
            BlockPos pos) {
        Runnable guarded = task;
        try {
            guarded = VaultChallengeUnloadGuard.wrapWorldTask(world, task, "RaidAnimation.onTick");
        } catch (LinkageError ignored) {
            // Older 3.20.x layouts lack base.ChallengeManager; fall back to the original task.
        }
        scheduler.schedule(delay, guarded);
    }
}
