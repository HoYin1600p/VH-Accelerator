package dev.hoyin1600p.vhaccelerator.worldgen;

import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Reusable single-threaded {@link DensityFunction.FunctionContext} used by the
 * chunk-local {@code Climate.Sampler} column cache to avoid allocating a
 * {@code SinglePointContext} per quart-Y sample.
 */
public final class MutableFunctionContext implements DensityFunction.FunctionContext {
    private int blockX;
    private int blockY;
    private int blockZ;

    public void set(int blockX, int blockY, int blockZ) {
        this.blockX = blockX;
        this.blockY = blockY;
        this.blockZ = blockZ;
    }

    @Override
    public int blockX() {
        return blockX;
    }

    @Override
    public int blockY() {
        return blockY;
    }

    @Override
    public int blockZ() {
        return blockZ;
    }
}
