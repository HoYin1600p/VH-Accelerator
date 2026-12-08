package dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsLoadTrackedNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Tracks per-node previous-tick chunk loaded state directly on RS NetworkNode instances and
 * exposes direct non-reflective access to {@code getLevel}, {@code getPos}, and {@code update}.
 */
@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.network.node.NetworkNode", remap = false)
public abstract class RsNetworkNodeLoadTrackMixin implements RsLoadTrackedNode {
    @Unique
    private boolean vhaccelerator$loadedLastTick;

    @Shadow(remap = false)
    public abstract Level getLevel();

    @Shadow(remap = false)
    public abstract BlockPos getPos();

    @Shadow(remap = false)
    public abstract void update();

    @Override
    public boolean vhaccelerator$wasLoadedLastTick() {
        return this.vhaccelerator$loadedLastTick;
    }

    @Override
    public void vhaccelerator$setLoadedLastTick(boolean loaded) {
        this.vhaccelerator$loadedLastTick = loaded;
    }

    @Override
    public Level vhaccelerator$getNodeLevel() {
        return this.getLevel();
    }

    @Override
    public BlockPos vhaccelerator$getNodePos() {
        return this.getPos();
    }

    @Override
    public void vhaccelerator$updateNode() {
        this.update();
    }
}
