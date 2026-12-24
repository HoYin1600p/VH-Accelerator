package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Drowned;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MC-202246: a Drowned swaps between two navigations, so stop both when it leaves the world and
 * neither keeps a path or stays reported as active.
 */
@Mixin(Entity.class)
public abstract class DrownedNavigationLeakMixin {
    @Inject(method = "onRemovedFromWorld", at = @At("TAIL"), require = 0, remap = false)
    private void vhaccelerator$stopDrownedNavigations(CallbackInfo callback) {
        if ((Object) this instanceof Drowned drowned) {
            DrownedNavigationAccessor accessor = (DrownedNavigationAccessor) drowned;
            var waterNav = accessor.vhaccelerator$getWaterNavigation();
            if (waterNav != null) {
                waterNav.stop();
            }
            var groundNav = accessor.vhaccelerator$getGroundNavigation();
            if (groundNav != null) {
                groundNav.stop();
            }
        }
    }
}
