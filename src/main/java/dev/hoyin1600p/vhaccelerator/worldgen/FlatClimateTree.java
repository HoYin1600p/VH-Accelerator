package dev.hoyin1600p.vhaccelerator.worldgen;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.biome.Climate;

/**
 * Cache-friendly flat primitive-array representation of vanilla
 * {@link Climate.RTree}. Flattens the exact same node hierarchy and child order
 * produced by {@code Climate.RTree.create(...)} into contiguous {@code long[]}
 * bounds (14 longs per node) and {@code int[]} child ranges, and maintains a
 * per-thread last-leaf index so tie-breaking is bit-for-bit identical to
 * vanilla's {@code ThreadLocal<Leaf>} search.
 */
public final class FlatClimateTree<T> {
    private static final int DIMENSIONS = 7;
    private static final int STRIDE = DIMENSIONS * 2;
    private static final String STANDARD_METRIC_PREFIX =
            "net.minecraft.world.level.biome.Climate$ParameterList$$Lambda";
    private static final Object UNKNOWN_NODE = new Object();

    private static volatile Class<?> standardMetricClass;
    private static volatile Field rootField;
    private static volatile Field nodeSpaceField;
    private static volatile Field subTreeChildrenField;
    private static volatile Field leafValueField;

    private final long[] bounds;
    private final int[] childStart;
    private final int[] childEnd;
    private final Object[] leafValues;
    private final ThreadLocal<int[]> lastLeafNode = ThreadLocal.withInitial(() -> new int[] {-1});

    FlatClimateTree(long[] bounds, int[] childStart, int[] childEnd, Object[] leafValues) {
        this.bounds = bounds;
        this.childStart = childStart;
        this.childEnd = childEnd;
        this.leafValues = leafValues;
    }

    /**
     * Recognizes the sole {@code Climate.RTree.Node::distance} lambda generated
     * by {@code Climate.ParameterList.findValueIndex(TargetPoint)} via a cached
     * class-pointer equality check (1 cycle on the hot path). Custom
     * {@code DistanceMetric} callers return {@code false} and fall back to vanilla.
     */
    public static boolean isStandardDistanceMetric(Object metric) {
        if (metric == null) {
            return false;
        }
        Class<?> cls = metric.getClass();
        Class<?> cached = standardMetricClass;
        if (cls == cached) {
            return true;
        }
        if (cached == null && cls.getName().startsWith(STANDARD_METRIC_PREFIX)) {
            standardMetricClass = cls;
            return true;
        }
        return false;
    }

    /**
     * Flattens an existing vanilla {@link Climate.RTree} into a contiguous
     * primitive-array layout preserving exact node hierarchy and child order.
     */
    public static <T> FlatClimateTree<T> fromTree(Climate.RTree<T> tree) {
        if (tree == null) {
            return null;
        }
        Object rootNode = readField(tree, resolveRootField());
        return fromRoot(rootNode);
    }

    /**
     * Flattens an existing vanilla {@code Climate.RTree} root node into a
     * contiguous array layout preserving exact child order.
     */
    public static <T> FlatClimateTree<T> fromRoot(Object rootNode) {
        if (rootNode == null) {
            return null;
        }
        int totalNodes = countNodes(rootNode);
        if (totalNodes <= 0) {
            return null;
        }
        long[] bounds = new long[totalNodes * STRIDE];
        int[] childStart = new int[totalNodes];
        int[] childEnd = new int[totalNodes];
        List<Object> leaves = new ArrayList<>();

        // BFS/level-order layout keeps siblings strictly contiguous in bounds[].
        Object[] queue = new Object[totalNodes];
        queue[0] = rootNode;
        int allocated = 1;
        for (int idx = 0; idx < totalNodes; idx++) {
            Object node = queue[idx];
            Climate.Parameter[] space = extractParameterSpace(node);
            if (space == null || space.length != DIMENSIONS) {
                return null;
            }
            int base = idx * STRIDE;
            for (int d = 0; d < DIMENSIONS; d++) {
                Climate.Parameter param = space[d];
                bounds[base + (d << 1)] = param.min();
                bounds[base + (d << 1) + 1] = param.max();
            }
            Object[] children = extractChildren(node);
            if (children != null) {
                int start = allocated;
                for (Object child : children) {
                    queue[allocated++] = child;
                }
                childStart[idx] = start;
                childEnd[idx] = allocated;
            } else {
                Object leafVal = extractLeafValue(node);
                if (leafVal == UNKNOWN_NODE) {
                    return null;
                }
                childStart[idx] = -1;
                childEnd[idx] = leaves.size();
                leaves.add(leafVal);
            }
        }

        WorldgenOptMetrics.recordFlatTreeBuilt(totalNodes, leaves.size());
        return new FlatClimateTree<>(bounds, childStart, childEnd, leaves.toArray());
    }

    private static int countNodes(Object node) {
        Object[] children = extractChildren(node);
        if (children != null) {
            int count = 1;
            for (Object child : children) {
                int sub = countNodes(child);
                if (sub < 0) {
                    return -1;
                }
                count += sub;
            }
            return count;
        }
        return extractLeafValue(node) != UNKNOWN_NODE ? 1 : -1;
    }

