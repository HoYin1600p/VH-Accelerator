package dev.hoyin1600p.vhaccelerator.mixin.structgen;

import dev.hoyin1600p.vhaccelerator.worldgen.DirectWriteSection;
import dev.hoyin1600p.vhaccelerator.worldgen.StructureAndChunkGenMetrics;
import net.minecraft.world.level.StructureFeatureManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces per-block {@code LevelChunkSection.setBlockState} (old-state read + fluid/air/
 * ticking counter updates) inside {@link NoiseBasedChunkGenerator#doFill} with direct
 * unlocked {@code PalettedContainer} writes followed by one {@code recalcBlockCounts()}
 * per modified section (Noisium optimization).
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseChunkFillDirectWriteMixin {
    @Redirect(
            method = "doFill",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"
            )
    )
    private BlockState vha$directWriteBlockState(
            LevelChunkSection section,
            int x,
            int y,
            int z,
            BlockState state,
            boolean useLocks
    ) {
        if (!useLocks && section instanceof DirectWriteSection direct) {
            direct.vha$directSetBlockState(x, y, z, state);
            return state;
        }
        return section.setBlockState(x, y, z, state, useLocks);
    }

    @Inject(method = "doFill", at = @At("RETURN"))
    private void vha$recalcModifiedSectionCounts(
            Blender blender,
            StructureFeatureManager structureManager,
            ChunkAccess chunk,
            int minCellY,
            int cellCountY,
            CallbackInfoReturnable<ChunkAccess> cir
    ) {
        int sectionsRecalced = 0;
        long totalWrites = 0L;
        for (LevelChunkSection section : chunk.getSections()) {
            if (section instanceof DirectWriteSection direct) {
                long writes = direct.vha$consumeDirectWriteCount();
                if (writes > 0L) {
                    section.recalcBlockCounts();
                    sectionsRecalced++;
                    totalWrites += writes;
                }
            }
        }
        if (sectionsRecalced > 0) {
            StructureAndChunkGenMetrics.recordDirectChunkFill(sectionsRecalced, totalWrites);
        }
    }
}
