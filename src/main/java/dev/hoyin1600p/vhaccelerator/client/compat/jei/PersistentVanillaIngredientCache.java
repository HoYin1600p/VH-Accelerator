package dev.hoyin1600p.vhaccelerator.client.compat.jei;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.client.cache.fingerprint.LoginStateFingerprint;
import dev.hoyin1600p.vhaccelerator.concurrent.SharedWorkers;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.hoyin1600p.vhaccelerator.util.AtomicFiles;
import dev.hoyin1600p.vhaccelerator.util.CacheFiles;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Stores only the completed item list returned by JEI's own vanilla item
 * factory. Cached stacks stay serialized until the current server-dependent
 * fingerprint has been validated, then they are reconstructed on the client
 * thread.
 */
public final class PersistentVanillaIngredientCache {
    private static final int MAGIC = 0x56484149;
    private static final int FORMAT_VERSION = 1;
    private static final int MAX_STACKS = 250_000;
    private static final Path DIRECTORY = FMLPaths.GAMEDIR.get()
            .resolve("cache")
            .resolve("vhaccelerator")
            .resolve("vanilla-item-ingredients");
    private static final int MAX_FILES = 8;
    private static final Executor WRITER = SharedWorkers.io();

    /** At most one server's payload is held at a time. */
    private static CompletableFuture<ServerCaches> preload;
    /** Server {@link #preload} was requested for; null for the latest used. */
    private static String preloadServerKey;
    private static boolean released;
    private static final ThreadLocal<List<ItemStack>> RESTORED_RESULT =
            new ThreadLocal<>();
    private static String reportedMissKey;

    private PersistentVanillaIngredientCache() {
    }

    /** Before a server is known, reads the most recently used server's files. */
    public static void prewarm() {
        loadedFor(null);
    }

    /** A null key accepts whichever server is already held. */
    private static synchronized CompletableFuture<ServerCaches> loadedFor(
            String serverKey
    ) {
        if (preload != null) {
            if (serverKey == null || serverKey.equals(preloadServerKey)) {
                return preload;
            }
            if (preloadServerKey == null) {
                // Reuse the latest-used preload if it turns out to be this server.
                preloadServerKey = serverKey;
                preload = preload.thenCompose(held ->
                        serverKey.equals(held.serverKey())
                                ? CompletableFuture.completedFuture(held)
                                : readAsync(serverKey));
                return preload;
            }
        }
        if (released && VHAcceleratorConfig.debugDiagnosticsEnabled()) {
            VHAccelerator.LOGGER.info(
                    "[debug] Rereading released {} files from disk",
                    "PersistentVanillaIngredientCache"
            );
        }
        released = false;
        preloadServerKey = serverKey;
        preload = readAsync(serverKey);
        return preload;
    }

    private static CompletableFuture<ServerCaches> readAsync(String serverKey) {
        return CompletableFuture.supplyAsync(
                () -> load(serverKey),
                SharedWorkers.io()
        );
    }

    /**
     * Once the client has consumed this cache, keeps it only if it holds
     * {@code keepServerKey}'s entries, so a reconnect or proxy backend switch
     * to the same address never rereads them. Otherwise, or before the preload
     * has finished, it is released. Cache files stay on disk.
     */
    public static synchronized void releaseMemory(String keepServerKey) {
        CompletableFuture<ServerCaches> current = preload;
        if (current == null) {
            return;
        }
        if (keepServerKey == null
                || !current.isDone()
                || current.isCompletedExceptionally()
                || !keepServerKey.equals(current.join().serverKey())) {
            released = true;
            preloadServerKey = null;
            preload = null;
            return;
        }
        preloadServerKey = keepServerKey;
    }

    /**
     * Starts reading the cache files for a new connection unless this
     * server's entries are already held in memory.
     */
    public static void prewarmFor(String serverKey) {
        loadedFor(serverKey);
    }

    public static synchronized void beginConnection() {
        reportedMissKey = null;
        RESTORED_RESULT.remove();
    }

