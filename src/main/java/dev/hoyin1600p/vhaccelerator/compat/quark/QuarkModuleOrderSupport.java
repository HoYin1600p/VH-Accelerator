package dev.hoyin1600p.vhaccelerator.compat.quark;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

/**
 * Stabilizes Quark's module discovery map order so modules construct and register
 * Forge entries ({@code block_entity_type}, {@code menu}, {@code recipe_serializer}, etc.)
 * in deterministic {@link Class#getName()} order across every JVM launch.
 *
 * <p>Quark 3.2 stores discovered modules in a {@code HashMap<Class<? extends QuarkModule>, QuarkModule>},
 * whose iteration order depends on per-JVM identity hash codes of {@link Class} instances.
 * Returning a mutable {@link LinkedHashMap} sorted by class name preserves 100% map
 * compatibility with {@code ModuleLoader} while eliminating startup registration drift.
 */
public final class QuarkModuleOrderSupport {
    private static final LongAdder SORTED_INVOCATIONS = new LongAdder();
    private static volatile int lastModuleCount;

    private static final Comparator<Map.Entry<?, ?>> ENTRY_COMPARATOR =
            (left, right) -> compareKeys(left.getKey(), right.getKey());

    private QuarkModuleOrderSupport() {
    }

    /**
     * Returns a mutable {@link LinkedHashMap} containing all entries of {@code foundModules}
     * ordered deterministically by {@link Class#getName()} for {@link Class} keys.
     *
     * <p>Returns {@code null} if {@code foundModules} is {@code null}.
     */
    public static <K, V> Map<K, V> sortByClassName(Map<K, V> foundModules) {
        if (foundModules == null) {
            return null;
        }
        if (foundModules.isEmpty()) {
            SORTED_INVOCATIONS.increment();
            lastModuleCount = 0;
            return new LinkedHashMap<>();
        }

        List<Map.Entry<K, V>> entries = new ArrayList<>(foundModules.entrySet());
        entries.sort(ENTRY_COMPARATOR);

        int capacity = Math.max(16, (int) (entries.size() / 0.75F) + 1);
        LinkedHashMap<K, V> sorted = new LinkedHashMap<>(capacity);
        for (Map.Entry<K, V> entry : entries) {
            sorted.put(entry.getKey(), entry.getValue());
        }

        SORTED_INVOCATIONS.increment();
        lastModuleCount = sorted.size();
        VHAccelerator.LOGGER.info(
                "[VHA][QuarkCompat] Stabilized Quark module registration order ({} modules)",
                sorted.size()
        );
        return sorted;
    }

    private static int compareKeys(Object left, Object right) {
        if (left == right) {
            return 0;
        }
        if (left == null) {
            return 1;
        }
        if (right == null) {
            return -1;
        }
        boolean leftIsClass = left instanceof Class<?>;
        boolean rightIsClass = right instanceof Class<?>;
        if (leftIsClass && rightIsClass) {
            return ((Class<?>) left).getName().compareTo(((Class<?>) right).getName());
        }
        if (leftIsClass) {
            return -1;
        }
        if (rightIsClass) {
            return 1;
        }
        int typeCmp = left.getClass().getName().compareTo(right.getClass().getName());
        if (typeCmp != 0) {
            return typeCmp;
        }
        return String.valueOf(left).compareTo(String.valueOf(right));
    }

    public static long sortedInvocations() {
        return SORTED_INVOCATIONS.sum();
    }

    public static int lastModuleCount() {
        return lastModuleCount;
    }

    public static void resetForTest() {
        SORTED_INVOCATIONS.reset();
        lastModuleCount = 0;
    }
}
