package dev.hoyin1600p.vhaccelerator.storagefix;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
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
 * exposed via {@code IOWorker.scanChunk}.
 */
public final class PendingWriteIsolation {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Class<?>, Field> PENDING_FUTURE_FIELDS = new ConcurrentHashMap<>();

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
     *   <li>If {@code copy()} throws, an in-memory {@link NbtIo} write/read
     *       round-trip produces an independent copy.</li>
     *   <li>If both fail, the returned future waits non-blockingly for the
     *       queued {@code PendingStore.result} future to complete so the tag
     *       is never published while {@code NbtIo.write} is still reading it.</li>
     * </ol>
     */
    public static CompletableFuture<CompoundTag> submitIsolatedLoad(
            Map<ChunkPos, ?> pendingWrites,
            ChunkPos pos,
            Supplier<Either<CompoundTag, Exception>> original,
            Function<Supplier<Either<CompoundTag, Exception>>, CompletableFuture<CompoundTag>> submitter
    ) {
        AtomicReference<CompletableFuture<?>> deferredWrite = new AtomicReference<>();
        CompletableFuture<CompoundTag> loaded = submitter.apply(() -> {
            Object pendingEntry = pendingWrites.get(pos);
            Either<CompoundTag, Exception> result = original.get();
            if (pendingEntry == null || result == null) {
                return result;
            }
            return isolatePendingResult(result, pendingEntry, pos, deferredWrite);
        });
        return loaded.thenCompose(tag -> {
            CompletableFuture<?> wait = deferredWrite.get();
            if (wait == null) {
                return CompletableFuture.completedFuture(tag);
            }
            return wait.handle((ignored, writeFailure) -> tag);
        });
    }

    /**
     * Wraps a {@link StreamTagVisitor} passed to {@code IOWorker.scanChunk} so
     * mutable {@code byte[]}, {@code int[]}, and {@code long[]} payloads are
     * cloned before reaching the visitor.
     */
    @Nullable
    public static StreamTagVisitor isolateScanVisitor(@Nullable StreamTagVisitor visitor) {
        if (visitor == null || visitor instanceof ArrayCopyingStreamTagVisitor) {
            return visitor;
        }
        return new ArrayCopyingStreamTagVisitor(visitor);
    }

    static Either<CompoundTag, Exception> isolatePendingResult(
            Either<CompoundTag, Exception> result,
            Object pendingEntry,
            ChunkPos pos,
            AtomicReference<CompletableFuture<?>> deferredWrite
    ) {
        // Use mapLeft instead of left(): DFU's Either.left() calls Optional.of(value)
        // and throws on null pending-deletion markers.
        return result.mapLeft(tag -> isolateTag(tag, pendingEntry, pos, deferredWrite));
    }

    @Nullable
    private static CompoundTag isolateTag(
            @Nullable CompoundTag tag,
            Object pendingEntry,
            ChunkPos pos,
            AtomicReference<CompletableFuture<?>> deferredWrite
    ) {
        if (tag == null) {
            return null;
        }
        try {
            return tag.copy();
        } catch (RuntimeException | Error copyFailure) {
            LOGGER.warn(
                    "Pending chunk copy() failed for {}; attempting in-memory NBT round-trip",
                    pos,
                    copyFailure
            );
            try {
                return roundTripNbt(tag);
            } catch (IOException | RuntimeException | Error nbtFailure) {
                CompletableFuture<?> pendingFuture = extractPendingWriteFuture(pendingEntry);
                if (pendingFuture != null) {
                    deferredWrite.set(pendingFuture);
                    LOGGER.error(
                            "Pending chunk NBT round-trip also failed for {}; deferring read publication "
                                    + "until queued write completes",
                            pos,
                            nbtFailure
                    );
                } else {
                    LOGGER.error(
                            "Pending chunk isolation failed for {} and PendingStore future could not be "
                                    + "located; returning original tag",
                            pos,
                            nbtFailure
                    );
                }
                return tag;
            }
        }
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

    @Nullable
    private static CompletableFuture<?> extractPendingWriteFuture(Object pendingEntry) {
        if (pendingEntry == null) {
            return null;
        }
        Class<?> type = pendingEntry.getClass();
        Field field = PENDING_FUTURE_FIELDS.computeIfAbsent(type, PendingWriteIsolation::findFutureField);
        if (field == null) {
            return null;
        }
        try {
            Object value = field.get(pendingEntry);
            return value instanceof CompletableFuture<?> future ? future : null;
        } catch (IllegalAccessException | RuntimeException ignored) {
            return null;
        }
    }

    @Nullable
    private static Field findFutureField(Class<?> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (CompletableFuture.class.isAssignableFrom(field.getType())) {
                    try {
                        field.setAccessible(true);
                        return field;
                    } catch (RuntimeException ignored) {
                        return null;
                    }
                }
            }
        }
        return null;
    }
}
