package dev.hoyin1600p.vhaccelerator.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Bridge interface implemented by {@code DensityHolderHolderMemoMixin} so
 * {@link HeightInvariance} can unwrap package/protected {@code HolderHolder}
 * nodes without reflection or access transformers.
 */
public interface HolderHolderView {
    Holder<DensityFunction> vha$function();
}
