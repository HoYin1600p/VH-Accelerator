package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.Drowned;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes both {@link Drowned} navigation instances for unload cleanup (MC-202246). */
@Mixin(Drowned.class)
public interface DrownedNavigationAccessor {
    @Accessor("waterNavigation")
    WaterBoundPathNavigation vhaccelerator$getWaterNavigation();

    @Accessor("groundNavigation")
    GroundPathNavigation vhaccelerator$getGroundNavigation();
}
