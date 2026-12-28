package dev.hoyin1600p.vhaccelerator.storagefix;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.datafixers.util.Either;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PendingWriteIsolationTest {
    @BeforeAll
    static void initConstants() {
        SharedConstants.tryDetectVersion();
    }

    @Test
    void baselineReproducesCmeAndTruncatedChunkWhileIsolationEliminatesBoth(@TempDir Path tempDir)
            throws Exception {
        ChunkPos pos = new ChunkPos(26, 3);
        int currentVersion = SharedConstants.getCurrentVersion().getWorldVersion();
        ChunkStorage storage = new ChunkStorage(tempDir, DataFixers.getDataFixer(), false);

        try {
            // Baseline (no copy): reproduces shared identity, CME during NbtIo.write,
            // and truncated .mca payload causing EOFException on reload.
            CountDownLatch writerEntered = new CountDownLatch(1);
            CountDownLatch mutatorDone = new CountDownLatch(1);
            CompoundTag baselineTag = createChunkTagWithLatch(currentVersion, writerEntered, mutatorDone);

            Map<ChunkPos, Object> pending = new LinkedHashMap<>();
            pending.put(pos, new Object());
            Supplier<Either<CompoundTag, Exception>> rawSupplier = () -> Either.left(baselineTag);

            Either<CompoundTag, Exception> rawResult = rawSupplier.get();
            CompoundTag readerTag = rawResult.map(t -> t, e -> null);
            assertSame(baselineTag, readerTag, "vanilla loadAsync returns the exact pending CompoundTag");

            Path mcaPath = tempDir.resolve("r.0.0.mca");
            RegionFile baselineRegion = new RegionFile(mcaPath, tempDir, false);
            AtomicReference<Throwable> writerFailure = new AtomicReference<>();
            ExecutorService io = Executors.newSingleThreadExecutor();
            try {
                Future<?> writeFuture = io.submit(() -> {
                    try (DataOutputStream out = baselineRegion.getChunkDataOutputStream(pos)) {
                        NbtIo.write(baselineTag, out);
                    } catch (Throwable failure) {
                        writerFailure.set(failure);
                    }
                });
                assertTrue(writerEntered.await(5, TimeUnit.SECONDS), "writer did not start");
                ResourceKey<Level> overworld = fakeDimensionKey("minecraft:dimension", "minecraft:overworld");
                storage.upgradeChunkTag(overworld, () -> null, readerTag, Optional.empty());
                mutatorDone.countDown();
                writeFuture.get(5, TimeUnit.SECONDS);
            } finally {
                io.shutdownNow();
                baselineRegion.close();
            }

            assertInstanceOf(
                    ConcurrentModificationException.class,
                    writerFailure.get(),
                    "baseline must reproduce CME when upgradeChunkTag mutates during NbtIo.write"
            );

            try (RegionFile reopened = new RegionFile(mcaPath, tempDir, false);
                 DataInputStream in = reopened.getChunkDataInputStream(pos)) {
                assertNotNull(in, "vanilla ChunkBuffer.close() committed the truncated payload");
                net.minecraft.ReportedException reported =
                        assertThrows(net.minecraft.ReportedException.class, () -> NbtIo.read(in));
                assertInstanceOf(EOFException.class, reported.getCause());
            }

            // Fixed (with PendingWriteIsolation): separate deep copy, zero CME, valid .mca reload.
            CountDownLatch fixedWriterEntered = new CountDownLatch(1);
            CountDownLatch fixedMutatorDone = new CountDownLatch(1);
            CompoundTag fixedSourceTag = createChunkTagWithLatch(currentVersion, fixedWriterEntered, fixedMutatorDone);

            Map<ChunkPos, Object> fixedPending = new LinkedHashMap<>();
            fixedPending.put(pos, new Object());
            Supplier<Either<CompoundTag, Exception>> isolatedSupplier =
                    PendingWriteIsolation.wrap(fixedPending, pos, () -> Either.left(fixedSourceTag));

            Either<CompoundTag, Exception> isolatedResult = isolatedSupplier.get();
            CompoundTag isolatedTag = isolatedResult.map(t -> t, e -> null);
            assertNotNull(isolatedTag);
            assertNotSame(fixedSourceTag, isolatedTag, "isolated read must return a distinct CompoundTag");

            Path fixedMcaPath = tempDir.resolve("r.0.1.mca");
            ChunkPos fixedPos = new ChunkPos(26, 33);
            RegionFile fixedRegion = new RegionFile(fixedMcaPath, tempDir, false);
            AtomicReference<Throwable> fixedFailure = new AtomicReference<>();
            ExecutorService fixedIo = Executors.newSingleThreadExecutor();
            try {
                Future<?> writeFuture = fixedIo.submit(() -> {
                    try (DataOutputStream out = fixedRegion.getChunkDataOutputStream(fixedPos)) {
                        NbtIo.write(fixedSourceTag, out);
                    } catch (Throwable failure) {
                        fixedFailure.set(failure);
                    }
                });
                assertTrue(fixedWriterEntered.await(5, TimeUnit.SECONDS), "fixed writer did not start");
                ResourceKey<Level> overworld = fakeDimensionKey("minecraft:dimension", "minecraft:overworld");
                storage.upgradeChunkTag(overworld, () -> null, isolatedTag, Optional.empty());
                fixedMutatorDone.countDown();
                writeFuture.get(5, TimeUnit.SECONDS);
            } finally {
                fixedIo.shutdownNow();
                fixedRegion.close();
            }

            assertNull(fixedFailure.get(), "isolated pending read must not cause CME");
            try (RegionFile reopened = new RegionFile(fixedMcaPath, tempDir, false);
                 DataInputStream in = reopened.getChunkDataInputStream(fixedPos)) {
                assertNotNull(in);
                CompoundTag reloaded = NbtIo.read(in);
                assertEquals("full", reloaded.getString("Status"));
                assertEquals(currentVersion, reloaded.getInt("DataVersion"));
            }
        } finally {
            storage.close();
        }
    }

    @Test
    void deepCopyIsolatesNestedCompoundsListsAndArraysInBothDirections() {
        ChunkPos pos = new ChunkPos(1, 2);
        CompoundTag source = new CompoundTag();
        source.putString("Status", "full");

        CompoundTag forgeData = new CompoundTag();
        forgeData.putInt("value", 42);
        source.put("ForgeData", forgeData);

        ListTag items = new ListTag();
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:diamond");
        items.add(item);
        source.put("Items", items);

        byte[] bytes = new byte[] {1, 2, 3};
        int[] ints = new int[] {10, 20, 30};
        long[] longs = new long[] {100L, 200L, 300L};
        source.put("Bytes", new ByteArrayTag(bytes));
        source.put("Ints", new IntArrayTag(ints));
        source.put("Longs", new LongArrayTag(longs));

        Map<ChunkPos, Object> pending = new HashMap<>();
        pending.put(pos, new Object());
        CompoundTag copy1 = PendingWriteIsolation.wrap(pending, pos, () -> Either.left(source))
                .get().map(t -> t, e -> null);
        CompoundTag copy2 = PendingWriteIsolation.wrap(pending, pos, () -> Either.left(source))
                .get().map(t -> t, e -> null);

        assertNotSame(source, copy1);
        assertNotSame(source, copy2);
        assertNotSame(copy1, copy2);

        // Mutate reader copy in every nested structure.
        copy1.getCompound("ForgeData").putInt("value", 999);
        copy1.getList("Items", Tag.TAG_COMPOUND).getCompound(0).putString("id", "minecraft:dirt");
        copy1.getByteArray("Bytes")[0] = 99;
        copy1.getIntArray("Ints")[0] = 999;
        copy1.getLongArray("Longs")[0] = 999L;

        // Mutate source in opposite direction.
        source.getCompound("ForgeData").putInt("extra", 7);
        source.getByteArray("Bytes")[1] = 88;
        source.getIntArray("Ints")[1] = 888;
        source.getLongArray("Longs")[1] = 888L;

        assertEquals(42, copy2.getCompound("ForgeData").getInt("value"));
        assertFalse(copy2.getCompound("ForgeData").contains("extra"));
        assertEquals("minecraft:diamond", copy2.getList("Items", Tag.TAG_COMPOUND).getCompound(0).getString("id"));
        assertArrayEquals(new byte[] {1, 2, 3}, copy2.getByteArray("Bytes"));
        assertArrayEquals(new int[] {10, 20, 30}, copy2.getIntArray("Ints"));
        assertArrayEquals(new long[] {100L, 200L, 300L}, copy2.getLongArray("Longs"));
    }

    @Test
    void canaryStyleFastutilMapBackedTagIsIsolatedWithoutSilentKeyLoss() {
        Object2ObjectOpenHashMap<String, Tag> backing = new Object2ObjectOpenHashMap<>();
        backing.put("DataVersion", StringTag.valueOf("v"));
        backing.put("Status", StringTag.valueOf("full"));
        backing.put("sections", new ListTag());
        CompoundTag tag = newCompoundTagWithMap(backing);

        ChunkPos pos = new ChunkPos(4, 5);
        Map<ChunkPos, Object> pending = new HashMap<>();
        pending.put(pos, new Object());

        CompoundTag isolated = PendingWriteIsolation.wrap(pending, pos, () -> Either.left(tag))
                .get().map(t -> t, e -> null);
        assertNotSame(tag, isolated);
        isolated.put("__context", new CompoundTag());
        isolated.remove("__context");

        assertTrue(tag.contains("sections"));
        assertFalse(tag.contains("__context"));
        assertTrue(isolated.contains("sections"));
    }

    @Test
    void handlesPendingDeletionDiskMissDiskErrorAndCopyFailureSafely() throws Exception {
        ChunkPos pos = new ChunkPos(9, 10);
        Map<ChunkPos, Object> pending = new HashMap<>();

        // 1. Pending deletion marker (null tag inside Either.left): must not throw or hang.
        pending.put(pos, new Object());
        Either<CompoundTag, Exception> deletion = PendingWriteIsolation
                .wrap(pending, pos, () -> Either.left(null))
                .get();
        assertNull(deletion.map(t -> t, e -> null));

        // 2. Disk miss: zero copy calls, exact original instance returned.
        pending.clear();
        AtomicInteger copies = new AtomicInteger();
        CompoundTag diskTag = new CompoundTag() {
            @Override
            public CompoundTag copy() {
                copies.incrementAndGet();
                return super.copy();
            }
        };
        Either<CompoundTag, Exception> miss = PendingWriteIsolation
                .wrap(pending, pos, () -> Either.left(diskTag))
                .get();
        assertSame(diskTag, miss.map(t -> t, e -> null));
        assertEquals(0, copies.get());

        // 3. Disk read failure: preserved untouched.
        pending.put(pos, new Object());
        IOException readFailure = new IOException("boom");
        Either<CompoundTag, Exception> failed = PendingWriteIsolation
                .wrap(pending, pos, () -> Either.right(readFailure))
                .get();
        assertSame(readFailure, failed.right().orElseThrow());

        // 4. Copy failure: logs warning and returns original tag rather than hanging or Either.right.
        CompoundTag brokenCopy = new CompoundTag() {
            @Override
            public CompoundTag copy() {
                throw new IllegalStateException("copy exploded");
            }
        };
        Either<CompoundTag, Exception> fallback = PendingWriteIsolation
                .wrap(pending, pos, () -> Either.left(brokenCopy))
                .get();
        assertSame(brokenCopy, fallback.map(t -> t, e -> null));
        assertTrue(fallback.right().isEmpty());

        // 5. Null Either result: returned untouched.
        assertNull(PendingWriteIsolation.wrap(pending, pos, () -> null).get());
    }

    @Test
    void mailboxOrderingsArePreservedWithRealIOWorker(@TempDir Path tempDir) throws Exception {
        Constructor<IOWorker> ctor = IOWorker.class.getDeclaredConstructor(Path.class, boolean.class, String.class);
        ctor.setAccessible(true);
        IOWorker worker = ctor.newInstance(tempDir, false, "test");
        try {
            ChunkPos pos = new ChunkPos(2, 3);
            Method loadAsync = IOWorker.class.getDeclaredMethod("loadAsync", ChunkPos.class);
            loadAsync.setAccessible(true);

            // Missing chunk returns null.
            assertNull(worker.load(pos));

            // Store, coalesce, then load.
            CompoundTag first = new CompoundTag();
            first.putString("Status", "empty");
            CompoundTag second = new CompoundTag();
            second.putString("Status", "full");
            CompletableFuture<Void> store1 = worker.store(pos, first);
            CompletableFuture<Void> store2 = worker.store(pos, second);
            @SuppressWarnings("unchecked")
            CompletableFuture<CompoundTag> read = (CompletableFuture<CompoundTag>) loadAsync.invoke(worker, pos);
            assertEquals("full", read.get(5, TimeUnit.SECONDS).getString("Status"));
            store1.get(5, TimeUnit.SECONDS);
            store2.get(5, TimeUnit.SECONDS);

            // Drained store then load reads from disk.
            worker.synchronize(true).get(5, TimeUnit.SECONDS);
            assertEquals("full", worker.load(pos).getString("Status"));

            // Pending deletion overrides valid chunk on disk.
            CompletableFuture<Void> delete = worker.store(pos, null);
            assertNull(worker.load(pos));
            delete.get(5, TimeUnit.SECONDS);
            worker.synchronize(true).get(5, TimeUnit.SECONDS);
            assertNull(worker.load(pos));
        } finally {
            worker.close();
        }
    }

    private static CompoundTag createChunkTagWithLatch(
            int dataVersion,
            CountDownLatch writerEntered,
            CountDownLatch mutatorDone
    ) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("DataVersion", dataVersion);
        tag.putString("Status", "full");
        for (int i = 0; i < 8; i++) {
            tag.putInt("k" + i, i);
        }
        // Latch triggers inside the nested tag write while the root HashMap iterator is active.
        CompoundTag latchTag = new CompoundTag() {
            @Override
            public void write(DataOutput out) throws IOException {
                writerEntered.countDown();
                try {
                    if (!mutatorDone.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("timed out waiting for mutator");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted", e);
                }
                super.write(out);
            }
        };
        tag.put("latch", latchTag);
        return tag;
    }

    @SuppressWarnings("unchecked")
    private static ResourceKey<Level> fakeDimensionKey(String registryName, String location) {
        try {
            Constructor<ResourceKey> ctor = ResourceKey.class.getDeclaredConstructor(
                    ResourceLocation.class,
                    ResourceLocation.class
            );
            ctor.setAccessible(true);
            return ctor.newInstance(
                    ResourceLocation.tryParse(registryName),
                    ResourceLocation.tryParse(location)
            );
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to construct ResourceKey without Registry bootstrap", e);
        }
    }

    private static CompoundTag newCompoundTagWithMap(Map<String, Tag> map) {
        try {
            Constructor<CompoundTag> ctor = CompoundTag.class.getDeclaredConstructor(Map.class);
            ctor.setAccessible(true);
            return ctor.newInstance(map);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to construct CompoundTag with custom map", e);
        }
    }
}
