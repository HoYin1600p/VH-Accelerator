package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickSupport;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates the {@code Direction.values()} array clone in
 * {@link Level#updateNeighbourForOutputSignal} (Lithium {@code alloc/enum_values}).
 */
@Mixin(Level.class)
public abstract class LevelDirectionAllocMixin {
    @Redirect(
            method = "updateNeighbourForOutputSignal",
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
