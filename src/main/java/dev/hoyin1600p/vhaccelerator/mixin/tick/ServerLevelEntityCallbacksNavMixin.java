package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ActiveNavigationTracker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps {@link ActiveNavigationTracker} synchronized whenever mobs start or stop
 * tracking in {@code ServerLevel$EntityCallbacks}.
 */
@Mixin(targets = "net.minecraft.server.level.ServerLevel$EntityCallbacks")
public abstract class ServerLevelEntityCallbacksNavMixin {
    @Unique
    private ServerLevel vha$serverLevel;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vha$captureServerLevel(ServerLevel level, CallbackInfo ci) {
        this.vha$serverLevel = level;
    }

    @Inject(method = "onTrackingStart(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void vha$onMobTrackingStart(Entity entity, CallbackInfo ci) {
        if (entity instanceof Mob mob && this.vha$serverLevel instanceof ActiveNavigationTracker tracker) {
            tracker.vha$onMobTrackingStart(mob);
        }
    }

    @Inject(method = "onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void vha$onMobTrackingEnd(Entity entity, CallbackInfo ci) {
        if (entity instanceof Mob mob && this.vha$serverLevel instanceof ActiveNavigationTracker tracker) {
            tracker.vha$onMobTrackingEnd(mob);
        }
    }
}
