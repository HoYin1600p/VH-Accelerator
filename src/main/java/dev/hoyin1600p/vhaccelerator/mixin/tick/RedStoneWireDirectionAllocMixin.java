package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickSupport;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RedStoneWireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates {@code Direction.values()} array clones on hot redstone wire updates
 * (Lithium {@code alloc/enum_values}).
 */
@Mixin(RedStoneWireBlock.class)
public abstract class RedStoneWireDirectionAllocMixin {
    @Redirect(
            method = {"updatePowerStrength", "checkCornerChangeAt", "onRemove"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/Direction;values()[Lnet/minecraft/core/Direction;"
            )
    )
    private Direction[] vha$cachedDirections() {
        ServerTickMetrics.recordDirectionEnumCloneElided();
        return ServerTickSupport.DIRECTIONS;
    }
}