    private static Climate.Parameter[] extractParameterSpace(Object node) {
        Field f = nodeSpaceField;
        if (f == null) {
            f = resolveField(node.getClass(), true, "f_186956_", "parameterSpace");
            nodeSpaceField = f;
        }
        Object raw = readField(node, f);
        return raw instanceof Climate.Parameter[] params ? params : null;
    }

    private static Object[] extractChildren(Object node) {
        if ("SubTree".equals(node.getClass().getSimpleName())) {
            Field f = subTreeChildrenField;
            if (f == null) {
                f = resolveField(node.getClass(), false, "f_186965_", "children");
                subTreeChildrenField = f;
            }
            Object raw = readField(node, f);
            return raw instanceof Object[] arr ? arr : null;
        }
        return null;
    }

    private static Object extractLeafValue(Object node) {
        if ("Leaf".equals(node.getClass().getSimpleName())) {
            Field f = leafValueField;
            if (f == null) {
                f = resolveField(node.getClass(), false, "f_186948_", "value");
                leafValueField = f;
            }
            return f != null ? readField(node, f) : UNKNOWN_NODE;
        }
        return UNKNOWN_NODE;
    }

    private static Field resolveRootField() {
        Field f = rootField;
        if (f == null) {
            f = resolveField(Climate.RTree.class, false, "f_186910_", "root");
            rootField = f;
        }
        return f;
    }

    private static Field resolveField(Class<?> type, boolean walkSuper, String srgName, String devName) {
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            for (String candidate : new String[] {srgName, devName}) {
                try {
                    Field f = cursor.getDeclaredField(candidate);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                }
            }
            if (!walkSuper) {
                break;
            }
            cursor = cursor.getSuperclass();
        }
        return null;
    }

    private static Object readField(Object instance, Field field) {
        if (field == null) {
            return null;
        }
        try {
            return field.get(instance);
        } catch (IllegalAccessException ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public T search(Climate.TargetPoint target) {
        return search(
                target.temperature(),
                target.humidity(),
                target.continentalness(),
                target.erosion(),
                target.depth(),
                target.weirdness()
        );
    }

    @SuppressWarnings("unchecked")
    public T search(long t, long h, long c, long e, long d, long w) {
        if (childStart[0] < 0) {
            return (T) leafValues[childEnd[0]];
        }
        int[] slot = lastLeafNode.get();
        int prevLeaf = slot[0];
        long bestDist = prevLeaf < 0
                ? Long.MAX_VALUE
                : distance(bounds, prevLeaf * STRIDE, t, h, c, e, d, w);
        int bestLeaf = searchSubTree(0, t, h, c, e, d, w, prevLeaf, bestDist);
        slot[0] = bestLeaf;
        return (T) leafValues[childEnd[bestLeaf]];
    }

    private int searchSubTree(
            int nodeIdx,
            long t,
            long h,
            long c,
            long e,
            long d,
            long w,
            int bestLeaf,
            long bestDist
    ) {
        long[] b = this.bounds;
        int[] starts = this.childStart;
        int[] ends = this.childEnd;
        int start = starts[nodeIdx];
        int end = ends[nodeIdx];
        for (int child = start; child < end; child++) {
            long childDist = distance(b, child * STRIDE, t, h, c, e, d, w);
            if (bestDist > childDist) {
                if (starts[child] < 0) {
                    bestDist = childDist;
                    bestLeaf = child;
                } else {
                    int candidate = searchSubTree(child, t, h, c, e, d, w, bestLeaf, bestDist);
                    if (candidate != bestLeaf) {
                        long candDist = distance(b, candidate * STRIDE, t, h, c, e, d, w);
                        if (bestDist > candDist) {
                            bestDist = candDist;
                            bestLeaf = candidate;
                        }
                    }
                }
            }
        }
        return bestLeaf;
    }

    private static long distance(
            long[] b,
            int off,
            long t,
            long h,
            long c,
            long e,
            long d,
            long w
    ) {
        long d0 = axisDist(b[off], b[off + 1], t);
        long d1 = axisDist(b[off + 2], b[off + 3], h);
        long d2 = axisDist(b[off + 4], b[off + 5], c);
        long d3 = axisDist(b[off + 6], b[off + 7], e);
        long d4 = axisDist(b[off + 8], b[off + 9], d);
        long d5 = axisDist(b[off + 10], b[off + 11], w);
        long d6 = axisDist(b[off + 12], b[off + 13], 0L);
        return d0 * d0 + d1 * d1 + d2 * d2 + d3 * d3 + d4 * d4 + d5 * d5 + d6 * d6;
    }

    private static long axisDist(long min, long max, long value) {
        long above = value - max;
        if (above > 0L) {
            return above;
        }
        long below = min - value;
        return below > 0L ? below : 0L;
    }

    public int nodeCount() {
        return childStart.length;
    }

    public int leafCount() {
        return leafValues.length;
    }
}
