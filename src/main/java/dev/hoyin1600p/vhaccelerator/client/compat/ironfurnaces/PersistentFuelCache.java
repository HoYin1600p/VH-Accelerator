package dev.hoyin1600p.vhaccelerator.client.compat.ironfurnaces;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.cache.ServerScopedCacheMemory;
import dev.hoyin1600p.vhaccelerator.client.cache.fingerprint.LoginStateFingerprint;
import dev.hoyin1600p.vhaccelerator.concurrent.SharedWorkers;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.hoyin1600p.vhaccelerator.util.AtomicFiles;
import dev.hoyin1600p.vhaccelerator.util.CacheFiles;
import dev.hoyin1600p.vhaccelerator.util.Digests;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;

final class PersistentFuelCache {
    private static final int MAGIC = 0x56484146;
    private static final int SINGLE_SLOT_FORMAT_VERSION = 2;
    private static final int FORMAT_VERSION = 3;
    private static final int MAX_ENTRIES = 100_000;
    private static final Path DIRECTORY = FMLPaths.GAMEDIR.get()
            .resolve("cache")
            .resolve("vhaccelerator")
            .resolve("iron-furnaces-fuels");

    private static volatile CompletableFuture<Map<String, List<CachedFuelList>>> preload;
    private static boolean released;
    private static String retainedServerKey;

    private PersistentFuelCache() {
    }

    static void prewarm() {
        loaded();
    }

    private static CompletableFuture<Map<String, List<CachedFuelList>>> loaded() {
        CompletableFuture<Map<String, List<CachedFuelList>>> current = preload;
        if (current != null) {
            return current;
        }
        synchronized (PersistentFuelCache.class) {
            if (preload == null) {
                if (released && VHAcceleratorConfig.debugDiagnosticsEnabled()) {
                    VHAccelerator.LOGGER.info(
                            "[debug] Rereading released {} files from disk",
                            "PersistentFuelCache"
                    );
                }
                released = false;
                preload = CompletableFuture.supplyAsync(
                        PersistentFuelCache::loadAll,
                        SharedWorkers.io()
                );
            }
            return preload;
        }
    }

    /**
     * Once the client has consumed this cache, keeps only
     * {@code keepServerKey}'s entries in memory, so a reconnect or proxy
     * backend switch to the same address never rereads them, and releases
     * every other server's data. With no key, or before the preload has
     * finished, everything is released. Cache files always stay on disk.
     */
    public static synchronized void releaseMemory(String keepServerKey) {
        CompletableFuture<Map<String, List<CachedFuelList>>> current = preload;
        if (current == null) {
            return;
        }
        if (keepServerKey == null
                || !current.isDone()
                || current.isCompletedExceptionally()) {
            released = true;
            retainedServerKey = null;
            preload = null;
            return;
        }
        preload = CompletableFuture.completedFuture(
                ServerScopedCacheMemory.retain(current.join(), keepServerKey)
        );
        retainedServerKey = keepServerKey;
    }

    /**
     * Starts reading the cache files for a new connection unless this
     * server's entries are already held in memory.
     */
    public static synchronized void prewarmFor(String serverKey) {
        if (retainedServerKey != null
                && (serverKey == null || !retainedServerKey.equals(serverKey))) {
            released = true;
            retainedServerKey = null;
            preload = null;
        }
        prewarm();
    }

    static LookupResult find(
            String serverKey,
            LoginStateFingerprint.FuelDependencies current
    ) {
        prewarm();
        Map<String, List<CachedFuelList>> caches = loaded().join();
        List<CachedFuelList> slots = caches.get(serverKey);
        if (slots == null || slots.isEmpty()) {
            return LookupResult.miss("no compatible cache exists for this server");
        }
        int match = Slots.indexOf(slots, current);
        if (match >= 0) {
            CachedFuelList cached = slots.get(match);
            if (match > 0) {
                caches.put(serverKey, Slots.put(slots, cached));
                CompletableFuture.runAsync(
                        () -> persist(serverKey, caches), SharedWorkers.io()
                );
            }
            return LookupResult.hit(cached);
        }
        LoginStateFingerprint.FuelDependencies stored = slots.get(0).dependencies();
        if (!stored.tagPayloadHash().equals(current.tagPayloadHash())) {
            VHAccelerator.LOGGER.info(
                    "Iron Furnaces fuel cache tag fingerprint changed from {} to {} "
                            + "({} cached variant(s))",
                    Slots.abbreviate(stored.tagPayloadHash()),
                    Slots.abbreviate(current.tagPayloadHash()),
                    slots.size()
            );
        }
        if (!stored.localCodeHash().equals(current.localCodeHash())) {
            return LookupResult.miss(
                    "local mods, mod files, or item registry changed"
            );
        }
        if (!stored.tagPayloadHash().equals(current.tagPayloadHash())) {
            return LookupResult.miss("the synchronized server tags changed");
        }
        if (!stored.serverConfigHash().equals(current.serverConfigHash())) {
            return LookupResult.miss(
                    "the synchronized Forge server configs changed"
            );
        }
        return LookupResult.miss("the fuel-cache schema changed");
    }

