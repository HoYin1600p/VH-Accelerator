package dev.hoyin1600p.vhaccelerator.mixin.structgen;

import dev.hoyin1600p.vhaccelerator.worldgen.DirectWriteSection;
import dev.hoyin1600p.vhaccelerator.worldgen.UncheckedSectionWriter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Supports Noisium-style direct {@link PalettedContainer} writes during chunk noise fill,
 * deferring block/fluid count updates to a single palette-level {@code recalcBlockCounts()}
 * call per modified section.
 */
@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionDirectWriteMixin implements DirectWriteSection {
    @Shadow
    @Final
    private PalettedContainer<BlockState> states;

    @Unique
    private long vha$directWriteCount;

    @SuppressWarnings("unchecked")
    @Override
    public void vha$directSetBlockState(int x, int y, int z, BlockState state) {
        ((UncheckedSectionWriter<BlockState>) this.states).vha$setUnchecked(x, y, z, state);
        this.vha$directWriteCount++;
    }

    @Override
    public long vha$consumeDirectWriteCount() {
        long count = this.vha$directWriteCount;
        this.vha$directWriteCount = 0L;
        return count;
    }
}
