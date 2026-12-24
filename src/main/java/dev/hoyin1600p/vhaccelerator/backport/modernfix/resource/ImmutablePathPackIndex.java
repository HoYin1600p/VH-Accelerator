/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: common/src/main/java/org/embeddedt/modernfix/resources/PackResourcesCacheEngine.java
 * Upstream commit: 4cde23f4fe2c3c8422ea21195a6f6f9125ef7dc8
 * Original copyright: Copyright (c) 2025 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; one lazy snapshot per PackType, softly shared between
 * packs that resolve to the same root.
 * Modified: 2026-10-24; added prewarm() so a worker can build the snapshot ahead of the first query.
 * Modified: 2026-08-30; retargeted the tree index to Forge 40's PathResourcePack API,
 * restricted it to immutable filesystems, and added fail-closed scan limits and
 * Minecraft 1.18.2's server-language namespace fallback.
 */
package dev.hoyin1600p.vhaccelerator.backport.modernfix.resource;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.resource.PackIndexPrewarmer;
import java.io.IOException;
import java.lang.ref.SoftReference;
import java.lang.ref.WeakReference;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ResourceLocationException;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;

/**
 * Lazy, immutable trees of the {@code assets/} and {@code data/} roots in a
 * jar-backed Forge path pack. Each root is walked only when its
 * {@link PackType} is first needed.
 *
 * <p>Each tree is accepted atomically. Any failed or suspicious scan
 * permanently returns control of the whole pack to Forge's original
 * implementation, so callers can never observe a partial tree.</p>
 *
 * <p>Built trees are shared through soft references between packs that resolve
 * to the same root of the same filesystem. A pack holds its own trees strongly;
 * once it is gone only the soft reference remains.</p>
 */
public final class ImmutablePathPackIndex {
    private static final int MAX_FILES_PER_ROOT = 1_000_000;
    private static final List<PackType> INDEXED_TYPES = List.of(
            PackType.CLIENT_RESOURCES,
            PackType.SERVER_DATA
    );
    /** Weakly keyed by filesystem so a closed one is not kept alive. */
    private static final Map<FileSystem, Map<RootKey, SharedSlot>> SHARED =
            new WeakHashMap<>();
    private static final Set<PackType> DEMANDED = ConcurrentHashMap.newKeySet();
    /** Packs to prewarm again when a second type comes into use; guarded by itself. */
    private static final List<WeakReference<PackIndexPrewarmer.Source>> TRACKED =
            new ArrayList<>();

    private final Map<PackType, Path> resolvedRoots;
    private final String debugName;
    private final AtomicReferenceArray<Snapshot> snapshots =
            new AtomicReferenceArray<>(PackType.values().length);
    private volatile boolean rejected;

    private ImmutablePathPackIndex(
            Map<PackType, Path> resolvedRoots,
            String debugName
    ) {
        this.resolvedRoots = Map.copyOf(resolvedRoots);
        this.debugName = debugName;
    }

