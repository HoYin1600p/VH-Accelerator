package dev.hoyin1600p.vhaccelerator.mixin.bugfix;

import dev.hoyin1600p.vhaccelerator.bugfix.VanillaBugFixMetrics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes MC-100991: pulling a mob with a fishing rod attributes the owner as the attacker
 * ({@code setLastHurtByMob}) so pulling a mob off a ledge properly credits XP, loot, and
 * death messages.
 */
@Mixin(FishingHook.class)
public abstract class FishingHookPullAttributionMixin {
    @Inject(method = "pullEntity", at = @At("HEAD"))
    private void vha$attributeFishingPull(Entity entity, CallbackInfo ci) {
        FishingHook self = (FishingHook) (Object) this;
        if (!self.level.isClientSide
                && entity instanceof LivingEntity target
                && self.getOwner() instanceof LivingEntity owner
                && target != owner) {
            target.setLastHurtByMob(owner);
            VanillaBugFixMetrics.recordFishingPullAttribution();
        }
    }
}
