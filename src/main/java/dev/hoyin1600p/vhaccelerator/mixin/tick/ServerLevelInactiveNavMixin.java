package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ActiveNavigationTracker;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.TrackableNavigation;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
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
    private final ReferenceOpenHashSet<Mob> vha$activeNavigations = new ReferenceOpenHashSet<>();

    @Override
    public void vha$onMobTrackingStart(Mob mob) {
        PathNavigation nav = mob.getNavigation();
        if (nav instanceof TrackableNavigation trackable) {
            trackable.vha$onMobRegistered(this);
        } else {
            this.vha$activeNavigations.add(mob);
        }
    }

    @Override
    public void vha$onMobTrackingEnd(Mob mob) {
        PathNavigation nav = mob.getNavigation();
        if (nav instanceof TrackableNavigation trackable) {
            trackable.vha$onMobUnregistered();
        }
        this.vha$activeNavigations.remove(mob);
    }

    @Override
    public void vha$setMobNavigationActive(Mob mob, boolean active) {
        if (active) {
            this.vha$activeNavigations.add(mob);
        } else {
            this.vha$activeNavigations.remove(mob);
        }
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
        if (this.vha$activeNavigations.isEmpty()) {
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
            ServerTickMetrics.recordBlockUpdateScanned(
                    this.vha$activeNavigations.size(),
                    originalNavigatingMobs.size()
            );
            return this.vha$activeNavigations.iterator();
        }
        return originalNavigatingMobs.iterator();
    }
}
