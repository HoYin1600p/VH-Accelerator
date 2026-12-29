package dev.hoyin1600p.vhaccelerator.client.model;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.KeyValueCondition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * Per-{@code Selector} identity-keyed cache backing {@code SelectorPredicateCacheMixin}.
 *
 * <p>Uses a single-slot {@link Entry} fast path for the common case where a
 * selector is evaluated against a single {@link StateDefinition}, promoting to a
 * pre-populated {@link ConcurrentHashMap} only when a second distinct definition
 * is stored. Only leaf conditions ({@link Condition#TRUE},
 * {@link Condition#FALSE}, and exact {@link KeyValueCondition}) are eligible so
 * mutable composite condition collections cannot be stale-cached.
 */
public final class SelectorPredicateCache {
    public static final Object UNCACHEABLE = new Object();

    private static volatile boolean launchEnabled;
    private static volatile boolean launchCaptured;
    private static volatile Boolean enabledOverrideForTest;

    private SelectorPredicateCache() {
    }

    public record Entry(
            StateDefinition<Block, BlockState> definition,
            Predicate<BlockState> predicate
    ) {
        public Entry {
            Objects.requireNonNull(definition, "definition");
            Objects.requireNonNull(predicate, "predicate");
        }
    }

    public record StoreResult(Object cache, Predicate<BlockState> winner) {
    }

    /*
     * Promoted maps use strong IdentityKey references and strongly retain every
     * encountered StateDefinition and compiled Predicate for the owning
     * selector's lifetime (no eviction or weak keys).
     */
    private static final class IdentityKey {
        final StateDefinition<Block, BlockState> definition;

        IdentityKey(StateDefinition<Block, BlockState> definition) {
            this.definition = definition;
        }

        @Override
        public boolean equals(Object other) {
            return this == other
                    || (other instanceof IdentityKey key && this.definition == key.definition);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(definition);
        }
    }

    /** Captures the launch setting once; subsequent calls are ignored. */
    public static synchronized void captureLaunchSetting(boolean enabled) {
        if (launchCaptured) {
            return;
        }
        launchEnabled = enabled;
        launchCaptured = true;
    }

    static void setEnabledForTest(@Nullable Boolean override) {
        enabledOverrideForTest = override;
    }

    static synchronized void resetLaunchForTest() {
        launchEnabled = false;
        launchCaptured = false;
        enabledOverrideForTest = null;
    }

    public static boolean enabled() {
        Boolean override = enabledOverrideForTest;
        if (override != null) {
            return override;
        }
        return launchEnabled && !VHAcceleratorConfig.compareModeEnabled();
    }

    public static boolean isCacheableCondition(@Nullable Condition condition) {
        return condition == Condition.TRUE
                || condition == Condition.FALSE
                || (condition != null && condition.getClass() == KeyValueCondition.class);
    }

    @Nullable
    @SuppressWarnings("unchecked")
    public static Predicate<BlockState> lookup(
            @Nullable Object cache,
            @Nullable StateDefinition<Block, BlockState> definition
    ) {
        if (cache == null || cache == UNCACHEABLE || definition == null) {
            return null;
        }
        if (cache instanceof Entry entry) {
            return entry.definition() == definition ? entry.predicate() : null;
        }
        if (cache instanceof ConcurrentHashMap<?, ?> map) {
            return (Predicate<BlockState>) map.get(new IdentityKey(definition));
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static StoreResult store(
            @Nullable Object currentCache,
            @Nullable StateDefinition<Block, BlockState> definition,
            @Nullable Predicate<BlockState> predicate
    ) {
        if (currentCache == UNCACHEABLE || definition == null || predicate == null) {
            return new StoreResult(currentCache, predicate);
        }
        if (currentCache == null) {
            return new StoreResult(new Entry(definition, predicate), predicate);
        }
        if (currentCache instanceof Entry entry) {
            if (entry.definition() == definition) {
                return new StoreResult(entry, entry.predicate());
            }
            ConcurrentHashMap<IdentityKey, Predicate<BlockState>> map = new ConcurrentHashMap<>(4);
            map.put(new IdentityKey(entry.definition()), entry.predicate());
            IdentityKey newKey = new IdentityKey(definition);
            map.put(newKey, predicate);
            return new StoreResult(map, predicate);
        }
        if (currentCache instanceof ConcurrentHashMap<?, ?> existing) {
            ConcurrentHashMap<IdentityKey, Predicate<BlockState>> map =
                    (ConcurrentHashMap<IdentityKey, Predicate<BlockState>>) existing;
            IdentityKey key = new IdentityKey(definition);
            Predicate<BlockState> prior = map.putIfAbsent(key, predicate);
            return new StoreResult(map, prior != null ? prior : predicate);
        }
        return new StoreResult(new Entry(definition, predicate), predicate);
    }
}