    static void save(
            String serverKey,
            LoginStateFingerprint.FuelDependencies dependencies,
            List<FuelEntry> entries
    ) {
        prewarm();
        CachedFuelList cached = new CachedFuelList(
                dependencies,
                List.copyOf(entries)
        );
        Map<String, List<CachedFuelList>> caches = loaded().join();
        caches.compute(serverKey, (key, slots) -> Slots.put(slots, cached));
        persist(serverKey, caches);
    }

    /** Writes the server's current slots, so a late write is never stale. */
    private static synchronized void persist(
            String serverKey,
            Map<String, List<CachedFuelList>> caches
    ) {
        List<CachedFuelList> slots = caches.get(serverKey);
        if (slots == null) {
            return;
        }
        Path temporary = null;
        try {
            Files.createDirectories(DIRECTORY);
            Path target = cachePath(serverKey);
            temporary = Files.createTempFile(
                    DIRECTORY,
                    serverKey + "-",
                    CacheFiles.TEMP_SUFFIX
            );
            try (DataOutputStream output = new DataOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(temporary))
            )) {
                Slots.write(output, slots);
            }

            AtomicFiles.moveIntoPlace(temporary, target);
            VHAccelerator.LOGGER.info(
                    "Persisted {} Iron Furnaces fuel entries for future logins "
                            + "({} cached variant(s))",
                    slots.get(0).entries().size(),
                    slots.size()
            );
        } catch (IOException exception) {
            VHAccelerator.LOGGER.warn(
                    "Could not persist the Iron Furnaces fuel cache",
                    exception
            );
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // A failed temporary-file cleanup is harmless and retried by the OS.
                }
            }
        }
    }

    private static Map<String, List<CachedFuelList>> loadAll() {
        Map<String, List<CachedFuelList>> caches = new ConcurrentHashMap<>();
        if (!Files.isDirectory(DIRECTORY)) {
            return caches;
        }

        try (Stream<Path> paths = Files.list(DIRECTORY)) {
            paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".bin"))
                    .forEach(path -> loadOne(path, caches));
        } catch (IOException exception) {
            VHAccelerator.LOGGER.warn(
                    "Could not preload persistent Iron Furnaces fuel caches",
                    exception
            );
        }
        if (!caches.isEmpty()) {
            VHAccelerator.LOGGER.info(
                    "Preloaded {} persistent Iron Furnaces fuel cache(s)",
                    caches.size()
            );
        }
        return caches;
    }

    private static void loadOne(
            Path path,
            Map<String, List<CachedFuelList>> destination
    ) {
        try (DataInputStream input = new DataInputStream(
                new BufferedInputStream(Files.newInputStream(path))
        )) {
            List<CachedFuelList> slots = Slots.read(input);
            if (slots.isEmpty()) {
                return;
            }

            String fileName = path.getFileName().toString();
            String serverKey = fileName.substring(0, fileName.length() - 4);
            if (serverKey.length() != 64) {
                throw new IOException("Invalid server cache key");
            }
            destination.put(serverKey, slots);
        } catch (EOFException exception) {
            VHAccelerator.LOGGER.warn(
                    "Ignoring truncated Iron Furnaces cache {}", path.getFileName()
            );
        } catch (IOException | RuntimeException exception) {
            VHAccelerator.LOGGER.warn(
                    "Ignoring invalid Iron Furnaces cache {}", path.getFileName(),
                    exception
            );
        }
    }

    private static Path cachePath(String serverKey) {
        return DIRECTORY.resolve(serverKey + ".bin");
    }

    /**
     * One server's variants, most recently used first. Kept free of the outer
     * class's game paths so it can be tested.
     */
    static final class Slots {
        static final int MAX_SLOTS = 3;

        private Slots() {
        }

        static int indexOf(
                List<CachedFuelList> slots,
                LoginStateFingerprint.FuelDependencies dependencies
        ) {
            for (int index = 0; index < slots.size(); index++) {
                if (slots.get(index).dependencies().equals(dependencies)) {
                    return index;
                }
            }
            return -1;
        }

        /** A new list with {@code used} in front and the oldest overflow dropped. */
        static List<CachedFuelList> put(
                List<CachedFuelList> slots,
                CachedFuelList used
        ) {
            List<CachedFuelList> result = new ArrayList<>(MAX_SLOTS);
            result.add(used);
            if (slots != null) {
                for (CachedFuelList slot : slots) {
                    if (result.size() < MAX_SLOTS
                            && !slot.dependencies().equals(used.dependencies())) {
                        result.add(slot);
                    }
                }
            }
            return List.copyOf(result);
        }

        static String abbreviate(String hash) {
            return hash.length() <= 8 ? hash : hash.substring(0, 8);
        }

        static void write(DataOutputStream output, List<CachedFuelList> slots)
                throws IOException {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            output.writeInt(slots.size());
            for (CachedFuelList slot : slots) {
                LoginStateFingerprint.FuelDependencies dependencies =
                        slot.dependencies();
                output.writeUTF(dependencies.value());
                output.writeUTF(dependencies.localCodeHash());
                output.writeUTF(dependencies.tagPayloadHash());
                output.writeUTF(dependencies.serverConfigHash());
                output.writeInt(slot.entries().size());
                for (FuelEntry entry : slot.entries()) {
                    output.writeUTF(entry.itemId());
                    output.writeInt(entry.burnTime());
                }
                output.writeUTF(manifestHash(slot.entries()));
            }
        }

        /** Empty for another format; a single-slot file is read as one slot. */
        static List<CachedFuelList> read(DataInputStream input) throws IOException {
            if (input.readInt() != MAGIC) {
                return List.of();
            }
            int version = input.readInt();
            if (version != SINGLE_SLOT_FORMAT_VERSION && version != FORMAT_VERSION) {
                return List.of();
            }
            int slotCount = version == SINGLE_SLOT_FORMAT_VERSION ? 1 : input.readInt();
            if (slotCount < 0 || slotCount > MAX_SLOTS) {
                throw new IOException("Invalid fuel cache slot count " + slotCount);
            }
            List<CachedFuelList> slots = new ArrayList<>(slotCount);
            for (int slot = 0; slot < slotCount; slot++) {
                slots.add(readSlot(input));
            }
            return List.copyOf(slots);
        }

        private static CachedFuelList readSlot(DataInputStream input)
                throws IOException {
            LoginStateFingerprint.FuelDependencies dependencies =
                    new LoginStateFingerprint.FuelDependencies(
                            input.readUTF(),
                            input.readUTF(),
                            input.readUTF(),
                            input.readUTF()
                    );
            int count = input.readInt();
            if (count < 0 || count > MAX_ENTRIES) {
                throw new IOException("Invalid fuel entry count " + count);
            }

            List<FuelEntry> entries = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                String itemId = input.readUTF();
                int burnTime = input.readInt();
                if (itemId.isBlank() || burnTime <= 0) {
                    throw new IOException("Invalid fuel entry at index " + index);
                }
                entries.add(new FuelEntry(itemId, burnTime));
            }
            if (!input.readUTF().equals(manifestHash(entries))) {
                throw new IOException("Fuel manifest checksum mismatch");
            }
            return new CachedFuelList(dependencies, List.copyOf(entries));
        }

        private static String manifestHash(List<FuelEntry> entries) {
            MessageDigest digest = Digests.sha256();
            for (FuelEntry entry : entries) {
                byte[] item = entry.itemId().getBytes(StandardCharsets.UTF_8);
                digest.update(item);
                digest.update((byte) 0);
                int burnTime = entry.burnTime();
                digest.update((byte) (burnTime >>> 24));
                digest.update((byte) (burnTime >>> 16));
                digest.update((byte) (burnTime >>> 8));
                digest.update((byte) burnTime);
            }
            return HexFormat.of().formatHex(digest.digest());
        }
    }

    record FuelEntry(String itemId, int burnTime) {
    }

    record CachedFuelList(
            LoginStateFingerprint.FuelDependencies dependencies,
            List<FuelEntry> entries
    ) {
    }

    record LookupResult(CachedFuelList cached, String missReason) {
        private static LookupResult hit(CachedFuelList cached) {
            return new LookupResult(cached, null);
        }

        private static LookupResult miss(String reason) {
            return new LookupResult(null, reason);
        }

        boolean hit() {
            return cached != null;
        }
    }
}
