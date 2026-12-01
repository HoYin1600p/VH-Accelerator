package dev.hoyin1600p.vhaccelerator.worldgen;

import net.minecraft.world.level.block.state.BlockState;

/** Bridge on {@code LevelChunkSection} for Noisium-style direct noise-fill writes. */
public interface DirectWriteSection {
    void vha$directSetBlockState(int x, int y, int z, BlockState state);

    long vha$consumeDirectWriteCount();
}
