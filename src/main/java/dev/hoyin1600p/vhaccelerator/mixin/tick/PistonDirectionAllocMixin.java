package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickSupport;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates {@code Direction.values()} array clones in {@link PistonBaseBlock#getNeighborSignal}
 * (Lithium {@code alloc/enum_values}).
 */
@Mixin(PistonBaseBlock.class)
public abstract class PistonDirectionAllocMixin {
    @Redirect(
            method = "getNeighborSignal",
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
