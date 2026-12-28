package dev.hoyin1600p.vhaccelerator.storagefix;

import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;

/**
 * Prevents failed {@code NbtIo.write} calls inside {@code RegionFileStorage.write}
 * from committing truncated chunk buffers to {@code .mca} region files when the
 * enclosing try-with-resources closes the stream, while still running wrapper
 * stream cleanup so native zlib {@code Deflater} resources are released.
 */
public final class RegionFileWriteAbort {
    private static final ThreadLocal<IdentityHashMap<DataOutputStream, Boolean>> ABORTED_STREAMS =
            new ThreadLocal<>();
    private static final ThreadLocal<Deque<ChunkPos>> DISCARD_POSITIONS = new ThreadLocal<>();

    private RegionFileWriteAbort() {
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
        if (!consumeAborted(out)) {
            out.close();
            return;
        }
        pushDiscardPosition(pos);
        try {
            out.close();
        } finally {
            popDiscardPosition();
        }
    }

    public static boolean isDiscardingWrite(ChunkPos pos) {
        if (pos == null) {
            return false;
        }
        Deque<ChunkPos> stack = DISCARD_POSITIONS.get();
        return stack != null && pos.equals(stack.peek());
    }

    static boolean hasActiveThreadState() {
        return ABORTED_STREAMS.get() != null || DISCARD_POSITIONS.get() != null;
    }

    static void clearThreadStateForTest() {
        ABORTED_STREAMS.remove();
        DISCARD_POSITIONS.remove();
    }

    private static void markAborted(DataOutputStream stream) {
        IdentityHashMap<DataOutputStream, Boolean> map = ABORTED_STREAMS.get();
        if (map == null) {
            map = new IdentityHashMap<>(2);
            ABORTED_STREAMS.set(map);
        }
        map.put(stream, Boolean.TRUE);
    }

    private static boolean consumeAborted(DataOutputStream stream) {
        IdentityHashMap<DataOutputStream, Boolean> map = ABORTED_STREAMS.get();
        if (map == null) {
            return false;
        }
        boolean aborted = map.remove(stream) != null;
        if (map.isEmpty()) {
            ABORTED_STREAMS.remove();
        }
        return aborted;
    }

    private static void pushDiscardPosition(ChunkPos pos) {
        Deque<ChunkPos> stack = DISCARD_POSITIONS.get();
        if (stack == null) {
            stack = new ArrayDeque<>(2);
            DISCARD_POSITIONS.set(stack);
        }
        stack.push(pos);
    }

    private static void popDiscardPosition() {
        Deque<ChunkPos> stack = DISCARD_POSITIONS.get();
        if (stack == null) {
            return;
        }
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            DISCARD_POSITIONS.remove();
        }
    }
}
