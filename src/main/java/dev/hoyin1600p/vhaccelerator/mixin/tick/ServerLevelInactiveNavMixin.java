package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ActiveNavigationIndex;
import dev.hoyin1600p.vhaccelerator.tick.ActiveNavigationTracker;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.TrackableNavigation;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks the subset of {@code ServerLevel.navigatingMobs} that actually have an
 * active {@link PathNavigation} path so block updates skip collision-shape diffs and
 * dimension-wide mob scans for idle mobs (Lithium {@code entity/inactive_navigations}).
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelInactiveNavMixin implements ActiveNavigationTracker {
    @Shadow
    @Final
    Set<Mob> navigatingMobs;

    @Unique
    private final ActiveNavigationIndex<Mob, Object> vha$activeNavigations = new ActiveNavigationIndex<>();

    @Override
    public void vha$onMobTrackingStart(Mob mob) {
        this.vha$activeNavigations.track(mob);
        // While mounted this is the vehicle's navigation, which reports for the vehicle.
        PathNavigation nav = mob.getNavigation();
        if (nav instanceof TrackableNavigation trackable) {
            trackable.vha$syncActiveState();
        } else {
            this.vha$activeNavigations.report(mob, nav, true);
        }
    }

    @Override
    public void vha$onMobTrackingEnd(Mob mob) {
        this.vha$activeNavigations.untrack(mob);
    }

    @Override
    public boolean vha$reportNavigation(Mob mob, TrackableNavigation navigation, boolean active) {
        return this.vha$activeNavigations.report(mob, navigation, active);
    }

    @Inject(
            method = "sendBlockUpdated",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
                    ordinal = 0
            ),
            cancellable = true
    )
    private void vha$skipWhenNoActiveNavigations(
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            int flags,
            CallbackInfo ci
    ) {
        if (this.vha$activeNavigations.activeMobs().isEmpty()) {
            ServerTickMetrics.recordBlockUpdateSkippedEmpty(this.navigatingMobs.size());
            ci.cancel();
        }
    }

    @Redirect(
            method = "sendBlockUpdated",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Set;iterator()Ljava/util/Iterator;"
            )
    )
    private Iterator<Mob> vha$iterateActiveNavigations(Set<Mob> originalNavigatingMobs) {
        if (originalNavigatingMobs == this.navigatingMobs) {
            Set<Mob> active = this.vha$activeNavigations.activeMobs();
            ServerTickMetrics.recordBlockUpdateScanned(
                    active.size(),
                    originalNavigatingMobs.size()
            );
            return active.iterator();
        }
        return originalNavigatingMobs.iterator();
    }
}
