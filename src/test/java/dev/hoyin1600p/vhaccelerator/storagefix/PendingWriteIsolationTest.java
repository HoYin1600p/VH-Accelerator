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
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import net.minecraft.ReportedException;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectToTag;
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
        ResourceKey<Level> overworld = fakeDimensionKey("minecraft:dimension", "minecraft:overworld");

        try {
            // Baseline (unmodified shared tag): reproduces CME during NbtIo.write and
            // truncated .mca payload causing ReportedException(EOFException) on reload.
            CountDownLatch writerEntered = new CountDownLatch(1);
            CountDownLatch mutatorDone = new CountDownLatch(1);
            CompoundTag baselineTag = createChunkTagWithLatch(currentVersion, writerEntered, mutatorDone);

            Path baselineMca = tempDir.resolve("r.0.0.mca");
            AtomicReference<Throwable> writerFailure = new AtomicReference<>();
            try (RegionFile baselineRegion = new RegionFile(baselineMca, tempDir, false)) {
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
                    storage.upgradeChunkTag(overworld, () -> null, baselineTag, Optional.empty());
                    mutatorDone.countDown();
                    writeFuture.get(5, TimeUnit.SECONDS);
                } finally {
                    io.shutdownNow();
                }
            }

            assertInstanceOf(
                    ConcurrentModificationException.class,
                    writerFailure.get(),
                    "baseline must reproduce CME when upgradeChunkTag mutates during NbtIo.write"
            );
            try (RegionFile reopened = new RegionFile(baselineMca, tempDir, false);
                 DataInputStream in = reopened.getChunkDataInputStream(pos)) {
                assertNotNull(in, "vanilla ChunkBuffer.close() committed the truncated payload");
                ReportedException reported = assertThrows(ReportedException.class, () -> NbtIo.read(in));
                assertInstanceOf(EOFException.class, reported.getCause());
            }

            // Fixed (with PendingWriteIsolation): consistent ChunkPos (26, 3), separate deep copy,
            // zero CME, and valid .mca reload.
            CountDownLatch fixedWriterEntered = new CountDownLatch(1);
            CountDownLatch fixedMutatorDone = new CountDownLatch(1);
            CompoundTag fixedSourceTag = createChunkTagWithLatch(currentVersion, fixedWriterEntered, fixedMutatorDone);

            Map<ChunkPos, Object> fixedPending = new LinkedHashMap<>();
            fixedPending.put(pos, new Object());
            CompoundTag isolatedTag = PendingWriteIsolation.submitIsolatedLoad(
                    new Object(),
                    fixedPending,
                    pos,
                    () -> Either.left(fixedSourceTag),
                    supplier -> CompletableFuture.completedFuture(supplier.get().map(t -> t, e -> null))
            ).get(5, TimeUnit.SECONDS);

            assertNotNull(isolatedTag);
            assertNotSame(fixedSourceTag, isolatedTag, "isolated read must return a distinct CompoundTag");

            Path fixedMca = tempDir.resolve("r.0.0.fixed.mca");
            AtomicReference<Throwable> fixedFailure = new AtomicReference<>();
            try (RegionFile fixedRegion = new RegionFile(fixedMca, tempDir, false)) {
                ExecutorService fixedIo = Executors.newSingleThreadExecutor();
                try {
                    Future<?> writeFuture = fixedIo.submit(() -> {
                        try (DataOutputStream out = fixedRegion.getChunkDataOutputStream(pos)) {
                            NbtIo.write(fixedSourceTag, out);
                        } catch (Throwable failure) {
                            fixedFailure.set(failure);
                        }
                    });
                    assertTrue(fixedWriterEntered.await(5, TimeUnit.SECONDS), "fixed writer did not start");
                    storage.upgradeChunkTag(overworld, () -> null, isolatedTag, Optional.empty());
                    fixedMutatorDone.countDown();
                    writeFuture.get(5, TimeUnit.SECONDS);
                } finally {
                    fixedIo.shutdownNow();
                }
            }

            assertNull(fixedFailure.get(), "isolated pending read must not cause CME");
            try (RegionFile reopened = new RegionFile(fixedMca, tempDir, false);
                 DataInputStream in = reopened.getChunkDataInputStream(pos)) {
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
    void realIOWorkerMailboxProvesPendingHitIsolationAndDeferredLookup(@TempDir Path tempDir) throws Exception {
        Constructor<IOWorker> ctor = IOWorker.class.getDeclaredConstructor(Path.class, boolean.class, String.class);
        ctor.setAccessible(true);
        IOWorker worker = ctor.newInstance(tempDir, false, "test");
        try {
            Method submitTask = IOWorker.class.getDeclaredMethod("submitTask", Supplier.class);
            submitTask.setAccessible(true);
            Method loadAsync = IOWorker.class.getDeclaredMethod("loadAsync", ChunkPos.class);
            loadAsync.setAccessible(true);
            Field pendingWritesField = IOWorker.class.getDeclaredField("pendingWrites");
            pendingWritesField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<ChunkPos, ?> realPendingWrites = (Map<ChunkPos, ?>) pendingWritesField.get(worker);

            ChunkPos pos = new ChunkPos(26, 3);
            CompoundTag queuedFirst = new CompoundTag();
            queuedFirst.putString("Status", "empty");
            CompoundTag queuedLatest = new CompoundTag();
            queuedLatest.putString("Status", "full");

            // Hold the mailbox thread so store + coalesce + loadAsync all hit pendingWrites.
            CountDownLatch mailboxHeld = new CountDownLatch(1);
            CountDownLatch releaseMailbox = new CountDownLatch(1);
            CompletableFuture<Void> barrier = invokeSubmitTask(submitTask, worker, () -> {
                mailboxHeld.countDown();
                awaitQuietly(releaseMailbox);
                return Either.left(null);
            });
            assertTrue(mailboxHeld.await(5, TimeUnit.SECONDS));

            CompletableFuture<Void> store1 = worker.store(pos, queuedFirst);
            CompletableFuture<Void> store2 = worker.store(pos, queuedLatest);
            @SuppressWarnings("unchecked")
            CompletableFuture<CompoundTag> vanillaRead =
                    (CompletableFuture<CompoundTag>) loadAsync.invoke(worker, pos);
            CompletableFuture<CompoundTag> isolatedRead = PendingWriteIsolation.submitIsolatedLoad(
                    worker,
                    realPendingWrites,
                    pos,
                    () -> {
                        // Look up real pending entry inside supplier execution, mirroring IOWorker.loadAsync.
                        Object entry = realPendingWrites.get(pos);
                        if (entry == null) {
                            return Either.left(null);
                        }
                        return Either.left(readPendingEntryData(entry));
                    },
                    task -> invokeSubmitTask(submitTask, worker, task)
            );

            // Release mailbox: vanilla returns the exact shared instance, isolated returns a deep copy.
            releaseMailbox.countDown();
            barrier.get(5, TimeUnit.SECONDS);
            assertSame(queuedLatest, vanillaRead.get(5, TimeUnit.SECONDS), "unwoven IOWorker shares live tag");
            CompoundTag isolatedTag = isolatedRead.get(5, TimeUnit.SECONDS);
            assertNotNull(isolatedTag);
            assertNotSame(queuedLatest, isolatedTag);
            assertEquals("full", isolatedTag.getString("Status"));
            store1.get(5, TimeUnit.SECONDS);
            store2.get(5, TimeUnit.SECONDS);

            // The pending lookup must run when the supplier executes, not when it is wrapped.
            Map<ChunkPos, Object> deferredMap = new HashMap<>();
            ChunkPos deferredPos = new ChunkPos(8, 9);
            CompoundTag deferredSource = new CompoundTag();
            deferredSource.putString("Status", "late-hit");
            AtomicReference<Supplier<Either<CompoundTag, Exception>>> captured = new AtomicReference<>();
            CompletableFuture<CompoundTag> deferredFuture = PendingWriteIsolation.submitIsolatedLoad(
                    worker,
                    deferredMap,
                    deferredPos,
                    () -> Either.left(deferredSource),
                    task -> {
                        captured.set(task);
                        return new CompletableFuture<>();
                    }
            );
            assertNotNull(captured.get());
            deferredMap.put(deferredPos, new Object());
            CompoundTag deferredResult = captured.get().get().map(t -> t, e -> null);
            assertNotSame(deferredSource, deferredResult, "pending lookup must run inside supplier");
            assertEquals("late-hit", deferredResult.getString("Status"));
            assertFalse(deferredFuture.isDone());

            // Verify drained store reads from disk and pending deletion returns null without hanging.
            worker.synchronize(true).get(5, TimeUnit.SECONDS);
            assertEquals("full", worker.load(pos).getString("Status"));

            CountDownLatch delHeld = new CountDownLatch(1);
            CountDownLatch delRelease = new CountDownLatch(1);
            CompletableFuture<Void> delBarrier = invokeSubmitTask(submitTask, worker, () -> {
                delHeld.countDown();
                awaitQuietly(delRelease);
                return Either.left(null);
            });
            assertTrue(delHeld.await(5, TimeUnit.SECONDS));
            CompletableFuture<Void> deleteStore = worker.store(pos, null);
            CompletableFuture<CompoundTag> deleteRead = PendingWriteIsolation.submitIsolatedLoad(
                    worker,
                    realPendingWrites,
                    pos,
                    () -> {
                        Object entry = realPendingWrites.get(pos);
                        return Either.left(entry == null ? null : readPendingEntryData(entry));
                    },
                    task -> invokeSubmitTask(submitTask, worker, task)
            );
            delRelease.countDown();
            delBarrier.get(5, TimeUnit.SECONDS);
            assertNull(deleteRead.get(5, TimeUnit.SECONDS));
            deleteStore.get(5, TimeUnit.SECONDS);
            worker.synchronize(true).get(5, TimeUnit.SECONDS);
            assertNull(worker.load(pos));
        } finally {
            worker.close();
        }
    }

    @Test
    void deepCopyIsolatesSourceAndBothCopiesBidirectionally() {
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

        source.put("Bytes", new ByteArrayTag(new byte[] {1, 2, 3}));
        source.put("Ints", new IntArrayTag(new int[] {10, 20, 30}));
        source.put("Longs", new LongArrayTag(new long[] {100L, 200L, 300L}));

        Map<ChunkPos, Object> pending = new HashMap<>();
        pending.put(pos, new Object());
        CompoundTag copy1 = readViaIsolation(new Object(), pending, pos, source);
        CompoundTag copy2 = readViaIsolation(new Object(), pending, pos, source);

        assertNotSame(source, copy1);
        assertNotSame(source, copy2);
        assertNotSame(copy1, copy2);

        // Mutate copy1 in every nested structure.
        copy1.getCompound("ForgeData").putInt("value", 999);
        copy1.getList("Items", Tag.TAG_COMPOUND).getCompound(0).putString("id", "minecraft:dirt");
        copy1.getByteArray("Bytes")[0] = 99;
        copy1.getIntArray("Ints")[0] = 999;
        copy1.getLongArray("Longs")[0] = 999L;

        // Mutate source in opposite direction.
        source.getCompound("ForgeData").putInt("extra", 7);
        source.getList("Items", Tag.TAG_COMPOUND).getCompound(0).putString("id", "minecraft:stone");
        source.getByteArray("Bytes")[1] = 88;
        source.getIntArray("Ints")[1] = 888;
        source.getLongArray("Longs")[1] = 888L;

        // Assert source independently.
        assertEquals(42, source.getCompound("ForgeData").getInt("value"));
        assertEquals(7, source.getCompound("ForgeData").getInt("extra"));
        assertEquals("minecraft:stone", source.getList("Items", Tag.TAG_COMPOUND).getCompound(0).getString("id"));
        assertArrayEquals(new byte[] {1, 88, 3}, source.getByteArray("Bytes"));
        assertArrayEquals(new int[] {10, 888, 30}, source.getIntArray("Ints"));
        assertArrayEquals(new long[] {100L, 888L, 300L}, source.getLongArray("Longs"));

        // Assert copy1 independently.
        assertEquals(999, copy1.getCompound("ForgeData").getInt("value"));
        assertFalse(copy1.getCompound("ForgeData").contains("extra"));
        assertEquals("minecraft:dirt", copy1.getList("Items", Tag.TAG_COMPOUND).getCompound(0).getString("id"));
        assertArrayEquals(new byte[] {99, 2, 3}, copy1.getByteArray("Bytes"));
        assertArrayEquals(new int[] {999, 20, 30}, copy1.getIntArray("Ints"));
        assertArrayEquals(new long[] {999L, 200L, 300L}, copy1.getLongArray("Longs"));

        // Assert copy2 stayed completely untouched.
        assertEquals(42, copy2.getCompound("ForgeData").getInt("value"));
        assertFalse(copy2.getCompound("ForgeData").contains("extra"));
        assertEquals("minecraft:diamond", copy2.getList("Items", Tag.TAG_COMPOUND).getCompound(0).getString("id"));
        assertArrayEquals(new byte[] {1, 2, 3}, copy2.getByteArray("Bytes"));
        assertArrayEquals(new int[] {10, 20, 30}, copy2.getIntArray("Ints"));
        assertArrayEquals(new long[] {100L, 200L, 300L}, copy2.getLongArray("Longs"));
    }

    @Test
    void canaryStyleFastutilMapSurvivesConcurrentSerializationAndMutation(@TempDir Path tempDir) throws Exception {
        int currentVersion = SharedConstants.getCurrentVersion().getWorldVersion();
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch mutatorDone = new CountDownLatch(1);
        Object2ObjectOpenHashMap<String, Tag> backing = new Object2ObjectOpenHashMap<>();
        backing.put("DataVersion", IntTag.valueOf(currentVersion));
        backing.put("Status", StringTag.valueOf("full"));
        backing.put("sections", new ListTag());
        for (int i = 0; i < 8; i++) {
            backing.put("k" + i, IntTag.valueOf(i));
        }
        backing.put("latch", latchTag(writerEntered, mutatorDone));
        CompoundTag source = newCompoundTagWithMap(backing);
        // Build independent full expected tag before concurrent serialization.
        CompoundTag expected = new CompoundTag();
        expected.putInt("DataVersion", currentVersion);
        expected.putString("Status", "full");
        expected.put("sections", new ListTag());
        for (int i = 0; i < 8; i++) {
            expected.putInt("k" + i, i);
        }
        expected.put("latch", new CompoundTag());

        ChunkPos pos = new ChunkPos(4, 5);
        Map<ChunkPos, Object> pending = new HashMap<>();
        pending.put(pos, new Object());
        CompoundTag isolated = readViaIsolation(new Object(), pending, pos, source);
        assertNotSame(source, isolated);

        Path mca = tempDir.resolve("r.0.0.mca");
        ChunkStorage storage = new ChunkStorage(tempDir, DataFixers.getDataFixer(), false);
        ResourceKey<Level> overworld = fakeDimensionKey("minecraft:dimension", "minecraft:overworld");
        AtomicReference<Throwable> writeError = new AtomicReference<>();
        try (RegionFile region = new RegionFile(mca, tempDir, false)) {
            ExecutorService io = Executors.newSingleThreadExecutor();
            try {
                Future<?> f = io.submit(() -> {
                    try (DataOutputStream out = region.getChunkDataOutputStream(pos)) {
                        NbtIo.write(source, out);
                    } catch (Throwable t) {
                        writeError.set(t);
                    }
                });
                assertTrue(writerEntered.await(5, TimeUnit.SECONDS));
                storage.upgradeChunkTag(overworld, () -> null, isolated, Optional.empty());
                mutatorDone.countDown();
                f.get(5, TimeUnit.SECONDS);
            } finally {
                io.shutdownNow();
            }
        } finally {
            storage.close();
        }
        assertNull(writeError.get());
        try (RegionFile reopened = new RegionFile(mca, tempDir, false);
             DataInputStream in = reopened.getChunkDataInputStream(pos)) {
            assertNotNull(in);
            CompoundTag reloaded = NbtIo.read(in);
            assertEquals(expected.getAllKeys(), reloaded.getAllKeys(), "all root keys must survive");
            assertEquals(expected, reloaded, "reloaded payload must match expected tag exactly");
        }
    }

    @Test
    void tier2RoundTripFallbackAndTier3ReleaseSignalWorkForIoExceptionAndError(@TempDir Path tempDir)
            throws Exception {
        int currentVersion = SharedConstants.getCurrentVersion().getWorldVersion();
        ChunkPos pos = new ChunkPos(11, 12);
        Object workerKey = new Object();
        Map<ChunkPos, Object> pending = new HashMap<>();
        pending.put(pos, new Object());

        // Tier 2: copy() throws, write() works -> NBT round-trip returns an independent copy with zero CME.
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch mutatorDone = new CountDownLatch(1);
        CompoundTag brokenCopyTag = new CompoundTag() {
            @Override
            public CompoundTag copy() {
                throw new IllegalStateException("copy exploded");
            }
        };
        brokenCopyTag.putInt("DataVersion", currentVersion);
        brokenCopyTag.putString("Status", "full");
        brokenCopyTag.put("nested", StringTag.valueOf("safe"));
        CompoundTag tier2Copy = PendingWriteIsolation.submitIsolatedLoad(
                workerKey,
                pending,
                pos,
                () -> Either.left(brokenCopyTag),
                task -> CompletableFuture.completedFuture(task.get().map(t -> t, e -> null))
        ).get(5, TimeUnit.SECONDS);
        assertNotNull(tier2Copy);
        assertNotSame(brokenCopyTag, tier2Copy);
        assertEquals("full", tier2Copy.getString("Status"));
        assertEquals("safe", tier2Copy.getString("nested"));

        // Verify tier 2 copy can be concurrently mutated by upgradeChunkTag while source writes.
        brokenCopyTag.put("latch", latchTag(writerEntered, mutatorDone));
        Path mca = tempDir.resolve("r.0.0.tier2.mca");
        ChunkStorage storage = new ChunkStorage(tempDir, DataFixers.getDataFixer(), false);
        ResourceKey<Level> overworld = fakeDimensionKey("minecraft:dimension", "minecraft:overworld");
        AtomicReference<Throwable> writeError = new AtomicReference<>();
        try (RegionFile region = new RegionFile(mca, tempDir, false)) {
            ExecutorService io = Executors.newSingleThreadExecutor();
            try {
                Future<?> f = io.submit(() -> {
                    try (DataOutputStream out = region.getChunkDataOutputStream(pos)) {
                        NbtIo.write(brokenCopyTag, out);
                    } catch (Throwable t) {
                        writeError.set(t);
                    }
                });
                assertTrue(writerEntered.await(5, TimeUnit.SECONDS));
                storage.upgradeChunkTag(overworld, () -> null, tier2Copy, Optional.empty());
                mutatorDone.countDown();
                f.get(5, TimeUnit.SECONDS);
            } finally {
                io.shutdownNow();
            }
        } finally {
            storage.close();
        }
        assertNull(writeError.get());

        // Tier 3 with IOException AND with AssertionError (which Forge's runStore does not catch):
        // exercise the shared production runStoreWithRelease wrapper on a held background writer thread.
        ExecutorService writerPool = Executors.newSingleThreadExecutor();
        try {
            for (boolean throwError : new boolean[] {false, true}) {
                ChunkPos t3Pos = new ChunkPos(throwError ? 13 : 12, 12);
                pending.put(t3Pos, new Object());
                CompoundTag uncopyableTag = new CompoundTag() {
                    @Override
                    public CompoundTag copy() {
                        throw new IllegalStateException("copy exploded");
                    }

                    @Override
                    public void write(DataOutput out) throws IOException {
                        if (throwError) {
                            throw new AssertionError("fatal write error");
                        }
                        throw new IOException("io write failure");
                    }
                };
                uncopyableTag.putString("Status", "deferred");
                CompletableFuture<CompoundTag> deferredRead = PendingWriteIsolation.submitIsolatedLoad(
                        workerKey,
                        pending,
                        t3Pos,
                        () -> Either.left(uncopyableTag),
                        task -> CompletableFuture.completedFuture(task.get().map(t -> t, e -> {
                            throw new AssertionError("must not turn into Either.right", e);
                        }))
                );
                assertFalse(deferredRead.isDone(), "tier-3 read must wait for runStoreWithRelease");
                assertTrue(PendingWriteIsolation.hasPendingWaiters(workerKey));

                CountDownLatch t3WriterEntered = new CountDownLatch(1);
                CountDownLatch allowWriterExit = new CountDownLatch(1);
                CompletableFuture<Void> storeResult = new CompletableFuture<>();
                // Snapshot synchronize() before the failing write runs so an incomplete Error hangs syncFuture.
                CompletableFuture<Void> syncFuture = CompletableFuture.allOf(storeResult);
                Future<?> storeTask = writerPool.submit(() -> {
                    PendingWriteIsolation.runStoreWithRelease(workerKey, t3Pos, storeResult, () -> {
                        t3WriterEntered.countDown();
                        try {
                            assertTrue(allowWriterExit.await(5, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IOException("interrupted", e);
                        }
                        uncopyableTag.write(null);
                    });
                    return null;
                });

                assertTrue(t3WriterEntered.await(5, TimeUnit.SECONDS));
                assertFalse(deferredRead.isDone(), "read must remain deferred while writer is still active");
                allowWriterExit.countDown();

                Class<? extends Throwable> expectedType = throwError ? AssertionError.class : IOException.class;
                java.util.concurrent.ExecutionException ex = assertThrows(
                        java.util.concurrent.ExecutionException.class,
                        () -> storeTask.get(5, TimeUnit.SECONDS)
                );
                assertInstanceOf(expectedType, ex.getCause());
                if (throwError) {
                    assertTrue(storeResult.isCompletedExceptionally(),
                            "Error must complete PendingStore.result exceptionally so synchronize() cannot hang");
                    assertSame(ex.getCause(), storeResult.handle((v, f) -> f).get(5, TimeUnit.SECONDS));
                    Throwable syncFailure = syncFuture.handle((v, f) -> f).get(5, TimeUnit.SECONDS);
                    assertNotNull(syncFailure);
                    Throwable syncCause = syncFailure instanceof java.util.concurrent.CompletionException
                            ? syncFailure.getCause()
                            : syncFailure;
                    assertSame(ex.getCause(), syncCause);
                } else {
                    assertFalse(storeResult.isDone(),
                            "IOException remains owned by IOWorker.runStore's catch (Exception) block");
                }
                assertSame(uncopyableTag, deferredRead.get(5, TimeUnit.SECONDS));
                assertFalse(PendingWriteIsolation.hasPendingWaiters(workerKey));
            }

            // Direct releaseAllForWorker check (IOWorker.close() injection site is verified by ASM test).
            ChunkPos closePos = new ChunkPos(14, 12);
            pending.put(closePos, new Object());
            CompoundTag closeTag = new CompoundTag() {
                @Override
                public CompoundTag copy() {
                    throw new IllegalStateException("copy exploded");
                }

                @Override
                public void write(DataOutput out) throws IOException {
                    throw new IOException("write exploded");
                }
            };
            closeTag.putString("Status", "close-release");
            CompletableFuture<CompoundTag> closeWait = PendingWriteIsolation.submitIsolatedLoad(
                    workerKey,
                    pending,
                    closePos,
                    () -> Either.left(closeTag),
                    task -> CompletableFuture.completedFuture(task.get().map(t -> t, e -> null))
            );
            assertFalse(closeWait.isDone());
            assertTrue(PendingWriteIsolation.hasPendingWaiters(workerKey));

            PendingWriteIsolation.releaseAllForWorker(workerKey);
            assertSame(closeTag, closeWait.get(5, TimeUnit.SECONDS));
            assertFalse(PendingWriteIsolation.hasPendingWaiters(workerKey));

            // Fatal JVM error (OutOfMemoryError) during copy() must skip the allocating NBT round-trip
            // and defer publication until runStoreWithRelease finishes.
            ChunkPos oomPos = new ChunkPos(15, 12);
            pending.put(oomPos, new Object());
            AtomicInteger oomWriteCalls = new AtomicInteger();
            CompoundTag oomTag = new CompoundTag() {
                @Override
                public CompoundTag copy() {
                    throw new OutOfMemoryError("simulated oom");
                }

                @Override
                public void write(DataOutput out) {
                    oomWriteCalls.incrementAndGet();
                }
            };
            oomTag.putString("Status", "oom-deferred");
            CompletableFuture<CompoundTag> oomRead = PendingWriteIsolation.submitIsolatedLoad(
                    workerKey,
                    pending,
                    oomPos,
                    () -> Either.left(oomTag),
                    task -> CompletableFuture.completedFuture(task.get().map(t -> t, e -> null))
            );
            assertEquals(0, oomWriteCalls.get(), "OutOfMemoryError must skip allocating NBT round-trip");
            assertFalse(oomRead.isDone(), "fatal copy error must still defer publication until writer finishes");
            assertTrue(PendingWriteIsolation.hasPendingWaiters(workerKey));

            PendingWriteIsolation.runStoreWithRelease(workerKey, oomPos, new CompletableFuture<>(), () -> { });
            assertSame(oomTag, oomRead.get(5, TimeUnit.SECONDS));
            assertFalse(PendingWriteIsolation.hasPendingWaiters(workerKey));
        } finally {
            writerPool.shutdownNow();
        }
    }

    @Test
    void submitIsolatedLoadPreservesDirectCancellationAndRawFailure() {
        Object workerKey = new Object();
        ChunkPos pos = new ChunkPos(15, 16);
        Map<ChunkPos, Object> pending = new HashMap<>();

        CancellationException diagCancel = new CancellationException("diag-cancel");
        CompletableFuture<CompoundTag> cancelledSource = new CompletableFuture<>();
        cancelledSource.completeExceptionally(diagCancel);
        CompletableFuture<CompoundTag> cancelledOut = PendingWriteIsolation.submitIsolatedLoad(
                workerKey,
                pending,
                pos,
                () -> Either.left(null),
                task -> cancelledSource
        );
        assertTrue(cancelledOut.isCancelled(), "direct cancellation must stay cancelled");
        assertSame(diagCancel, cancelledOut.handle((tag, failure) -> failure).join());
        assertSame(diagCancel, assertThrows(CancellationException.class, cancelledOut::join));

        IOException rawIo = new IOException("disk-boom");
        CompletableFuture<CompoundTag> failedSource = new CompletableFuture<>();
        failedSource.completeExceptionally(rawIo);
        CompletableFuture<CompoundTag> failedOut = PendingWriteIsolation.submitIsolatedLoad(
                workerKey,
                pending,
                pos,
                () -> Either.left(null),
                task -> failedSource
        );
        assertSame(rawIo, failedOut.handle((tag, failure) -> failure).join());
    }

    @Test
    void handlesDeletionMarkerDiskMissDiskErrorAndNullResultSafely() {
        ChunkPos pos = new ChunkPos(9, 10);
        Object workerKey = new Object();
        Map<ChunkPos, Object> pending = new HashMap<>();

        // 1. Pending deletion marker: right branch must be empty, left value must be null.
        pending.put(pos, new Object());
        Either<CompoundTag, Exception> deletion = PendingWriteIsolation.isolatePendingResult(
                Either.left(null),
                workerKey,
                pos,
                new AtomicReference<>()
        );
        assertTrue(deletion.right().isEmpty(), "deletion marker must never produce Either.right");
        assertNull(deletion.map(t -> t, e -> {
            throw new AssertionError("unexpected error branch", e);
        }));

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
        CompoundTag miss = PendingWriteIsolation.submitIsolatedLoad(
                workerKey,
                pending,
                pos,
                () -> Either.left(diskTag),
                task -> CompletableFuture.completedFuture(task.get().map(t -> t, e -> null))
        ).join();
        assertSame(diskTag, miss);
        assertEquals(0, copies.get());

        // 3. Disk read failure preserved untouched.
        pending.put(pos, new Object());
        IOException readFailure = new IOException("boom");
        Either<CompoundTag, Exception> failed = PendingWriteIsolation.isolatePendingResult(
                Either.right(readFailure),
                workerKey,
                pos,
                new AtomicReference<>()
        );
        assertSame(readFailure, failed.right().orElseThrow());
    }

    @Test
    void scanVisitorClonesMutablePrimitiveArrays() {
        CompoundTag pending = new CompoundTag();
        pending.put("bytes", new ByteArrayTag(new byte[] {1, 2, 3}));
        pending.put("ints", new IntArrayTag(new int[] {4, 5, 6}));
        pending.put("longs", new LongArrayTag(new long[] {7L, 8L, 9L}));

        CollectToTag collector = new CollectToTag();
        pending.acceptAsRoot(PendingWriteIsolation.isolateScanVisitor(collector));
        CompoundTag collected = (CompoundTag) collector.getResult();
        assertNotNull(collected);

        collected.getByteArray("bytes")[0] = 99;
        collected.getIntArray("ints")[0] = 999;
        collected.getLongArray("longs")[0] = 999L;

        assertArrayEquals(new byte[] {1, 2, 3}, pending.getByteArray("bytes"));
        assertArrayEquals(new int[] {4, 5, 6}, pending.getIntArray("ints"));
        assertArrayEquals(new long[] {7L, 8L, 9L}, pending.getLongArray("longs"));
    }

    private static CompoundTag readViaIsolation(
            Object workerKey,
            Map<ChunkPos, Object> pending,
            ChunkPos pos,
            CompoundTag source
    ) {
        return PendingWriteIsolation.submitIsolatedLoad(
                workerKey,
                pending,
                pos,
                () -> Either.left(source),
                task -> CompletableFuture.completedFuture(task.get().map(t -> t, e -> null))
        ).join();
    }

    @SuppressWarnings("unchecked")
    private static <T> CompletableFuture<T> invokeSubmitTask(
            Method submitTask,
            IOWorker worker,
            Supplier<Either<T, Exception>> task
    ) {
        try {
            return (CompletableFuture<T>) submitTask.invoke(worker, task);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed invoking IOWorker.submitTask", e);
        }
    }

    private static CompoundTag readPendingEntryData(Object pendingEntry) {
        try {
            for (Field field : pendingEntry.getClass().getDeclaredFields()) {
                if (CompoundTag.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    return (CompoundTag) field.get(pendingEntry);
                }
            }
            throw new AssertionError("No CompoundTag field on PendingStore");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed reading PendingStore.data", e);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out waiting on latch");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted waiting on latch", e);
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
        tag.put("latch", latchTag(writerEntered, mutatorDone));
        return tag;
    }

    private static CompoundTag latchTag(CountDownLatch writerEntered, CountDownLatch mutatorDone) {
        return new CompoundTag() {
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
