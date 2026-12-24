package dev.hoyin1600p.vhaccelerator.recipe;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Global epoch bumped whenever shared static ingredient tags are invalidated
 * ({@code Ingredient.invalidateAll()} or {@code TagsUpdatedEvent} with
 * {@code shouldUpdateStaticData()}). Per-manager reloads ({@code apply} /
 * {@code replaceRecipes}) bump {@link IndexedRecipeTable#invalidateManager(Object)}
 * so a client packet never invalidates an integrated server's tables.
 */
public final class RecipeIndexEpoch {
    private static final AtomicLong EPOCH = new AtomicLong(1L);

    private RecipeIndexEpoch() {
    }

    public static long current() {
        return EPOCH.get();
    }

    public static void invalidate() {
        EPOCH.incrementAndGet();
        RecipeIndexMetrics.recordInvalidation();
    }
}
