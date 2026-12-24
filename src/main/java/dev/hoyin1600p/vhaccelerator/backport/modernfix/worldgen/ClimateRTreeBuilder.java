/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: src/main/java/org/embeddedt/modernfix/world/gen/ClimateRTreeBuilder.java
 * Upstream commit: c3fa11c28623bd77d609e6dd84d36a9098d23818
 * Original copyright: Copyright (c) 2026 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; written for 1.18.2 from a description of the upstream change, not compared with its text.
 */
package dev.hoyin1600p.vhaccelerator.backport.modernfix.worldgen;

import com.mojang.datafixers.util.Pair;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.level.biome.Climate;

/**
 * Builds the same tree as {@code Climate.RTree.create}, with identical node and
 * child order, without allocating trial subtrees or recomputing sort keys.
 */
public final class ClimateRTreeBuilder {
    private static final int DIMENSIONS = 7;
    private static final int CHILDREN_PER_NODE = 10;

    private ClimateRTreeBuilder() {
    }

    public static <T> Climate.RTree<T> create(List<Pair<Climate.ParameterPoint, T>> values) {
        Access access = values.isEmpty() || !enabled() ? null : Access.INSTANCE;
        if (access != null) {
            try {
                return fastCreate(access, values);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                VHAccelerator.LOGGER.warn("Fast climate tree build failed; using vanilla", failure);
            }
        }
        return Climate.RTree.create(values);
    }

    private static boolean enabled() {
        try {
            return VHAcceleratorConfig.commonOptimizationsEnabled();
        } catch (RuntimeException configNotLoaded) {
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Climate.RTree<T> fastCreate(
            Access access,
            List<Pair<Climate.ParameterPoint, T>> values
    ) throws ReflectiveOperationException {
        Entry[] leaves = new Entry[values.size()];
        int index = 0;
        for (Pair<Climate.ParameterPoint, T> value : values) {
            leaves[index++] = access.entry(access.leaf.newInstance(value.getFirst(), value.getSecond()));
        }
        return (Climate.RTree<T>) access.tree.newInstance(build(access, leaves).node);
    }

    private static Entry build(Access access, Entry[] entries) throws ReflectiveOperationException {
        if (entries.length == 1) {
            return entries[0];
        }
        if (entries.length <= CHILDREN_PER_NODE) {
            Arrays.sort(entries, Comparator.comparingLong(Entry::distanceFromOrigin));
            return subTree(access, entries);
        }

        int bucketSize = (int) Math.pow(10.0D, Math.floor(Math.log(entries.length - 0.01D) / Math.log(10.0D)));
        long bestCost = Long.MAX_VALUE;
        int bestDimension = -1;
        Entry[] best = null;
        // Each sort starts from the previous dimension's order, which settles full ties as vanilla does.
        for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
            Arrays.sort(entries, order(dimension, false));
            Entry[] buckets = new Entry[(entries.length + bucketSize - 1) / bucketSize];
            long cost = 0L;
            for (int bucket = 0; bucket < buckets.length; bucket++) {
                int start = bucket * bucketSize;
                Entry[] members = Arrays.copyOfRange(entries, start, Math.min(start + bucketSize, entries.length));
                buckets[bucket] = Entry.bucket(members);
                cost += buckets[bucket].width();
            }
            if (bestCost > cost) {
                bestCost = cost;
                bestDimension = dimension;
                best = buckets;
            }
        }

        Arrays.sort(best, order(bestDimension, true));
        Entry[] children = new Entry[best.length];
        for (int child = 0; child < best.length; child++) {
            children[child] = build(access, best[child].members);
        }
        return subTree(access, children);
    }

    private static Entry subTree(Access access, Entry[] children) throws ReflectiveOperationException {
        List<Object> nodes = new ArrayList<>(children.length);
        for (Entry child : children) {
            nodes.add(child.node);
        }
        return access.entry(access.subTree.newInstance(nodes));
    }

    private static Comparator<Entry> order(int firstDimension, boolean absolute) {
        return (left, right) -> {
            for (int offset = 0; offset < DIMENSIONS; offset++) {
                int dimension = (firstDimension + offset) % DIMENSIONS;
                long a = left.middle(dimension);
                long b = right.middle(dimension);
                int result = absolute ? Long.compare(Math.abs(a), Math.abs(b)) : Long.compare(a, b);
                if (result != 0) {
                    return result;
                }
            }
            return 0;
        };
    }

    /** A vanilla node, or a candidate bucket that has no node yet. */
    private static final class Entry {
        private final Object node;
        private final Entry[] members;
        private final long[] min;
        private final long[] max;

        private Entry(Object node, Entry[] members, long[] min, long[] max) {
            this.node = node;
            this.members = members;
            this.min = min;
            this.max = max;
        }

        private static Entry bucket(Entry[] members) {
            long[] min = members[0].min.clone();
            long[] max = members[0].max.clone();
            for (Entry member : members) {
                for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
                    min[dimension] = Math.min(min[dimension], member.min[dimension]);
                    max[dimension] = Math.max(max[dimension], member.max[dimension]);
                }
            }
            return new Entry(null, members, min, max);
        }

        private long middle(int dimension) {
            return (this.min[dimension] + this.max[dimension]) / 2L;
        }

        private long width() {
            long width = 0L;
            for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
                width += Math.abs(this.max[dimension] - this.min[dimension]);
            }
            return width;
        }

        private long distanceFromOrigin() {
            long distance = 0L;
            for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
                distance += Math.abs(middle(dimension));
            }
            return distance;
        }
    }

    /** Vanilla's node classes are not visible; only {@code Climate.RTree} is access-transformed. */
    private static final class Access {
        private static final Access INSTANCE = resolve();

        private final Constructor<?> leaf;
        private final Constructor<?> subTree;
        private final Constructor<?> tree;
        private final Field parameterSpace;

        private Access() throws ReflectiveOperationException {
            String prefix = Climate.RTree.class.getName() + '$';
            ClassLoader loader = Climate.RTree.class.getClassLoader();
            Class<?> node = Class.forName(prefix + "Node", false, loader);
            this.leaf = Class.forName(prefix + "Leaf", false, loader)
                    .getDeclaredConstructor(Climate.ParameterPoint.class, Object.class);
            this.subTree = Class.forName(prefix + "SubTree", false, loader).getDeclaredConstructor(List.class);
            this.tree = Climate.RTree.class.getDeclaredConstructor(node);
            this.parameterSpace = field(node, "f_186956_", "parameterSpace");
            this.leaf.setAccessible(true);
            this.subTree.setAccessible(true);
            this.tree.setAccessible(true);
            this.parameterSpace.setAccessible(true);
        }

        private static Access resolve() {
            try {
                return new Access();
            } catch (ReflectiveOperationException | RuntimeException failure) {
                VHAccelerator.LOGGER.warn("Climate tree layout not recognised; using vanilla build", failure);
                return null;
            }
        }

        private static Field field(Class<?> type, String srgName, String officialName)
                throws NoSuchFieldException {
            try {
                return type.getDeclaredField(srgName);
            } catch (NoSuchFieldException development) {
                return type.getDeclaredField(officialName);
            }
        }

        private Entry entry(Object node) throws IllegalAccessException {
            Climate.Parameter[] space = (Climate.Parameter[]) this.parameterSpace.get(node);
            long[] min = new long[DIMENSIONS];
            long[] max = new long[DIMENSIONS];
            for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
                min[dimension] = space[dimension].min();
                max[dimension] = space[dimension].max();
            }
            return new Entry(node, null, min, max);
        }
    }
}
