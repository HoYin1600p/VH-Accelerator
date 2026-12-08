package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.core.world.data.entity.PartialEntity;
import iskallia.vault.core.world.data.tile.PartialTile;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/**
 * Allocation-lean parallel {@link Collector} replacement for
 * {@code SectionedTemplate.createParallelTileCollector()}.
 *
 * <p>Avoids per-tile {@link SectionPos} boxing, per-section synchronized {@code ConcurrentHashMap}
 * contention, and 4,096-slot {@link ArrayList} pre-allocations per ForkJoin worker thread by
 * accumulating into thread-private {@link Long2ObjectOpenHashMap} buckets keyed by packed
 * {@code SectionPos.asLong(x >> 4, y >> 4, z >> 4)}, merging smaller maps into larger maps while
 * preserving stream encounter order, and materializing {@link SectionPos} keys once per section in
 * the finisher.</p>
 */
public final class SectionedTemplateFastCollector {
    private static final int INITIAL_SECTION_BUCKETS = 32;
    private static final int INITIAL_TILE_LIST_CAPACITY = 128;

    private SectionedTemplateFastCollector() {
    }

    public static <T> Collector<T, ?, Map<SectionPos, List<T>>> create() {
        return create(VaultPositionExtractor::extract);
    }

    public static <T> Collector<T, Long2ObjectOpenHashMap<ArrayList<T>>, Map<SectionPos, List<T>>> create(
            Function<? super T, BlockPos> positionExtractor) {
        return Collector.of(
                () -> new Long2ObjectOpenHashMap<>(INITIAL_SECTION_BUCKETS),
                (map, tileElement) -> {
                    BlockPos pos = positionExtractor.apply(tileElement);
                    if (pos != null) {
                        long key = SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
                        ArrayList<T> list = map.get(key);
                        if (list == null) {
                            list = new ArrayList<>(INITIAL_TILE_LIST_CAPACITY);
                            map.put(key, list);
                        }
                        list.add(tileElement);
                    }
                },
                SectionedTemplateFastCollector::combinePreservingOrder,
                SectionedTemplateFastCollector::finish);
    }

    private static <T> Long2ObjectOpenHashMap<ArrayList<T>> combinePreservingOrder(
            Long2ObjectOpenHashMap<ArrayList<T>> first,
            Long2ObjectOpenHashMap<ArrayList<T>> second) {
        if (first.isEmpty()) {
            return second;
        }
        if (second.isEmpty()) {
            return first;
        }
        if (first.size() >= second.size()) {
            for (Long2ObjectMap.Entry<ArrayList<T>> entry : Long2ObjectMaps.fastIterable(second)) {
                long key = entry.getLongKey();
                ArrayList<T> right = entry.getValue();
                ArrayList<T> left = first.get(key);
                if (left != null) {
                    left.addAll(right);
                } else {
                    first.put(key, right);
                }
            }
            return first;
        }
        for (Long2ObjectMap.Entry<ArrayList<T>> entry : Long2ObjectMaps.fastIterable(first)) {
            long key = entry.getLongKey();
            ArrayList<T> left = entry.getValue();
            ArrayList<T> right = second.get(key);
            if (right != null) {
                left.addAll(right);
            }
            second.put(key, left);
        }
        return second;
    }

    private static <T> Map<SectionPos, List<T>> finish(Long2ObjectOpenHashMap<ArrayList<T>> map) {
        long startNanos = VaultGenDiagnostics.isEnabled() ? System.nanoTime() : 0L;
        int capacity = Math.max(16, (int) (map.size() / 0.75f) + 1);
        HashMap<SectionPos, List<T>> result = new HashMap<>(capacity);
        int totalTiles = 0;
        for (Long2ObjectMap.Entry<ArrayList<T>> entry : Long2ObjectMaps.fastIterable(map)) {
            ArrayList<T> list = entry.getValue();
            if (startNanos != 0L) {
                totalTiles += list.size();
            }
            result.put(SectionPos.of(entry.getLongKey()), list);
        }
        if (startNanos != 0L) {
            VaultGenDiagnostics.recordTileCollect(result.size(), totalTiles, System.nanoTime() - startNanos);
        }
        return result;
    }

    /**
     * Kept in a separate nested class so unit tests calling {@link #create(Function)} do not load
     * Vault Hunters classes when {@code the_vault} is only on the compile classpath.
     */
    private static final class VaultPositionExtractor {
        private VaultPositionExtractor() {
        }

        static BlockPos extract(Object tileElement) {
            if (tileElement instanceof PartialTile tile) {
                return Objects.requireNonNull(tile.getPos(), "PartialTile position");
            }
            if (tileElement instanceof PartialEntity entity) {
                return Objects.requireNonNull(entity.getBlockPos(), "PartialEntity blockPos");
            }
            return null;
        }
    }
}
