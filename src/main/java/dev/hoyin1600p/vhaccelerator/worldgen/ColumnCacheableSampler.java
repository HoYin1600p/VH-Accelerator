package dev.hoyin1600p.vhaccelerator.worldgen;

/**
 * Bridge interface implemented by {@code ClimateSamplerColumnCacheMixin} so
 * {@code NoiseChunk.cachedClimateSampler} can activate per-column caching only
 * on chunk-local single-threaded samplers.
 */
public interface ColumnCacheableSampler {
    void vha$enableColumnCache();
}
