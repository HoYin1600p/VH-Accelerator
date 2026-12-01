package dev.hoyin1600p.vhaccelerator.mixin.entitynet;

import dev.hoyin1600p.vhaccelerator.network.EntityAndNetworkMetrics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Short-circuits {@code Entity.collide(Vec3)} when movement is zero ({@code lengthSqr == 0}),
 * skipping the {@code AABB.expandTowards} allocation and {@code Level.getEntityCollisions}
 * lookup whose result vanilla immediately discards on the next line.
 */
@Mixin(Entity.class)
public abstract class EntityZeroCollideMixin {
    @Inject(method = "collide", at = @At("HEAD"), cancellable = true)
    private void vha$skipZeroVelocityCollide(Vec3 vec, CallbackInfoReturnable<Vec3> cir) {
        if (vec.lengthSqr() == 0.0D) {
            EntityAndNetworkMetrics.recordZeroCollideElided();
            cir.setReturnValue(vec);
        }
    }
}
