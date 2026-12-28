package dev.hoyin1600p.vhaccelerator.storagefix;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RegionFileWriteAbortTest {
    @AfterEach
    void cleanupThreadLocal() {
        RegionFileWriteAbort.clearThreadStateForTest();
    }

    @Test
    void preservesPreviousValidChunkAcrossFailuresAndAllCompressionVersions(@TempDir Path tempDir)
            throws Exception {
        RegionFileVersion[] versions = {
                RegionFileVersion.VERSION_DEFLATE,
                RegionFileVersion.VERSION_GZIP,
                RegionFileVersion.VERSION_NONE
        };
        for (int i = 0; i < versions.length; i++) {
            RegionFileVersion version = versions[i];
            Path dir = tempDir.resolve("v" + version.getId());
            Files.createDirectories(dir);
            Path mca = dir.resolve("r.0.0.mca");
            ChunkPos pos = new ChunkPos(i, 0);
            ChunkPos adjacent = new ChunkPos(i + 1, 0);
            ChunkPos absent = new ChunkPos(i + 2, 0);

            try (RegionFile region = new RegionFile(mca, dir, version, false)) {
                writeNormal(region, pos, makePayload("good-v1", 2048));
                writeNormal(region, adjacent, makePayload("adjacent", 512));

                // Failing writes: CME, IOException, RuntimeException, and oversized modified-UTF string.
                Throwable[] thrown = new Throwable[4];
                thrown[0] = runSimulatedStorageWrite(region, pos, failingTag(new ConcurrentModificationException("cme")));
                thrown[1] = runSimulatedStorageWrite(region, pos, failingTag(new IOException("disk glitch")));
                thrown[2] = runSimulatedStorageWrite(region, pos, failingTag(new IllegalStateException("bug")));
                CompoundTag oversizedUtf = new CompoundTag();
                oversizedUtf.put("tooLong", StringTag.valueOf("x".repeat(70_000)));
                thrown[3] = runSimulatedStorageWrite(region, pos, oversizedUtf);

                assertInstanceOf(ConcurrentModificationException.class, thrown[0]);
                assertInstanceOf(IOException.class, thrown[1]);
                assertInstanceOf(IllegalStateException.class, thrown[2]);
                assertInstanceOf(IOException.class, thrown[3]);
                assertFalse(RegionFileWriteAbort.hasActiveThreadState(), "ThreadLocal state must be cleared");

                // Absent chunk failing write must remain absent.
                assertInstanceOf(
                        ConcurrentModificationException.class,
                        runSimulatedStorageWrite(region, absent, failingTag(new ConcurrentModificationException("absent")))
                );
                assertFalse(region.hasChunk(absent));

                // Previous valid payload and adjacent chunk remain intact.
                try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                    assertNotNull(in);
                    assertEquals("good-v1", NbtIo.read(in).getString("marker"));
                }
                try (DataInputStream in = region.getChunkDataInputStream(adjacent)) {
                    assertNotNull(in);
                    assertEquals("adjacent", NbtIo.read(in).getString("marker"));
                }

                // Subsequent valid write succeeds normally.
                writeNormal(region, pos, makePayload("good-v2", 1024));
                try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                    assertNotNull(in);
                    assertEquals("good-v2", NbtIo.read(in).getString("marker"));
                }

                // Deletion clears normally.
                region.clear(pos);
                assertFalse(region.hasChunk(pos));
            }
        }
    }

    @Test
    void secondaryCloseFailureIsSuppressedAndOriginalExceptionStaysPrimary() {
        ConcurrentModificationException primary = new ConcurrentModificationException("primary");
        IOException closeFailure = new IOException("close-boom");
        AtomicBoolean committed = new AtomicBoolean(false);
        ChunkPos pos = new ChunkPos(7, 8);

        DataOutputStream stream = new DataOutputStream(new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                if (!RegionFileWriteAbort.isDiscardingWrite(pos)) {
                    committed.set(true);
                }
                throw closeFailure;
            }
        });

        Throwable caught = null;
        try {
            RegionFileWriteAbort.writeTrackingAbort(failingTag(primary), stream);
        } catch (Throwable failure) {
            try {
                RegionFileWriteAbort.closeCheckingAbort(stream, pos);
            } catch (Throwable suppressed) {
                failure.addSuppressed(suppressed);
            }
            caught = failure;
        }

        assertSame(primary, caught);
        assertEquals(1, caught.getSuppressed().length);
        assertSame(closeFailure, caught.getSuppressed()[0]);
        assertFalse(committed.get(), "aborted close must run under discard guard");
        assertFalse(RegionFileWriteAbort.hasActiveThreadState());
    }

    @Test
    void abortedDeflaterStreamStillEndsNativeDeflater() throws Exception {
        ChunkPos pos = new ChunkPos(3, 4);
        AtomicBoolean committed = new AtomicBoolean(false);
        Deflater[] ownedDeflater = new Deflater[1];
        DeflaterOutputStream deflaterStream = new DeflaterOutputStream(new ByteArrayOutputStream() {
            @Override
            public void close() {
                if (!RegionFileWriteAbort.isDiscardingWrite(pos)) {
                    committed.set(true);
                }
            }
        }) {
            {
                ownedDeflater[0] = this.def;
            }
        };
        DataOutputStream out = new DataOutputStream(deflaterStream);

        Throwable caught = assertThrows(
                ConcurrentModificationException.class,
                () -> RegionFileWriteAbort.writeTrackingAbort(
                        failingTag(new ConcurrentModificationException("boom")),
                        out
                )
        );
        assertNotNull(caught);
        RegionFileWriteAbort.closeCheckingAbort(out, pos);

        // JDK 17 marks a closed Deflater with zsRef == 0 and throws NullPointerException on use.
        assertThrows(NullPointerException.class, () -> ownedDeflater[0].deflate(new byte[16]));
        assertFalse(committed.get(), "underlying buffer must see discard state during close");
        assertFalse(RegionFileWriteAbort.hasActiveThreadState());
    }

    @Test
    void oversizedExternalChunkAbortLeavesExistingExternalChunkIntact(@TempDir Path tempDir) throws Exception {
        Path mca = tempDir.resolve("r.0.0.mca");
        ChunkPos pos = new ChunkPos(5, 6);
        try (RegionFile region = new RegionFile(mca, tempDir, RegionFileVersion.VERSION_NONE, false)) {
            CompoundTag bigGood = makePayload("external-good", 1_100_000);
            writeNormal(region, pos, bigGood);
            Path externalFile = tempDir.resolve("c.5.6.mcc");
            assertTrue(Files.exists(externalFile), "oversized uncompressed chunk should write .mcc");

            Throwable failure = runSimulatedStorageWrite(
                    region,
                    pos,
                    failingTag(new ConcurrentModificationException("external-cme"))
            );
            assertInstanceOf(ConcurrentModificationException.class, failure);
            assertFalse(RegionFileWriteAbort.hasActiveThreadState());

            try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                assertNotNull(in);
                assertEquals("external-good", NbtIo.read(in).getString("marker"));
            }
        }
    }

    private static void writeNormal(RegionFile region, ChunkPos pos, CompoundTag tag) throws IOException {
        try (DataOutputStream out = region.getChunkDataOutputStream(pos)) {
            RegionFileWriteAbort.writeTrackingAbort(tag, out);
            RegionFileWriteAbort.closeCheckingAbort(out, pos);
        }
    }

    private static Throwable runSimulatedStorageWrite(RegionFile region, ChunkPos pos, CompoundTag tag)
            throws IOException {
        DataOutputStream real = region.getChunkDataOutputStream(pos);
        GuardedChunkBufferOut out = new GuardedChunkBufferOut(real, pos, region);
        try {
            RegionFileWriteAbort.writeTrackingAbort(tag, out);
        } catch (Throwable failure) {
            try {
                RegionFileWriteAbort.closeCheckingAbort(out, pos);
            } catch (Throwable suppressed) {
                failure.addSuppressed(suppressed);
            }
            return failure;
        }
        RegionFileWriteAbort.closeCheckingAbort(out, pos);
        return null;
    }

    /**
     * Simulates {@code RegionFileStorageAbortMixin} + {@code RegionFileDiscardWriteMixin}
     * without requiring Sponge Mixin bytecode weaving in unit tests.
     */
    private static final class GuardedChunkBufferOut extends DataOutputStream {
        private final DataOutputStream real;
        private final ChunkPos pos;
        private final RegionFile region;

        GuardedChunkBufferOut(DataOutputStream real, ChunkPos pos, RegionFile region) {
            super(real);
            this.real = real;
            this.pos = pos;
            this.region = region;
        }

        @Override
        public void close() throws IOException {
            if (RegionFileWriteAbort.isDiscardingWrite(pos)) {
                // Close compression wrappers cleanly, but do not commit into RegionFile.
                try {
                    Method flush = real.getClass().getMethod("flush");
                    flush.invoke(real);
                } catch (ReflectiveOperationException ignored) {
                    // Best-effort flush on test wrapper.
                }
                assertNotNull(region);
                return;
            }
            real.close();
        }
    }

    private static CompoundTag makePayload(String marker, int paddingBytes) {
        CompoundTag tag = new CompoundTag();
        tag.putString("marker", marker);
        tag.put("pad", new ByteArrayTag(new byte[paddingBytes]));
        return tag;
    }

    private static CompoundTag failingTag(Throwable toThrow) {
        CompoundTag tag = new CompoundTag();
        tag.putString("header", "partial");
        tag.put("boom", new CompoundTag() {
            @Override
            public void write(DataOutput out) throws IOException {
                if (toThrow instanceof IOException io) {
                    throw io;
                }
                if (toThrow instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (toThrow instanceof Error error) {
                    throw error;
                }
                throw new RuntimeException(toThrow);
            }
        });
        return tag;
    }
}
