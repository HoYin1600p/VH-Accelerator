package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadGuard;
import iskallia.vault.core.vault.challenge.base.animation.AbstractChallengeAnimation;
import iskallia.vault.core.world.template.PlacementSettings;
import iskallia.vault.core.world.template.Template;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips challenge animation template placement when the target {@code VirtualWorld} is unloaded,
 * deleting, or closed so delayed or stray animation writes cannot stall on {@code IOWorker}. The
 * deferred {@code TickTask} chunk sync queued by {@code place} is guarded the same way when it runs.
 */
@Mixin(value = AbstractChallengeAnimation.class, remap = false)
public abstract class ChallengeAnimationUnloadGuardMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$skipPlaceOnInactiveWorld(
            ServerLevel world,
            Template template,
            BlockPos pos,
            Consumer<PlacementSettings> configurator,
            CallbackInfo ci) {
        if (VaultChallengeUnloadGuard.shouldSkipInactiveWorldAction(world, "ChallengeAnimation.place")) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "place",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;tell(Ljava/lang/Runnable;)V",
                    remap = true
            ),
            require = 0
    )
    private void vhaccelerator$guardDeferredChunkSync(
            MinecraftServer server,
            Runnable task,
            ServerLevel world,
            Template template,
            BlockPos pos,
            Consumer<PlacementSettings> configurator) {
        if (task instanceof TickTask tickTask) {
            server.tell(VaultChallengeUnloadGuard.wrapWorldTickTask(
                    world, tickTask, "ChallengeAnimation.place.sync"));
            return;
        }
        server.execute(VaultChallengeUnloadGuard.wrapWorldTask(
                world, task, "ChallengeAnimation.place.sync"));
    }
}
