package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

/**
 * Duck interface exposed on {@link net.minecraft.world.level.chunk.LevelChunkSection}
 * to set exact block/fluid counts directly after an O(1) uniform fill without scanning
 * all 4,096 positions in {@code recalcBlockCounts()}.
 */
public interface UniformSectionCounts {
    void vha$setUniformCounts(short nonEmptyBlockCount, short tickingBlockCount, short tickingFluidCount);
}
