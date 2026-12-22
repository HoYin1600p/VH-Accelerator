/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: src/main/java/org/embeddedt/modernfix/common/mixin/perf/skip_enclosed_water_ticks/LevelChunkMixin.java
 * Upstream commit: c2a9f1764f25f463a2c9df9cf62bc7f2fc07fbcc
 * Original copyright: Copyright (c) 2026 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; written for 1.18.2 from a description of the upstream change, not compared with its text.
 */
package dev.hoyin1600p.vhaccelerator.mixin.backport.modernfix.worldgen;

import dev.hoyin1600p.vhaccelerator.alloc.CachedEnumValues;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Skips the post-generation tick of still water that has nowhere to flow. */
@Mixin(LevelChunk.class)
public abstract class SkipEnclosedWaterTicksMixin {
    @Redirect(
            method = "postProcessGeneration()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/material/FluidState;"
                            + "tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"
            ),
            require = 0
    )
    private void vha$tickUnlessEnclosed(FluidState fluid, Level level, BlockPos position) {
        if (!VHAcceleratorConfig.commonOptimizationsEnabled()
                || !vha$isEnclosedStillWater(fluid, level, position)) {
            fluid.tick(level, position);
        }
    }

    /** Vanilla water only; every neighbour must be still water or a dry, full, unfillable block. */
    @Unique
    private static boolean vha$isEnclosedStillWater(FluidState fluid, Level level, BlockPos position) {
        if (fluid.getType() != Fluids.WATER || !fluid.isSource()) {
            return false;
        }
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        for (Direction direction : CachedEnumValues.directions()) {
            neighbour.setWithOffset(position, direction);
            BlockState state = level.getBlockState(neighbour);
            FluidState other = state.getFluidState();
            if (other.getType() == Fluids.WATER && other.isSource()) {
                continue;
            }
            if (!other.isEmpty()
                    || state.getBlock() instanceof LiquidBlockContainer
                    || !state.isCollisionShapeFullBlock(level, neighbour)) {
                return false;
            }
        }
        return true;
    }
}
