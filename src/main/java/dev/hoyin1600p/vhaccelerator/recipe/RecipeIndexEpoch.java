package dev.hoyin1600p.vhaccelerator.recipe;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Global epoch bumped whenever recipe maps or ingredient tags are invalidated
 * ({@code Ingredient.invalidateAll()}, {@code TagsUpdatedEvent},
 * {@code RecipesUpdatedEvent}, or {@code RecipeManager.apply}/{@code replaceRecipes}).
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
