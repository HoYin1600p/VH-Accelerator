package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ActiveNavigationTracker;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickSupport;
import dev.hoyin1600p.vhaccelerator.tick.TrackableNavigation;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Notifies {@link ActiveNavigationTracker} when a tracked mob's {@link PathNavigation}
 * transitions between idle and actively following a path.
 */
@Mixin(PathNavigation.class)
public abstract class PathNavigationActiveTrackingMixin implements TrackableNavigation {
    @Shadow
    @Final
    protected Mob mob;

    @Shadow
    @Nullable
    protected Path path;

    @Unique
    private boolean vha$markedActive;

    @Unique
    private byte vha$alwaysActiveState; // 0 = unknown, 1 = false, 2 = true

    @Override
    public boolean vha$shouldTrackAsActive() {
        byte state = this.vha$alwaysActiveState;
        if (state == 0) {
            state = ServerTickSupport.overridesShouldRecomputePath(this.getClass()) ? (byte) 2 : (byte) 1;
            this.vha$alwaysActiveState = state;
        }
        if (state == 2) {
            return true;
        }
        Path current = this.path;
        return current != null && !current.isDone() && current.getNodeCount() != 0;
    }

    @Override
    public void vha$syncActiveState() {
        boolean active = this.vha$shouldTrackAsActive();
        // Active navigations report every time so a mob that was untracked and re-tracked recovers.
        if ((active || this.vha$markedActive)
                && this.mob.level instanceof ActiveNavigationTracker tracker) {
            this.vha$markedActive = tracker.vha$reportNavigation(this.mob, this, active);
        }
    }

    @Inject(method = "moveTo(Lnet/minecraft/world/level/pathfinder/Path;D)Z", at = @At("RETURN"))
    private void vha$afterMoveTo(Path path, double speed, CallbackInfoReturnable<Boolean> cir) {
        this.vha$syncActiveState();
    }

    @Inject(method = "stop", at = @At("RETURN"))
    private void vha$afterStop(CallbackInfo ci) {
        this.vha$syncActiveState();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void vha$afterTick(CallbackInfo ci) {
        this.vha$syncActiveState();
    }

    @Inject(method = "recomputePath", at = @At("RETURN"))
    private void vha$afterRecomputePath(CallbackInfo ci) {
        this.vha$syncActiveState();
    }
}
