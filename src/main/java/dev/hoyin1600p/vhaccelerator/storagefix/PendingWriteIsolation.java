package dev.hoyin1600p.vhaccelerator.storagefix;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

/**
 * Isolates chunk tags returned from {@code IOWorker}'s pending-write queue so
 * readers can mutate or retain them without racing against the background write
 * thread serializing the same {@link CompoundTag}.
 */
public final class PendingWriteIsolation {
    private static final Logger LOGGER = LogUtils.getLogger();

    private PendingWriteIsolation() {
    }

    /**
     * Wraps a foreground {@code IOWorker.loadAsync} task so the pending-write
     * check and deep copy run strictly on the worker mailbox thread before
     * {@code tellStorePending()} can start serializing the queued entry.
     */
    public static Supplier<Either<CompoundTag, Exception>> wrap(
            Map<ChunkPos, ?> pendingWrites,
            ChunkPos pos,
            Supplier<Either<CompoundTag, Exception>> original
    ) {
        return () -> {
            boolean hit = pendingWrites.get(pos) != null;
            Either<CompoundTag, Exception> result = original.get();
            if (!hit || result == null) {
                return result;
            }
            return copyResult(result, pos);
        };
    }

    static Either<CompoundTag, Exception> copyResult(
            Either<CompoundTag, Exception> result,
            ChunkPos pos
    ) {
        try {
            // Use mapLeft instead of left(): DFU's Either.left() calls Optional.of(value)
            // and throws on null pending-deletion markers.
            return result.mapLeft(tag -> tag == null ? null : tag.copy());
        } catch (RuntimeException | Error failure) {
            // Never let a copy failure escape IOWorker.submitTask (which would skip
            // completing the future and hang blocking load().join()), and never convert
            // it to Either.right(...) (which would replace the chunk with an empty one).
            LOGGER.warn(
                    "Failed to copy pending chunk tag for {}; returning original tag",
                    pos,
                    failure
            );
            return result;
        }
    }
}