    public static List<ItemStack> restore(String jeiGeneration) {
        if (!enabled()) {
            return null;
        }
        LoginStateFingerprint.Snapshot fingerprint =
                LoginStateFingerprint.current();
        if (fingerprint == null) {
            return null;
        }

        String cacheKey = cacheKey(fingerprint.serverKey(), jeiGeneration);
        CachedIngredientList cached = loadedFor(fingerprint.serverKey())
                .join().caches().get(cacheKey);
        if (cached == null) {
            reportMiss(
                    fingerprint,
                    jeiGeneration,
                    "no compatible cache exists for this server and JEI generation"
            );
            return null;
        }

        LoginStateFingerprint.IngredientDependencies stored =
                cached.dependencies();
        LoginStateFingerprint.IngredientDependencies current =
                fingerprint.ingredients();
        String mismatch = mismatch(stored, current);
        if (mismatch != null) {
            reportMiss(fingerprint, jeiGeneration, mismatch);
            return null;
        }

        long started = System.nanoTime();
        try {
            List<ItemStack> restored = new ArrayList<>(cached.stacks().size());
            for (CompoundTag serialized : cached.stacks()) {
                ItemStack stack = ItemStack.of(serialized.copy());
                if (stack.isEmpty() || stack.getItem() == Items.AIR) {
                    reportMiss(
                            fingerprint,
                            jeiGeneration,
                            "a cached item stack no longer resolves"
                    );
                    return null;
                }
                restored.add(stack);
            }
            VHAccelerator.LOGGER.info(
                    "Restored {} JEI {} vanilla item ingredients from the "
                            + "persistent cache in {} ms",
                    restored.size(),
                    jeiGeneration,
                    (System.nanoTime() - started) / 1_000_000L
            );
            RESTORED_RESULT.set(restored);
            Path used = cachePath(fingerprint.serverKey(), jeiGeneration);
            CompletableFuture.runAsync(() -> touch(used), WRITER);
            return restored;
        } catch (RuntimeException | LinkageError failure) {
            VHAccelerator.LOGGER.warn(
                    "Could not reconstruct the persistent JEI {} vanilla "
                            + "ingredient cache; running JEI's original factory",
                    jeiGeneration,
                    failure
            );
            return null;
        }
    }

    public static void record(
            String jeiGeneration,
            List<ItemStack> itemStacks
    ) {
        List<ItemStack> restored = RESTORED_RESULT.get();
        RESTORED_RESULT.remove();
        if (restored == itemStacks) {
            return;
        }
        if (!enabled()
                || itemStacks.isEmpty()
                || itemStacks.size() > MAX_STACKS) {
            return;
        }
        LoginStateFingerprint.Snapshot fingerprint =
                LoginStateFingerprint.current();
        if (fingerprint == null) {
            return;
        }

        long started = System.nanoTime();
        List<CompoundTag> serialized = new ArrayList<>(itemStacks.size());
        try {
            for (ItemStack stack : itemStacks) {
                if (stack.isEmpty() || stack.getItem() == Items.AIR) {
                    return;
                }
                serialized.add(stack.save(new CompoundTag()));
            }
        } catch (RuntimeException | LinkageError failure) {
            VHAccelerator.LOGGER.warn(
                    "Could not serialize JEI {} vanilla item ingredients; "
                            + "the persistent cache will not be updated",
                    jeiGeneration,
                    failure
            );
            return;
        }

        CachedIngredientList cached = new CachedIngredientList(
                fingerprint.ingredients(),
                List.copyOf(serialized)
        );
        String cacheKey = cacheKey(fingerprint.serverKey(), jeiGeneration);
        loadedFor(fingerprint.serverKey()).join().caches().put(cacheKey, cached);
        VHAccelerator.LOGGER.info(
                "Captured {} JEI {} vanilla item ingredients for persistent "
                        + "caching in {} ms",
                serialized.size(),
                jeiGeneration,
                (System.nanoTime() - started) / 1_000_000L
        );
        CompletableFuture.runAsync(
                () -> save(
                        fingerprint.serverKey(),
                        jeiGeneration,
                        cached
                ),
                WRITER
        );
    }

    private static boolean enabled() {
        return JeiRecoveryReload.optimizationsAllowed()
                && VHAcceleratorClientConfig.optimizationsEnabled()
                && VHAcceleratorClientConfig.VALUES
                        .persistentVanillaIngredientCache
                        .get();
    }

