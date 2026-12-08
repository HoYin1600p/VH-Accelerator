package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Duck interface mixed onto Refined Storage's {@code NetworkNode} to track per-tick chunk loaded
 * state and expose direct non-reflective {@code getLevel}/{@code getPos}/{@code update} access.
 */
public interface RsLoadTrackedNode {
    boolean vhaccelerator$wasLoadedLastTick();

    void vhaccelerator$setLoadedLastTick(boolean loaded);

    Level vhaccelerator$getNodeLevel();

    BlockPos vhaccelerator$getNodePos();

    void vhaccelerator$updateNode();
}
