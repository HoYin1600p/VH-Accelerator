package dev.hoyin1600p.vhaccelerator.storagefix;

import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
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
 * <p>Uses a per-thread open-write stack so stream wrapping between open and
 * write cannot break abort tracking or leak state, paired with exact
 * {@code RegionFile$ChunkBuffer} object identity so neither another region nor
 * a direct nested write at the same coordinates can inherit an outer abort.</p>
 */
public final class RegionFileWriteAbort {
    private static final ThreadLocal<Deque<OpenWriteFrame>> OPEN_STACK = new ThreadLocal<>();
    private static final ThreadLocal<IdentityHashMap<Object, Boolean>> ABORTED_BUFFERS =
            new ThreadLocal<>();

    private RegionFileWriteAbort() {
    }

    public static DataOutputStream openTrackedStream(RegionFile region, ChunkPos pos) throws IOException {
        OpenWriteFrame frame = new OpenWriteFrame();
        pushOpenFrame(frame);
        DataOutputStream stream;
        try {
            stream = region.getChunkDataOutputStream(pos);
        } catch (Throwable failure) {
            popOpenFrame();
            throw failure;
        }
        if (stream == null) {
            popOpenFrame();
        }
        return stream;
    }

    /**
     * Associates the raw {@code RegionFile.ChunkBuffer} with the current tracked
     * write frame if one is open and has not yet captured its buffer. Direct
     * nested {@code RegionFile.getChunkDataOutputStream} calls leave the outer
     * frame untouched.
     */
    public static void recordChunkBuffer(@Nullable OutputStream rawBuffer) {
        if (rawBuffer == null) {
            return;
        }
        Deque<OpenWriteFrame> stack = OPEN_STACK.get();
        if (stack == null) {
            return;
        }
        OpenWriteFrame top = stack.peek();
        if (top != null && top.chunkBuffer == null) {
            top.chunkBuffer = rawBuffer;
        }
    }

    public static void writeTrackingAbort(CompoundTag tag, DataOutput out) throws IOException {
        try {
            NbtIo.write(tag, out);
        } catch (Throwable failure) {
            Deque<OpenWriteFrame> stack = OPEN_STACK.get();
            if (stack != null && !stack.isEmpty()) {
                stack.peek().aborted = true;
            }
            throw failure;
        }
    }

    public static void closeCheckingAbort(DataOutputStream out, ChunkPos pos) throws IOException {
        OpenWriteFrame frame = popOpenFrame();
        if (out == null) {
            return;
        }
        if (frame == null || !frame.aborted || frame.chunkBuffer == null) {
            out.close();
            return;
        }
        Object buffer = frame.chunkBuffer;
        addAbortedBuffer(buffer);
        try {
            out.close();
        } finally {
            removeAbortedBuffer(buffer);
        }
    }

    public static boolean shouldDiscardBuffer(@Nullable Object chunkBuffer) {
        if (chunkBuffer == null) {
            return false;
        }
        IdentityHashMap<Object, Boolean> set = ABORTED_BUFFERS.get();
        return set != null && set.containsKey(chunkBuffer);
    }

    static boolean hasActiveThreadState() {
        return OPEN_STACK.get() != null || ABORTED_BUFFERS.get() != null;
    }

    static void clearThreadStateForTest() {
        OPEN_STACK.remove();
        ABORTED_BUFFERS.remove();
    }

    static DataOutputStream openTrackedStreamWithBuffer(
            OutputStream rawBuffer,
            java.util.function.Supplier<DataOutputStream> streamFactory
    ) {
        OpenWriteFrame frame = new OpenWriteFrame();
        pushOpenFrame(frame);
        recordChunkBuffer(rawBuffer);
        try {
            DataOutputStream stream = streamFactory.get();
            if (stream == null) {
                popOpenFrame();
            }
            return stream;
        } catch (Throwable failure) {
            popOpenFrame();
            throw failure;
        }
    }

    private static void pushOpenFrame(OpenWriteFrame frame) {
        Deque<OpenWriteFrame> stack = OPEN_STACK.get();
        if (stack == null) {
            stack = new ArrayDeque<>(2);
            OPEN_STACK.set(stack);
        }
        stack.push(frame);
    }

    @Nullable
    private static OpenWriteFrame popOpenFrame() {
        Deque<OpenWriteFrame> stack = OPEN_STACK.get();
        if (stack == null) {
            return null;
        }
        OpenWriteFrame frame = stack.isEmpty() ? null : stack.pop();
        if (stack.isEmpty()) {
            OPEN_STACK.remove();
        }
        return frame;
    }

    private static void addAbortedBuffer(Object buffer) {
        IdentityHashMap<Object, Boolean> set = ABORTED_BUFFERS.get();
        if (set == null) {
            set = new IdentityHashMap<>(2);
            ABORTED_BUFFERS.set(set);
        }
        set.put(buffer, Boolean.TRUE);
    }

    private static void removeAbortedBuffer(Object buffer) {
        IdentityHashMap<Object, Boolean> set = ABORTED_BUFFERS.get();
        if (set == null) {
            return;
        }
        set.remove(buffer);
        if (set.isEmpty()) {
            ABORTED_BUFFERS.remove();
        }
    }

    private static final class OpenWriteFrame {
        @Nullable
        Object chunkBuffer;
        boolean aborted;
    }
}