    @Nullable
    public static ImmutablePathPackIndex create(
            Path source,
            PathResolver resolver
    ) {
        try {
            // Preserve the exclusion for exploded/development mod folders.
            // A virtual resolver alone must not authorize caching a disk folder.
            if (!immutableFileSystem(source) && !Files.isRegularFile(source)) {
                return null;
            }
            // Forge's mod packs expose the outer archive as getSource(), but
            // override resolve() to use IModFile.findResource (also for JarJar).
            // Validate the actual resource roots, never the archive's disk path.
            EnumMap<PackType, Path> roots = new EnumMap<>(PackType.class);
            for (PackType type : INDEXED_TYPES) {
                Path root = resolver.resolve(type.getDirectory());
                if (root == null || !immutableFileSystem(root)) {
                    return null;
                }
                roots.put(type, root.toAbsolutePath());
            }
            return new ImmutablePathPackIndex(
                    roots,
                    source.toAbsolutePath().toString()
            );
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /** Creates an index for vanilla's already-resolved immutable type roots. */
    @Nullable
    public static ImmutablePathPackIndex createVanilla(
            Map<PackType, Path> roots
    ) {
        try {
            for (PackType type : INDEXED_TYPES) {
                Path root = roots.get(type);
                if (root == null || !immutableFileSystem(root)) {
                    return null;
                }
            }
            Path debugRoot = roots.get(PackType.CLIENT_RESOURCES);
            return new ImmutablePathPackIndex(
                    roots,
                    debugRoot.toAbsolutePath().toString()
            );
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /**
     * Returns null until another indexed operation has built the tree it needs.
     * Namespace discovery therefore never turns one cheap query into a full
     * pack scan.
     */
    @Nullable
    public Set<String> cachedNamespaces(PackType type) {
        if (this.rejected) {
            return null;
        }
        Snapshot current = peek(type);
        // Without a data root, server namespaces come from assets (language files).
        if (type == PackType.SERVER_DATA && (current == null
                ? !Files.isDirectory(this.resolvedRoots.get(type))
                : !current.present())) {
            current = peek(PackType.CLIENT_RESOURCES);
        }
        return current == null ? null : current.namespaces();
    }

    /** Returns null when this path cannot be answered safely by the index. */
    @Nullable
    public Boolean hasResource(String name) {
        ParsedPath parsed = ParsedPath.parse(name);
        if (parsed == null) {
            return null;
        }
        Snapshot current = snapshot(parsed.type());
        if (current == null) {
            return null;
        }
        Node node = current.root().find(parsed.components());
        return node != null && node.file;
    }

    /** Returns null when Forge must execute its original resource walk. */
    @Nullable
    public Collection<ResourceLocation> resources(
            PackType type,
            String namespace,
            String prefix,
            int maxDepth,
            Predicate<String> filter
    ) {
        if (!INDEXED_TYPES.contains(type)
                || namespace == null
                || namespace.isEmpty()
                || prefix == null
                || prefix.indexOf('\\') >= 0) {
            return null;
        }
        Snapshot current = snapshot(type);
        if (current == null) {
            return null;
        }
        if (prefix.startsWith("/")) {
            // Forge walks every file of the namespace and keeps the relative
            // paths that start with the requested one. A leading slash makes
            // the requested path absolute, which no relative path starts
            // with, so the walk always returns nothing. vhapi lists six GUI
            // texture folders this way on every blocks atlas stitch: 5.7 s of
            // walking in Wolds for empty results.
            return new ArrayList<>();
        }
        if (maxDepth < 0) {
            return new ArrayList<>();
        }

        Node namespaceRoot = current.root().child(namespace);
        if (namespaceRoot == null) {
            return new ArrayList<>();
        }

        String[] components = split(prefix);
        Node requestedRoot = namespaceRoot.find(components);
        if (requestedRoot == null) {
            return new ArrayList<>();
        }

        String normalizedPrefix = String.join("/", components);
        List<ResourceLocation> matches = new ArrayList<>();
        requestedRoot.collect(
                namespace,
                normalizedPrefix,
                components.length,
                maxDepth,
                filter,
                matches
        );
        // Minecraft 1.18.2's DefaultClientPackResources appends generated
        // resources directly to the collection returned by this method.
        // Return a fresh mutable list even though the backing index is
        // immutable; returning List.of/List.copyOf crashes vanilla callers.
        return matches;
    }

    /**
     * Builds the trees of the types in use (both when none has been noted) if
     * no thread has yet. Safe to call from any thread: the build is serialized
     * per pack, a tree already built or rejected returns immediately, and a
     * failed build leaves the pack on Forge's original path exactly as a lazy
     * query would.
     */
    public void prewarm() {
        for (PackType type : INDEXED_TYPES) {
            if (DEMANDED.isEmpty() || DEMANDED.contains(type)) {
                snapshot(type);
            }
        }
    }

    /** Records a pack so it can be prewarmed again for a later second type. */
    public static void track(PackIndexPrewarmer.Source pack) {
        synchronized (TRACKED) {
            if (DEMANDED.size() < INDEXED_TYPES.size()) {
                TRACKED.add(new WeakReference<>(pack));
            }
        }
    }

    /**
     * Records that resources of this type are in use, which is what prewarming
     * builds. Returns true when it joins a type already in use: the tracked
     * packs are then registered with the prewarmer again and the caller should
     * kick it.
     */
    public static boolean noteDemand(PackType type) {
        if (DEMANDED.contains(type)) {
            return false;
        }
        synchronized (TRACKED) {
            if (!DEMANDED.add(type) || DEMANDED.size() < 2) {
                return false;
            }
            for (WeakReference<PackIndexPrewarmer.Source> reference : TRACKED) {
                PackIndexPrewarmer.Source pack = reference.get();
                if (pack != null) {
                    PackIndexPrewarmer.register(pack);
                }
            }
            TRACKED.clear();
            return true;
        }
    }

    static void resetSharedStateForTesting() {
        synchronized (SHARED) {
            SHARED.clear();
        }
        synchronized (TRACKED) {
            DEMANDED.clear();
            TRACKED.clear();
        }
    }

    /**
     * Canonical text of both trees (types in index order, children in
     * insertion order, files marked), or null when rejected. Test seam for
     * proving that two builds of one pack are identical.
     */
    @Nullable
    String describeForTesting() {
        StringBuilder text = new StringBuilder();
        for (PackType type : INDEXED_TYPES) {
            Snapshot built = snapshot(type);
            if (built == null) {
                return null;
            }
            text.append(type.getDirectory())
                    .append(built.present() ? "+" : "-")
                    .append('\n');
            built.root().describe(text, 1);
        }
        return text.toString();
    }

    /** The tree of one type if this pack or a pack sharing its root built it. */
    @Nullable
    private Snapshot peek(PackType type) {
        Snapshot current = this.snapshots.get(type.ordinal());
        if (current == null) {
            current = sharedSlot(type).get();
            if (current != null) {
                this.snapshots.set(type.ordinal(), current);
            }
        }
        return current;
    }

    private SharedSlot sharedSlot(PackType type) {
        Path root = this.resolvedRoots.get(type);
        synchronized (SHARED) {
            return SHARED
                    .computeIfAbsent(root.getFileSystem(), ignored -> new HashMap<>())
                    .computeIfAbsent(
                            new RootKey(root.toString(), type),
                            ignored -> new SharedSlot()
                    );
        }
    }

    @Nullable
    private Snapshot snapshot(PackType type) {
        if (this.rejected) {
            return null;
        }
        Snapshot current = this.snapshots.get(type.ordinal());
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (this.rejected) {
                return null;
            }
            current = this.snapshots.get(type.ordinal());
            if (current != null) {
                return current;
            }
            try {
                SharedSlot slot = sharedSlot(type);
                synchronized (slot) {
                    current = slot.get();
                    if (current == null) {
                        current = build(type);
                        slot.snapshot = new SoftReference<>(current);
                    }
                }
                this.snapshots.set(type.ordinal(), current);
                return current;
            } catch (IOException | RuntimeException | LinkageError failure) {
                this.rejected = true;
                VHAccelerator.LOGGER.debug(
                        "Immutable resource tree deferred {} to Forge's original pack path",
                        this.debugName,
                        failure
                );
                return null;
            }
        }
    }

    private Snapshot build(PackType type) throws IOException {
        dev.hoyin1600p.vhaccelerator.startup.StartupWorkObserver.enter("resource.index.path.build", this);
        long started = System.nanoTime();
        Path typePath = this.resolvedRoots.get(type).toAbsolutePath();
        boolean present = Files.isDirectory(typePath);
        Node root = new Node();
        int files = 0;

        if (present) {
            try (Stream<Path> stream = Files.find(
                    typePath,
                    Integer.MAX_VALUE,
                    (path, attributes) -> attributes.isRegularFile()
            )) {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    if (++files > MAX_FILES_PER_ROOT) {
                        throw new IOException(
                                "resource pack exceeds the file safety limit"
                        );
                    }
                    Path relative = typePath.relativize(
                            iterator.next().toAbsolutePath()
                    );
                    String[] components = components(relative);
                    if (components.length < 2) {
                        continue;
                    }
                    root.insert(components, 0);
                }
            }
        }

        root.freeze();
        Snapshot complete = new Snapshot(root, present);
        VHAccelerator.LOGGER.debug(
                "Indexed {} immutable {} resources for {} in {} ms",
                files,
                type.getDirectory(),
                this.debugName,
                (System.nanoTime() - started) / 1_000_000L
        );
        dev.hoyin1600p.vhaccelerator.startup.ServerLaunchTimer.exitOperation("resource.index.path.build", null, (long) files);
        return complete;
    }

    private static boolean immutableFileSystem(Path path) {
        String scheme = path.getFileSystem().provider().getScheme();
        return "jar".equalsIgnoreCase(scheme)
                || "union".equalsIgnoreCase(scheme);
    }

    private static String[] components(Path relative) {
        List<String> components = new ArrayList<>(relative.getNameCount());
        for (Path part : relative) {
            String component = part.toString();
            if (!component.isEmpty()) {
                components.add(component);
            }
        }
        return components.toArray(String[]::new);
    }

    private static String[] split(String path) {
        if (path.isEmpty()) {
            return new String[0];
        }
        return Stream.of(path.split("/"))
                .filter(component -> !component.isEmpty())
                .toArray(String[]::new);
    }

    /**
     * One path component. Children are kept in insertion order, which is the
     * order listings return, in parallel arrays. Directories with more than
     * {@link #LINEAR_LIMIT} children add an open-addressed table of slot
     * indices keyed by the name's cached hash, so lookups stay hash-speed
     * without a map entry per child. Every plain file shares the immutable
     * {@link #FILE} node, so a file costs one array slot and its name.
     */
    private static final class Node {
        private static final int LINEAR_LIMIT = 8;
        private static final String[] NO_NAMES = new String[0];
        private static final Node[] NO_NODES = new Node[0];
        private static final Node FILE = new Node(true);
        /** Directory names repeat across every pack; file names rarely do. */
        private static final ConcurrentHashMap<String, String>
                DIRECTORY_NAMES = new ConcurrentHashMap<>();

        private String[] names = NO_NAMES;
        private Node[] nodes = NO_NODES;
        private int size;
        /** Slot + 1 per bucket (0 = empty); present only for large nodes. */
        private int[] table;
        private boolean file;

        private Node() {
        }

        private Node(boolean file) {
            this.file = file;
        }

        private static String directoryName(String name) {
            String existing = DIRECTORY_NAMES.putIfAbsent(name, name);
            return existing == null ? name : existing;
        }

        private void insert(String[] components, int index) {
            if (index == components.length) {
                this.file = true;
                return;
            }
            Node node = this;
            for (int position = index; position < components.length; position++) {
                boolean last = position == components.length - 1;
                String name = last ? components[position] : directoryName(components[position]);
                int slot = node.slot(name);
                Node child;
                if (slot < 0) {
                    child = last ? FILE : new Node();
                    node.add(name, child);
                } else {
                    child = node.nodes[slot];
                    if (child == FILE && !last) {
                        // Never mutate the shared leaf; split it into its own node.
                        child = new Node(true);
                        node.nodes[slot] = child;
                    } else if (last && child != FILE) {
                        child.file = true;
                    }
                }
                node = child;
            }
        }

        private int slot(String name) {
            int[] buckets = this.table;
            if (buckets != null) {
                int mask = buckets.length - 1;
                for (int bucket = spread(name.hashCode()) & mask; ; bucket = (bucket + 1) & mask) {
                    int entry = buckets[bucket];
                    if (entry == 0) {
                        return -1;
                    }
                    if (this.names[entry - 1].equals(name)) {
                        return entry - 1;
                    }
                }
            }
            for (int slot = 0; slot < this.size; slot++) {
                if (this.names[slot].equals(name)) {
                    return slot;
                }
            }
            return -1;
        }

        private void add(String name, Node child) {
            if (this.size == this.names.length) {
                int capacity = Math.max(4, this.size * 2);
                this.names = Arrays.copyOf(this.names, capacity);
                this.nodes = Arrays.copyOf(this.nodes, capacity);
            }
            this.names[this.size] = name;
            this.nodes[this.size] = child;
            this.size++;
            if (this.size <= LINEAR_LIMIT) {
                return;
            }
            if (this.table == null || this.size * 2 > this.table.length) {
                rebuildTable(this.size * 4);
            } else {
                place(this.table, this.size - 1);
            }
        }

        private void rebuildTable(int minimumBuckets) {
            int[] buckets = new int[Integer.highestOneBit(minimumBuckets - 1) << 1];
            for (int slot = 0; slot < this.size; slot++) {
                place(buckets, slot);
            }
            this.table = buckets;
        }

        private void place(int[] buckets, int slot) {
            int mask = buckets.length - 1;
            int bucket = spread(this.names[slot].hashCode()) & mask;
            while (buckets[bucket] != 0) {
                bucket = (bucket + 1) & mask;
            }
            buckets[bucket] = slot + 1;
        }

        private static int spread(int hash) {
            return hash ^ (hash >>> 16);
        }

        @Nullable
        private Node child(String name) {
            int slot = slot(name);
            return slot < 0 ? null : this.nodes[slot];
        }

        private boolean hasChildren() {
            return this.size > 0;
        }

        @Nullable
        private Node find(String[] components) {
            Node node = this;
            for (String component : components) {
                if (component.isEmpty()) {
                    continue;
                }
                node = node.child(component);
                if (node == null) {
                    return null;
                }
            }
            return node;
        }

        private void collect(
                String namespace,
                String path,
                int depth,
                int maxDepth,
                Predicate<String> filter,
                List<ResourceLocation> output
        ) {
            if (this.file
                    && depth <= maxDepth
                    && !path.endsWith(".mcmeta")) {
                int slash = path.lastIndexOf('/');
                String fileName = slash < 0
                        ? path
                        : path.substring(slash + 1);
                if (filter.test(fileName)) {
                    try {
                        output.add(ResourceLocation.fromNamespaceAndPath(
                                namespace,
                                path
                        ));
                    } catch (ResourceLocationException ignored) {
                        // Forge's original list path also rejects invalid IDs.
                    }
                }
            }
            if (depth >= maxDepth) {
                return;
            }
            for (int slot = 0; slot < this.size; slot++) {
                String childPath = path.isEmpty()
                        ? this.names[slot]
                        : path + "/" + this.names[slot];
                this.nodes[slot].collect(
                        namespace,
                        childPath,
                        depth + 1,
                        maxDepth,
                        filter,
                        output
                );
            }
        }

        private void describe(StringBuilder text, int depth) {
            for (int slot = 0; slot < this.size; slot++) {
                Node child = this.nodes[slot];
                text.append("  ".repeat(depth)).append(this.names[slot])
                        .append(child.file ? " [f]" : "")
                        .append('\n');
                child.describe(text, depth + 1);
            }
        }

        private void freeze() {
            if (this == FILE) {
                return;
            }
            for (int slot = 0; slot < this.size; slot++) {
                this.nodes[slot].freeze();
            }
            if (this.size == 0) {
                this.names = NO_NAMES;
                this.nodes = NO_NODES;
            } else if (this.size < this.names.length) {
                this.names = Arrays.copyOf(this.names, this.size);
                this.nodes = Arrays.copyOf(this.nodes, this.size);
            }
            if (this.table != null && this.table.length > Integer.highestOneBit(this.size * 2 - 1) << 1) {
                // Trim growth slack; keep the load factor at or below one half.
                rebuildTable(this.size * 2);
            }
        }
    }

    private record RootKey(String path, PackType type) {
    }

    /** One root's shared tree; its monitor serializes the build. */
    private static final class SharedSlot {
        private volatile SoftReference<Snapshot> snapshot;

        @Nullable
        private Snapshot get() {
            SoftReference<Snapshot> reference = this.snapshot;
            return reference == null ? null : reference.get();
        }
    }

    private record Snapshot(Node root, boolean present) {
        private Set<String> namespaces() {
            Set<String> namespaces = new LinkedHashSet<>();
            for (int slot = 0; slot < root.size; slot++) {
                if (root.nodes[slot].hasChildren()) {
                    namespaces.add(root.names[slot]);
                }
            }
            return Collections.unmodifiableSet(namespaces);
        }
    }

    private record ParsedPath(PackType type, String[] components) {
        @Nullable
        private static ParsedPath parse(String name) {
            if (name == null || name.indexOf('\\') >= 0) {
                return null;
            }
            String[] components = split(name);
            if (components.length < 3) {
                return null;
            }
            PackType type;
            if (PackType.CLIENT_RESOURCES.getDirectory().equals(
                    components[0]
            )) {
                type = PackType.CLIENT_RESOURCES;
            } else if (PackType.SERVER_DATA.getDirectory().equals(
                    components[0]
            )) {
                type = PackType.SERVER_DATA;
            } else {
                return null;
            }
            String[] relative = new String[components.length - 1];
            System.arraycopy(
                    components,
                    1,
                    relative,
                    0,
                    relative.length
            );
            return new ParsedPath(type, relative);
        }
    }

    @FunctionalInterface
    public interface PathResolver {
        Path resolve(String... paths);
    }
}
