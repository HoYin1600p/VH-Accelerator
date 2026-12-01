package dev.hoyin1600p.vhaccelerator.mixin.structgen;

import dev.hoyin1600p.vhaccelerator.worldgen.UncheckedSectionWriter;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes {@link PalettedContainer}'s unlocked, no-read {@code set(int, T)} path for
 * worldgen chunk filling where the section lock is already held by {@code fillFromNoise}.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerUncheckedSetMixin<T> implements UncheckedSectionWriter<T> {
    @Shadow
    @Final
    private PalettedContainer.Strategy strategy;

    @Shadow
    private void set(int index, T value) {
        throw new AssertionError();
    }

    @Override
    public void vha$setUnchecked(int x, int y, int z, T value) {
        this.set(this.strategy.getIndex(x, y, z), value);
    }
}