    private static String mismatch(
            LoginStateFingerprint.IngredientDependencies stored,
            LoginStateFingerprint.IngredientDependencies current
    ) {
        if (!stored.localCodeHash().equals(current.localCodeHash())) {
            return "local mods, mod files, or the item registry changed";
        }
        if (!stored.localConfigHash().equals(current.localConfigHash())) {
            return "the local configuration changed";
        }
        if (!stored.tagPayloadHash().equals(current.tagPayloadHash())) {
            return "the synchronized item tags changed";
        }
        if (!stored.serverConfigHash().equals(current.serverConfigHash())) {
            return "the synchronized Forge server configs changed";
        }
        if (!stored.value().equals(current.value())) {
            return "the ingredient-cache schema changed";
        }
        return null;
    }

    private static synchronized void reportMiss(
            LoginStateFingerprint.Snapshot fingerprint,
            String jeiGeneration,
            String reason
    ) {
        String missKey = fingerprint.serverKey()
                + ":"
                + jeiGeneration
                + ":"
                + fingerprint.ingredients().value();
        if (missKey.equals(reportedMissKey)) {
            return;
        }
        reportedMissKey = missKey;
        VHAccelerator.LOGGER.info(
                "Persistent JEI {} vanilla ingredient cache miss because {}; "
                        + "running JEI's original factory",
                jeiGeneration,
                reason
        );
    }

    private static ServerCaches load(String requestedServerKey) {
        Map<String, CachedIngredientList> caches = new ConcurrentHashMap<>();
        String serverKey = requestedServerKey;
        if (Files.isDirectory(DIRECTORY)) {
            try {
                List<Path> files = cacheFiles();
                if (serverKey == null) {
                    serverKey = files.stream()
                            .max(Comparator.comparingLong(
                                    PersistentVanillaIngredientCache::lastModified))
                            .map(PersistentVanillaIngredientCache::serverKeyOf)
                            .orElse(null);
                }
                for (Path path : files) {
                    if (serverKey != null && serverKey.equals(serverKeyOf(path))) {
                        loadOne(path, caches);
                    }
                }
            } catch (IOException exception) {
                VHAccelerator.LOGGER.warn(
                        "Could not preload persistent vanilla ingredient caches",
                        exception
                );
            }
        }
        if (!caches.isEmpty()) {
            VHAccelerator.LOGGER.info(
                    "Preloaded {} persistent vanilla ingredient cache(s)",
                    caches.size()
            );
        }
        return new ServerCaches(serverKey, caches);
    }

