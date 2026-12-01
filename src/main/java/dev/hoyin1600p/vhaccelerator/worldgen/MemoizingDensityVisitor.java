package dev.hoyin1600p.vhaccelerator.worldgen;

import java.util.IdentityHashMap;
import java.util.function.Function;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Chunk-local memoizing {@link DensityFunction.Visitor} that caches mapped
 * {@code HolderHolder} and {@code Marker} subtrees by identity across all
 * {@code mapAll(this::wrap)} calls performed by a {@code NoiseChunk}.
 */
public final class MemoizingDensityVisitor implements DensityFunction.Visitor {
    private final Function<DensityFunction, DensityFunction> delegate;
    private final IdentityHashMap<DensityFunction, DensityFunction> mappedByNode =
            new IdentityHashMap<>(64);
    private int memoHits;

    public MemoizingDensityVisitor(Function<DensityFunction, DensityFunction> delegate) {
        this.delegate = delegate;
    }

    @Override
    public DensityFunction apply(DensityFunction function) {
        return delegate.apply(function);
    }

    public DensityFunction getMapped(DensityFunction key) {
        DensityFunction cached = mappedByNode.get(key);
        if (cached != null) {
            memoHits++;
        }
        return cached;
    }

    public void putMapped(DensityFunction key, DensityFunction value) {
        if (value != null) {
            mappedByNode.put(key, value);
        }
    }

    public int drainHits() {
        int hits = memoHits;
        memoHits = 0;
        return hits;
    }
}
