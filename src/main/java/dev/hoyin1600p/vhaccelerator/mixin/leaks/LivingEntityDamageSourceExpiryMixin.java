package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla only expires {@code lastDamageSource} when something reads it, so an unread source keeps
 * its attacker (and that attacker's level) reachable for as long as the victim lives.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageSourceExpiryMixin {
    @Inject(method = "baseTick", at = @At("TAIL"), require = 0)
    private void vhaccelerator$expireLastDamageSource(CallbackInfo callback) {
        // The getter nulls a source older than 40 game ticks.
        ((LivingEntity) (Object) this).getLastDamageSource();
    }
}
