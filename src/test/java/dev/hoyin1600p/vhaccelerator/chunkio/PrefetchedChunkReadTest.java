package dev.hoyin1600p.vhaccelerator.chunkio;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class PrefetchedChunkReadTest {
    @Test
    void matchesVanillaIOWorkerLoadOutcomeForEveryFailureType() throws Exception {
        ChunkPos pos = new ChunkPos(1, 2);
        CompoundTag tag = new CompoundTag();
        tag.putString("Status", "full");

        // Present and absent tags.
        assertSame(tag, new PrefetchedChunkRead(pos, tag, null).tagOrThrow());
        assertNull(new PrefetchedChunkRead(pos, null, null).tagOrThrow());
        assertTrue(new PrefetchedChunkRead(pos, tag, null).isFor(new ChunkPos(1, 2)));
        assertFalse(new PrefetchedChunkRead(pos, tag, null).isFor(new ChunkPos(1, 3)));

        // Direct IOException.
        IOException io = new IOException("read-fail");
        assertSame(io, assertThrows(IOException.class,
                () -> new PrefetchedChunkRead(pos, null, io).tagOrThrow()));

        // CompletionException wrapping IOException.
        CompletionException wrappedIo = new CompletionException(io);
        assertSame(io, assertThrows(IOException.class,
                () -> new PrefetchedChunkRead(pos, null, wrappedIo).tagOrThrow()));

        // Direct ReportedException stays wrapped in CompletionException (vanilla IOWorker.load parity).
        ReportedException reported = new ReportedException(new CrashReport("chunk", new IllegalStateException()));
        CompletionException reportedOut = assertThrows(CompletionException.class,
                () -> new PrefetchedChunkRead(pos, null, reported).tagOrThrow());
        assertSame(reported, reportedOut.getCause());

        // Existing CompletionException is preserved directly.
        CompletionException otherWrapped = new CompletionException(new IllegalStateException("other"));
        assertSame(otherWrapped, assertThrows(CompletionException.class,
                () -> new PrefetchedChunkRead(pos, null, otherWrapped).tagOrThrow()));

        // Direct CancellationException is rethrown unchanged (CompletableFuture.join parity).
        CancellationException cancelled = new CancellationException("cancelled");
        assertSame(cancelled, assertThrows(CancellationException.class,
                () -> new PrefetchedChunkRead(pos, null, cancelled).tagOrThrow()));
    }
}