    private static List<Path> cacheFiles() throws IOException {
        try (var paths = Files.list(DIRECTORY)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".nbt"))
                    .toList();
        }
    }

    /** The server part of a {@code <serverKey>-<generation>.nbt} name. */
    private static String serverKeyOf(Path path) {
        String name = path.getFileName().toString();
        int separator = name.indexOf('-');
        return separator < 0 ? name : name.substring(0, separator);
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException ignored) {
            return 0L;
        }
    }

    private static void touch(Path path) {
        try {
            Files.setLastModifiedTime(path, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // Only affects which server is preloaded and pruned first.
        }
    }

    /** Deletes the least recently used other servers' files above the cap. */
    private static void prune(String currentServerKey) {
        try {
            List<Path> files = cacheFiles();
            int excess = files.size() - MAX_FILES;
            if (excess <= 0) {
                return;
            }
            List<Path> oldest = files.stream()
                    .filter(path -> !currentServerKey.equals(serverKeyOf(path)))
                    .sorted(Comparator.comparingLong(
                            PersistentVanillaIngredientCache::lastModified))
                    .limit(excess)
                    .toList();
            for (Path path : oldest) {
                Files.deleteIfExists(path);
            }
        } catch (IOException | RuntimeException exception) {
            VHAccelerator.LOGGER.warn(
                    "Could not prune old vanilla ingredient caches",
                    exception
            );
        }
    }

    private static void loadOne(
            Path path,
            Map<String, CachedIngredientList> destination
    ) {
        try (InputStream input = new BufferedInputStream(
                Files.newInputStream(path)
        )) {
            CompoundTag root = NbtIo.readCompressed(input);
            if (root.getInt("magic") != MAGIC
                    || root.getInt("format") != FORMAT_VERSION) {
                return;
            }
            String serverKey = root.getString("server");
            String generation = root.getString("jei");
            if (serverKey.length() != 64
                    || !("9".equals(generation) || "10".equals(generation))) {
                throw new IOException("Invalid ingredient cache identity");
            }

            LoginStateFingerprint.IngredientDependencies dependencies =
                    new LoginStateFingerprint.IngredientDependencies(
                            root.getString("dependencies"),
                            root.getString("localCode"),
                            root.getString("localConfigs"),
                            root.getString("tags"),
                            root.getString("serverConfigs")
                    );
            ListTag stackTags = root.getList("stacks", Tag.TAG_COMPOUND);
            int count = root.getInt("count");
            if (count <= 0
                    || count != stackTags.size()
                    || count > MAX_STACKS) {
                throw new IOException(
                        "Invalid vanilla ingredient count " + count
                );
            }

            List<CompoundTag> stacks = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                CompoundTag stack = stackTags.getCompound(index);
                if (!stack.contains("id", Tag.TAG_STRING)) {
                    throw new IOException(
                            "Invalid item stack at index " + index
                    );
                }
                stacks.add(stack.copy());
            }
            destination.put(
                    cacheKey(serverKey, generation),
                    new CachedIngredientList(
                            dependencies,
                            List.copyOf(stacks)
                    )
            );
        } catch (EOFException exception) {
            VHAccelerator.LOGGER.warn(
                    "Ignoring truncated vanilla ingredient cache {}",
                    path.getFileName()
            );
        } catch (IOException | RuntimeException exception) {
            VHAccelerator.LOGGER.warn(
                    "Ignoring invalid vanilla ingredient cache {}",
                    path.getFileName(),
                    exception
            );
        }
    }

    private static void save(
            String serverKey,
            String jeiGeneration,
            CachedIngredientList cached
    ) {
        Path temporary = null;
        try {
            Files.createDirectories(DIRECTORY);
            Path target = cachePath(serverKey, jeiGeneration);
            temporary = Files.createTempFile(
                    DIRECTORY,
                    serverKey + "-" + jeiGeneration + "-",
                    CacheFiles.TEMP_SUFFIX
            );

            CompoundTag root = new CompoundTag();
            root.putInt("magic", MAGIC);
            root.putInt("format", FORMAT_VERSION);
            root.putString("server", serverKey);
            root.putString("jei", jeiGeneration);
            LoginStateFingerprint.IngredientDependencies dependencies =
                    cached.dependencies();
            root.putString("dependencies", dependencies.value());
            root.putString("localCode", dependencies.localCodeHash());
            root.putString("localConfigs", dependencies.localConfigHash());
            root.putString("tags", dependencies.tagPayloadHash());
            root.putString("serverConfigs", dependencies.serverConfigHash());
            root.putInt("count", cached.stacks().size());
            ListTag stacks = new ListTag();
            cached.stacks().stream()
                    .map(CompoundTag::copy)
                    .forEach(stacks::add);
            root.put("stacks", stacks);

            try (OutputStream output = new BufferedOutputStream(
                    Files.newOutputStream(temporary)
            )) {
                NbtIo.writeCompressed(root, output);
            }
            AtomicFiles.moveIntoPlace(temporary, target);
            prune(serverKey);
            VHAccelerator.LOGGER.info(
                    "Persisted {} JEI {} vanilla item ingredients for future logins",
                    cached.stacks().size(),
                    jeiGeneration
            );
        } catch (IOException | RuntimeException exception) {
            VHAccelerator.LOGGER.warn(
                    "Could not persist the JEI {} vanilla ingredient cache",
                    jeiGeneration,
                    exception
            );
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // A failed temporary-file cleanup is harmless.
                }
            }
        }
    }

    private static String cacheKey(
            String serverKey,
            String jeiGeneration
    ) {
        return serverKey + ":" + jeiGeneration;
    }

    private static Path cachePath(
            String serverKey,
            String jeiGeneration
    ) {
        return DIRECTORY.resolve(
                serverKey + "-" + jeiGeneration + ".nbt"
        );
    }

    private record ServerCaches(
            String serverKey,
            Map<String, CachedIngredientList> caches
    ) {
    }

    private record CachedIngredientList(
            LoginStateFingerprint.IngredientDependencies dependencies,
            List<CompoundTag> stacks
    ) {
    }
}
