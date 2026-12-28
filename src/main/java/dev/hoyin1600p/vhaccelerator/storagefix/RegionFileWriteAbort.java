package dev.hoyin1600p.vhaccelerator.storagefix;

import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;

/**
 * Prevents failed {@code NbtIo.write} calls inside {@code RegionFileStorage.write}
 * from committing truncated chunk buffers to {@code .mca} region files when the
 * enclosing try-with-resources closes the stream, while still running wrapper
 * stream cleanup so native zlib {@code Deflater} resources are released.
 *
 * <p>Discard state is scoped to the exact {@code (RegionFile, ChunkPos)} pair,
 * and nested normal closes push a pass-through barrier so they can never
 * inherit an outer aborted write's discard state.</p>
 */
public final class RegionFileWriteAbort {
    private static final DiscardFrame PASS_THROUGH = new DiscardFrame(null, null);
    private static final ThreadLocal<IdentityHashMap<DataOutputStream, StreamRecord>> STREAM_STATE =
            new ThreadLocal<>();
    private static final ThreadLocal<Deque<DiscardFrame>> DISCARD_STACK = new ThreadLocal<>();

    private RegionFileWriteAbort() {
    }

    public static DataOutputStream openTrackedStream(RegionFile region, ChunkPos pos) throws IOException {
        DataOutputStream stream = region.getChunkDataOutputStream(pos);
        if (stream != null) {
            recordStream(stream, region);
        }
        return stream;
    }

    public static void writeTrackingAbort(CompoundTag tag, DataOutput out) throws IOException {
        try {
            NbtIo.write(tag, out);
        } catch (Throwable failure) {
            if (out instanceof DataOutputStream stream) {
                markAborted(stream);
            }
            throw failure;
        }
    }

    public static void closeCheckingAbort(DataOutputStream out, ChunkPos pos) throws IOException {
        if (out == null) {
            return;
        }
        StreamRecord record = consumeStream(out);
        if (record == null || !record.aborted) {
            if (DISCARD_STACK.get() == null) {
                out.close();
                return;
            }
            pushDiscardFrame(PASS_THROUGH);
            try {
                out.close();
            } finally {
                popDiscardFrame();
            }
            return;
        }
        pushDiscardFrame(new DiscardFrame(record.region, pos));
        try {
            out.close();
        } finally {
            popDiscardFrame();
        }
    }

    public static boolean isDiscardingWrite(@Nullable RegionFile region, @Nullable ChunkPos pos) {
        if (region == null || pos == null) {
            return false;
        }
        Deque<DiscardFrame> stack = DISCARD_STACK.get();
        if (stack == null) {
            return false;
        }
        DiscardFrame top = stack.peek();
        return top != null && top.region == region && pos.equals(top.pos);
    }

    static boolean hasActiveThreadState() {
        return STREAM_STATE.get() != null || DISCARD_STACK.get() != null;
    }

    static void clearThreadStateForTest() {
        STREAM_STATE.remove();
        DISCARD_STACK.remove();
    }

    static void bindRegionForTest(DataOutputStream stream, RegionFile region) {
        recordStream(stream, region);
    }

    private static void recordStream(DataOutputStream stream, RegionFile region) {
        IdentityHashMap<DataOutputStream, StreamRecord> map = STREAM_STATE.get();
        if (map == null) {
            map = new IdentityHashMap<>(2);
            STREAM_STATE.set(map);
        }
        map.put(stream, new StreamRecord(region, false));
    }

    private static void markAborted(DataOutputStream stream) {
        IdentityHashMap<DataOutputStream, StreamRecord> map = STREAM_STATE.get();
        if (map == null) {
            map = new IdentityHashMap<>(2);
            STREAM_STATE.set(map);
        }
        StreamRecord existing = map.get(stream);
        if (existing != null) {
            existing.aborted = true;
        } else {
            map.put(stream, new StreamRecord(null, true));
        }
    }

    @Nullable
    private static StreamRecord consumeStream(DataOutputStream stream) {
        IdentityHashMap<DataOutputStream, StreamRecord> map = STREAM_STATE.get();
        if (map == null) {
            return null;
        }
        StreamRecord record = map.remove(stream);
        if (map.isEmpty()) {
            STREAM_STATE.remove();
        }
        return record;
    }

    private static void pushDiscardFrame(DiscardFrame frame) {
        Deque<DiscardFrame> stack = DISCARD_STACK.get();
        if (stack == null) {
            stack = new ArrayDeque<>(2);
            DISCARD_STACK.set(stack);
        }
        stack.push(frame);
    }

    private static void popDiscardFrame() {
        Deque<DiscardFrame> stack = DISCARD_STACK.get();
        if (stack == null) {
            return;
        }
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            DISCARD_STACK.remove();
        }
    }

    private static final class StreamRecord {
        @Nullable
        final RegionFile region;
        boolean aborted;

        StreamRecord(@Nullable RegionFile region, boolean aborted) {
            this.region = region;
            this.aborted = aborted;
        }
    }

    private static final class DiscardFrame {
        @Nullable
        final RegionFile region;
        @Nullable
        final ChunkPos pos;

        DiscardFrame(@Nullable RegionFile region, @Nullable ChunkPos pos) {
            this.region = region;
            this.pos = pos;
        }
    }
}
