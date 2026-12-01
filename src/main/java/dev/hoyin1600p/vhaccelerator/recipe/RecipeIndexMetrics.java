package dev.hoyin1600p.vhaccelerator.recipe;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lightweight activation and candidate-reduction counters for Piece 7
 * (Indexed Crafting, Smelting &amp; Stonecutting Recipe Lookup).
 */
public final class RecipeIndexMetrics {
    private static final LongAdder TABLES_BUILT = new LongAdder();
    private static final LongAdder SINGLE_LOOKUPS = new LongAdder();
    private static final LongAdder MULTI_LOOKUPS = new LongAdder();
    private static final LongAdder CANDIDATES_TESTED = new LongAdder();
    private static final LongAdder VANILLA_SCAN_TOTAL = new LongAdder();
    private static final LongAdder INVALIDATIONS = new LongAdder();
    private static final Set<String> LOGGED_TYPES = ConcurrentHashMap.newKeySet();

    private RecipeIndexMetrics() {
    }

    public static void recordTableBuilt(
            String typeName,
            int indexedRecipes,
            int itemKeys,
            int alwaysCheckRecipes,
            int totalBucketEntries
    ) {
        TABLES_BUILT.increment();
        if (LOGGED_TYPES.add(typeName)) {
            double avgBucket = itemKeys > 0 ? (double) totalBucketEntries / itemKeys : 0.0;
            VHAccelerator.LOGGER.info(
                    "[VHA][RecipeIndex] Indexed {}: {} indexed ({} item keys, avg bucket={}), {} always-check",
                    typeName,
                    indexedRecipes,
                    itemKeys,
                    String.format(java.util.Locale.ROOT, "%.1f", avgBucket),
                    alwaysCheckRecipes
            );
        }
    }

    public static void recordLookup(boolean multi, int candidatesTested, int totalRecipes) {
        if (multi) {
            MULTI_LOOKUPS.increment();
        } else {
            SINGLE_LOOKUPS.increment();
        }
        CANDIDATES_TESTED.add(candidatesTested);
        VANILLA_SCAN_TOTAL.add(totalRecipes);
    }

    public static void recordInvalidation() {
        INVALIDATIONS.increment();
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                TABLES_BUILT.sum(),
                SINGLE_LOOKUPS.sum(),
                MULTI_LOOKUPS.sum(),
                CANDIDATES_TESTED.sum(),
                VANILLA_SCAN_TOTAL.sum(),
                INVALIDATIONS.sum()
        );
    }

    public static void resetForTests() {
        TABLES_BUILT.reset();
        SINGLE_LOOKUPS.reset();
        MULTI_LOOKUPS.reset();
        CANDIDATES_TESTED.reset();
        VANILLA_SCAN_TOTAL.reset();
        INVALIDATIONS.reset();
        LOGGED_TYPES.clear();
    }

    public static void logSummary(String phase) {
        Snapshot s = snapshot();
        if (s.tablesBuilt() == 0 && s.singleLookups() == 0 && s.multiLookups() == 0) {
            return;
        }
        double skippedPct = s.vanillaScanTotal() > 0
                ? 100.0 * (1.0 - ((double) s.candidatesTested() / s.vanillaScanTotal()))
                : 0.0;
        VHAccelerator.LOGGER.info(
                "[VHA][RecipeIndex] summary ({}): tablesBuilt={}, singleLookups={}, multiLookups={}, "
                        + "candidatesTested={}/{} ({}% skipped), invalidations={}",
                phase,
                s.tablesBuilt(),
                s.singleLookups(),
                s.multiLookups(),
                s.candidatesTested(),
                s.vanillaScanTotal(),
                String.format(java.util.Locale.ROOT, "%.1f", skippedPct),
                s.invalidations()
        );
    }

    public record Snapshot(
            long tablesBuilt,
            long singleLookups,
            long multiLookups,
            long candidatesTested,
            long vanillaScanTotal,
            long invalidations
    ) {
    }
}
