package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class StructureTemplateOptionalBridgeTest {
    private static final class FakeMetadata {
        byte[] source;

        FakeMetadata(byte[] source) {
            this.source = source;
        }
    }

    private static final class FakeTemplate {
        final Object initializationLock = new Object();
        CompletableFuture<FakeMetadata> jigsawTask;
    }

    private static final class WrongTypeHolder {
        int initializationLock = 1;
        String jigsawTask = "not-a-future";
        String source = "not-bytes";
    }

    private static StructureTemplateOptionalBridge fakeBridge() throws Exception {
        Field lockField = FakeTemplate.class.getDeclaredField("initializationLock");
        Field taskField = FakeTemplate.class.getDeclaredField("jigsawTask");
        Field sourceField = FakeMetadata.class.getDeclaredField("source");
        return StructureTemplateOptionalBridge.forFields(lockField, taskField, sourceField);
    }

    @Test
    void consumeSourceAwaitsRunningTaskReturnsBytesAndClearsBothFields() throws Exception {
        StructureTemplateOptionalBridge bridge = fakeBridge();
        assertTrue(bridge.hasLockSupport());
        assertTrue(bridge.hasJigsawSupport());

        FakeTemplate holder = new FakeTemplate();
        byte[] payload = new byte[] {1, 2, 3, 4};
        FakeMetadata metadata = new FakeMetadata(payload);
        CompletableFuture<FakeMetadata> inFlight = new CompletableFuture<>();
        holder.jigsawTask = inFlight;

        ExecutorService exec = Executors.newSingleThreadExecutor();
        try {
            Future<byte[]> consumer = exec.submit(() -> bridge.consumeSource(holder));
            inFlight.complete(metadata);
            byte[] consumed = consumer.get(5, TimeUnit.SECONDS);
            assertArrayEquals(payload, consumed);
            assertNull(holder.jigsawTask, "jigsawTask must be cleared after claim");
            assertNull(metadata.source, "JigsawMetadata.source must be nulled after consume");
            // Second call returns null cleanly.
            assertNull(bridge.consumeSource(holder));
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void consumeSourceHandlesFailedEmptyAndNullMetadataGracefully() throws Exception {
        StructureTemplateOptionalBridge bridge = fakeBridge();
        FakeTemplate holder = new FakeTemplate();

        // Exceptional task -> null fallback, task cleared.
        CompletableFuture<FakeMetadata> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("disk read error"));
        holder.jigsawTask = failed;
        assertNull(bridge.consumeSource(holder));
        assertNull(holder.jigsawTask);

        // Null metadata -> null fallback.
        holder.jigsawTask = CompletableFuture.completedFuture(null);
        assertNull(bridge.consumeSource(holder));

        // Empty byte[] -> null fallback (triggers disk fallback instead of empty-stream parse error).
        FakeMetadata emptyMeta = new FakeMetadata(new byte[0]);
        holder.jigsawTask = CompletableFuture.completedFuture(emptyMeta);
        assertNull(bridge.consumeSource(holder));
        assertNull(emptyMeta.source);
    }

    @Test
    void consumeSourcePreservesInterruptFlag() throws Exception {
        StructureTemplateOptionalBridge bridge = fakeBridge();
        FakeTemplate holder = new FakeTemplate();
        holder.jigsawTask = new CompletableFuture<>(); // never completes

        Thread.currentThread().interrupt();
        try {
            assertNull(bridge.consumeSource(holder));
            assertTrue(Thread.currentThread().isInterrupted(), "Interrupted status must be restored");
        } finally {
            Thread.interrupted(); // clear for JUnit
        }
    }

    @Test
    void rejectsWrongFieldTypesAndFailsClosedWhenDeclaredLockIsInaccessible() throws Exception {
        Field badLock = WrongTypeHolder.class.getDeclaredField("initializationLock");
        Field badTask = WrongTypeHolder.class.getDeclaredField("jigsawTask");
        Field badSource = WrongTypeHolder.class.getDeclaredField("source");
        StructureTemplateOptionalBridge badBridge =
                StructureTemplateOptionalBridge.forFields(true, badLock, badTask, badSource);

        assertFalse(badBridge.hasLockSupport());
        assertFalse(badBridge.hasJigsawSupport());
        assertFalse(badBridge.canClaimWithLockSafety(),
                "Declared but invalid/inaccessible lock must fail closed for prefetch");
        assertNull(badBridge.consumeSource(new WrongTypeHolder()));

        AtomicReference<CompletableFuture<Void>> failClosedRef = new AtomicReference<>();
        assertFalse(badBridge.claimInitializationTask(new WrongTypeHolder(), failClosedRef, new CompletableFuture<>()),
                "Declared-but-inaccessible lock must not fall back to lock-free CAS");
        assertNull(failClosedRef.get());

        // Even if jigsaw fields are valid, a declared-but-inaccessible lock must block unlocked consumeSource.
        Field goodTask = FakeTemplate.class.getDeclaredField("jigsawTask");
        Field goodSource = FakeMetadata.class.getDeclaredField("source");
        StructureTemplateOptionalBridge lockedOutBridge =
                StructureTemplateOptionalBridge.forFields(true, null, goodTask, goodSource);
        FakeTemplate holder = new FakeTemplate();
        holder.jigsawTask = CompletableFuture.completedFuture(new FakeMetadata(new byte[] {9, 8}));
        assertFalse(lockedOutBridge.canClaimWithLockSafety());
        assertNull(lockedOutBridge.consumeSource(holder),
                "Must not read or clear jigsawTask without an accessible initializationLock");
        assertTrue(holder.jigsawTask != null, "jigsawTask must remain untouched when failing closed");

        // Stock shape (lockDeclared = false): plain lock-free CAS remains active.
        StructureTemplateOptionalBridge stockBridge =
                StructureTemplateOptionalBridge.forFields(false, null, badTask, badSource);
        assertTrue(stockBridge.canClaimWithLockSafety());
        AtomicReference<CompletableFuture<Void>> stockRef = new AtomicReference<>();
        CompletableFuture<Void> fresh = new CompletableFuture<>();
        assertTrue(stockBridge.claimInitializationTask(new WrongTypeHolder(), stockRef, fresh));
        assertSame(fresh, stockRef.get());
    }

    @Test
    void defaultProbeIsSafeWithoutRuntimeVaultClasspath() {
        // Vault is compileOnly; on the default test classpath StructureTemplate is absent,
        // so the default bridge stays in stock lock-free mode without throwing.
        assertFalse(StructureTemplateOptionalBridge.isLockAvailable());
        assertFalse(StructureTemplateOptionalBridge.isJigsawAvailable());
        assertTrue(StructureTemplateOptionalBridge.canSafelyPrefetch());
    }

    @Test
    void claimInitializationTaskSerializesWithTemplateInitializationLock() throws Exception {
        StructureTemplateOptionalBridge bridge = fakeBridge();
        FakeTemplate holder = new FakeTemplate();
        AtomicReference<CompletableFuture<Void>> ref = new AtomicReference<>();

        CountDownLatch lockHeld = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        CompletableFuture<Void> nativeTask = new CompletableFuture<>();
        CompletableFuture<Void> prefetchTask = new CompletableFuture<>();

        ExecutorService exec = Executors.newFixedThreadPool(2);
        try {
            // Thread 1 simulates Paradise's synchronized (initializationLock) { if (get()==null) set(nativeTask); }
            Future<?> nativeInit = exec.submit(() -> {
                synchronized (holder.initializationLock) {
                    lockHeld.countDown();
                    try {
                        releaseLock.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    if (ref.get() == null) {
                        ref.set(nativeTask);
                    }
                }
            });

            assertTrue(lockHeld.await(5, TimeUnit.SECONDS));
            AtomicInteger claimResult = new AtomicInteger(-1);
            Future<?> prefetchInit = exec.submit(() -> {
                boolean won = bridge.claimInitializationTask(holder, ref, prefetchTask);
                claimResult.set(won ? 1 : 0);
            });

            // While Thread 1 holds initializationLock, prefetch must wait rather than CAS-racing.
            Thread.sleep(25);
            assertEquals(-1, claimResult.get(), "claimInitializationTask must wait for initializationLock");
            assertNull(ref.get());

            releaseLock.countDown();
            nativeInit.get(5, TimeUnit.SECONDS);
            prefetchInit.get(5, TimeUnit.SECONDS);

            assertEquals(0, claimResult.get(), "Prefetch must lose cleanly once native init claimed under lock");
            assertSame(nativeTask, ref.get(), "Native task must not be overwritten");
        } finally {
            exec.shutdownNow();
        }
    }
}
