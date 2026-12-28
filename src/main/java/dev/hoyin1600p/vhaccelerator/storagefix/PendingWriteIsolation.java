package dev.hoyin1600p.vhaccelerator.storagefix;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

/**
 * Isolates chunk tags returned from {@code IOWorker}'s pending-write queue so
 * readers can mutate or retain them without racing against the background write
 * thread serializing the same {@link CompoundTag}, and clones mutable arrays
 * exposed via {@code IOWorker.scanChunk} (on both pending and disk scans).
 */
public final class PendingWriteIsolation {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Object, Map<ChunkPos, List<CompletableFuture<Void>>>> WRITE_RELEASE_WAITERS =
            new WeakHashMap<>();

    private PendingWriteIsolation() {
    }

    /**
     * Submits a foreground {@code IOWorker.loadAsync} task wrapped so the
     * pending-write lookup and isolation run strictly on the worker mailbox
     * thread before {@code tellStorePending()} can begin serializing the queued
     * entry.
     *
     * <p>Isolation tiers on a pending hit:</p>
     * <ol>
     *   <li>Eager {@link CompoundTag#copy()} on the mailbox thread.</li>
     *   <li>For non-fatal {@code copy()} failures, an in-memory {@link NbtIo}
     *       write/read round-trip produces an independent copy. Fatal JVM
     *       errors ({@link VirtualMachineError}, {@link ThreadDeath}) skip this
     *       allocating fallback and go directly to tier 3.</li>
     *   <li>If both fail (or on fatal JVM errors during {@code copy()}), the
     *       returned future waits non-blockingly for the explicit
     *       {@code finally} writer-release signal emitted around
     *       {@code IOWorker.runStore}'s call to {@code RegionFileStorage.write}
     *       (or {@code IOWorker.close()} after mailbox closure), so publication
     *       never races a write and never hangs even if serialization throws an
     *       {@link Error}.</li>
     * </ol>
     *
     * <p>Upstream exceptions and direct cancellations are propagated without
     * wrapping them in an extra {@code CompletionException}.</p>
     */
    public static CompletableFuture<CompoundTag> submitIsolatedLoad(
            Object workerKey,
            Map<ChunkPos, ?> pendingWrites,
            ChunkPos pos,
            Supplier<Either<CompoundTag, Exception>> original,
            Function<Supplier<Either<CompoundTag, Exception>>, CompletableFuture<CompoundTag>> submitter
    ) {
        AtomicReference<CompletableFuture<Void>> deferredWrite = new AtomicReference<>();
        CompletableFuture<CompoundTag> loaded = submitter.apply(() -> {
            boolean hit = pendingWrites.get(pos) != null;
            Either<CompoundTag, Exception> result = original.get();
            if (!hit || result == null) {
                return result;
            }
            return isolatePendingResult(result, workerKey, pos, deferredWrite);
        });
        CompletableFuture<CompoundTag> out = new CompletableFuture<>();
        loaded.whenComplete((tag, failure) -> {
            if (failure != null) {
                out.completeExceptionally(failure);
                return;
            }
            CompletableFuture<Void> wait = deferredWrite.get();
            if (wait == null) {
                out.complete(tag);
            } else {
                wait.whenComplete((ignored, writeFailure) -> out.complete(tag));
            }
        });
        return out;
    }

    /**
     * Action executed under {@link #runStoreWithRelease}.
     */
    @FunctionalInterface
    public interface StoreWriteAction {
        void write() throws IOException;
    }

    /**
     * Executes {@code IOWorker.runStore}'s storage write, completes
     * {@code PendingStore.result} exceptionally if serialization throws an
     * {@link Error} (so {@code synchronize()} / {@code flushWorker()} cannot
     * hang indefinitely), and always releases any deferred readers waiting on
     * {@code (workerKey, pos)} in a {@code finally} block.
     */
    public static void runStoreWithRelease(
            Object workerKey,
            ChunkPos pos,
            @Nullable CompletableFuture<Void> storeResult,
            StoreWriteAction action
    ) throws IOException {
        try {
            action.write();
        } catch (Error error) {
            if (storeResult != null) {
                storeResult.completeExceptionally(error);
            }
            throw error;
        } finally {
            signalWriteFinished(workerKey, pos);
        }
    }

    /**
     * Completes every deferred reader waiting on {@code (workerKey, pos)}.
     * Called from the {@code finally} block of {@link #runStoreWithRelease}
     * so waiters release even on {@link Error}.
     */
    private static void signalWriteFinished(Object workerKey, ChunkPos pos) {
        List<CompletableFuture<Void>> waiters;
        synchronized (WRITE_RELEASE_WAITERS) {
            Map<ChunkPos, List<CompletableFuture<Void>>> byPos = WRITE_RELEASE_WAITERS.get(workerKey);
            if (byPos == null) {
                return;
            }
            waiters = byPos.remove(pos);
            if (byPos.isEmpty()) {
                WRITE_RELEASE_WAITERS.remove(workerKey);
            }
        }
        if (waiters != null) {
            for (CompletableFuture<Void> waiter : waiters) {
                waiter.complete(null);
            }
        }
    }

