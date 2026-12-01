package dev.hoyin1600p.vhaccelerator.mixin.bugfix;

import dev.hoyin1600p.vhaccelerator.bugfix.VanillaBugFixMetrics;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes MC-183990: clears dead {@code Mob.target} references during {@code Mob.baseTick}
 * on the server so group-attacking and custom-AI mobs do not keep targeting or pinning
 * dead {@link LivingEntity} instances.
 */
@Mixin(Mob.class)
public abstract class MobDeadTargetCleanupMixin {
    @Shadow
    @Nullable
    private LivingEntity target;

    @Shadow
    public abstract void setTarget(@Nullable LivingEntity target);

    @Inject(method = "baseTick", at = @At("TAIL"))
    private void vha$clearDeadTarget(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (!self.level.isClientSide && this.target != null && !this.target.isAlive()) {
            this.setTarget(null);
            VanillaBugFixMetrics.recordDeadMobTargetCleared();
        }
    }
}
