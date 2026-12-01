package dev.hoyin1600p.vhaccelerator.mixin.entitynet;

import dev.hoyin1600p.vhaccelerator.network.EntityAndNetworkMetrics;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Avoids allocating a {@code Stream} and {@code Iterator} via
 * {@code entity.getIndirectPassengers()} inside {@code ChunkMap$TrackedEntity.getEffectiveRange()}
 * for the ~99.9% of tracked entities that have no passengers.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityFastRangeMixin {
    @Shadow
    @Final
    Entity entity;

    @Shadow
    @Final
    private int range;

    @Shadow
    private int scaledRange(int baseRange) {
        throw new AssertionError();
    }

    @Inject(method = "getEffectiveRange", at = @At("HEAD"), cancellable = true)
    private void vha$fastNonVehicleRange(CallbackInfoReturnable<Integer> cir) {
        if (!this.entity.isVehicle()) {
            EntityAndNetworkMetrics.recordTrackedRangeFastPath();
            cir.setReturnValue(this.scaledRange(this.range));
        }
    }
}