    /**
     * Releases any remaining deferred readers for {@code workerKey} once
     * {@code IOWorker.close()} finishes draining and closing its mailbox, just
     * before storage closes.
     */
    public static void releaseAllForWorker(Object workerKey) {
        Map<ChunkPos, List<CompletableFuture<Void>>> byPos;
        synchronized (WRITE_RELEASE_WAITERS) {
            byPos = WRITE_RELEASE_WAITERS.remove(workerKey);
        }
        if (byPos != null) {
            for (List<CompletableFuture<Void>> waiters : byPos.values()) {
                for (CompletableFuture<Void> waiter : waiters) {
                    waiter.complete(null);
                }
            }
        }
    }

    /**
     * Wraps a {@link StreamTagVisitor} passed to {@code IOWorker.scanChunk} so
     * mutable {@code byte[]}, {@code int[]}, and {@code long[]} payloads are
     * cloned before reaching the visitor (applies to both pending and disk scans).
     */
    @Nullable
    public static StreamTagVisitor isolateScanVisitor(@Nullable StreamTagVisitor visitor) {
        if (visitor == null || visitor instanceof ArrayCopyingStreamTagVisitor) {
            return visitor;
        }
        return new ArrayCopyingStreamTagVisitor(visitor);
    }

    static boolean hasPendingWaiters(Object workerKey) {
        synchronized (WRITE_RELEASE_WAITERS) {
            return WRITE_RELEASE_WAITERS.containsKey(workerKey);
        }
    }

    static Either<CompoundTag, Exception> isolatePendingResult(
            Either<CompoundTag, Exception> result,
            Object workerKey,
            ChunkPos pos,
            AtomicReference<CompletableFuture<Void>> deferredWrite
    ) {
        // Use mapLeft instead of left(): DFU's Either.left() calls Optional.of(value)
        // and throws on null pending-deletion markers.
        return result.mapLeft(tag -> isolateTag(tag, workerKey, pos, deferredWrite));
    }

    @Nullable
    private static CompoundTag isolateTag(
            @Nullable CompoundTag tag,
            Object workerKey,
            ChunkPos pos,
            AtomicReference<CompletableFuture<Void>> deferredWrite
    ) {
        if (tag == null) {
            return null;
        }
        try {
            return tag.copy();
        } catch (RuntimeException | Error copyFailure) {
            if (isFatalJvmError(copyFailure)) {
                CompletableFuture<Void> release = registerWriteRelease(workerKey, pos);
                deferredWrite.set(release);
                LOGGER.error(
                        "Pending chunk copy() hit fatal JVM error for {}; skipping allocating NBT round-trip "
                                + "and deferring read publication until runStore finishes writing {}",
                        pos,
                        pos,
                        copyFailure
                );
                return tag;
            }
            LOGGER.warn(
                    "Pending chunk copy() failed for {}; attempting in-memory NBT round-trip",
                    pos,
                    copyFailure
            );
            try {
                return roundTripNbt(tag);
            } catch (IOException | RuntimeException | Error nbtFailure) {
                CompletableFuture<Void> release = registerWriteRelease(workerKey, pos);
                deferredWrite.set(release);
                LOGGER.error(
                        "Pending chunk NBT round-trip also failed for {}; deferring read publication "
                                + "until runStore finishes writing {}",
                        pos,
                        pos,
                        nbtFailure
                );
                return tag;
            }
        }
    }

    private static boolean isFatalJvmError(Throwable failure) {
        return failure instanceof VirtualMachineError || failure instanceof ThreadDeath;
    }

    private static CompletableFuture<Void> registerWriteRelease(Object workerKey, ChunkPos pos) {
        CompletableFuture<Void> release = new CompletableFuture<>();
        synchronized (WRITE_RELEASE_WAITERS) {
            Map<ChunkPos, List<CompletableFuture<Void>>> byPos =
                    WRITE_RELEASE_WAITERS.computeIfAbsent(workerKey, ignored -> new HashMap<>());
            byPos.computeIfAbsent(pos, ignored -> new ArrayList<>(1)).add(release);
        }
        return release;
    }

    private static CompoundTag roundTripNbt(CompoundTag source) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(4096);
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            NbtIo.write(source, out);
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            return NbtIo.read(in);
        }
    }
}
