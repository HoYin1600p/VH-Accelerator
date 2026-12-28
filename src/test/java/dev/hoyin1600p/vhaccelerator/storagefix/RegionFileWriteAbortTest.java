package dev.hoyin1600p.vhaccelerator.storagefix;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.ReportedException;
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
    void unguardedControlCorruptsPreviousChunkWhileAbortGuardDiscardsExactBuffer(@TempDir Path tempDir)
            throws Exception {
        // Unguarded control: same failure without RegionFileWriteAbort corrupts the saved chunk.
        Path controlDir = tempDir.resolve("control");
        Files.createDirectories(controlDir);
        Path controlMca = controlDir.resolve("r.0.0.mca");
        ChunkPos controlPos = new ChunkPos(0, 0);
        try (RegionFile control = new RegionFile(controlMca, controlDir, RegionFileVersion.VERSION_DEFLATE, false)) {
            try (DataOutputStream out = control.getChunkDataOutputStream(controlPos)) {
                NbtIo.write(makePayload("control-good", 1024), out);
            }
            assertThrows(ConcurrentModificationException.class, () -> {
                try (DataOutputStream out = control.getChunkDataOutputStream(controlPos)) {
                    NbtIo.write(failingTag(new ConcurrentModificationException("cme")), out);
                }
            });
            try (DataInputStream in = control.getChunkDataInputStream(controlPos)) {
                assertNotNull(in);
                ReportedException reported = assertThrows(ReportedException.class, () -> NbtIo.read(in));
                assertInstanceOf(EOFException.class, reported.getCause());
            }
        }

        // Guarded across DEFLATE, GZIP, and NONE via exact ChunkBuffer identity capture and cancellation.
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
            AtomicInteger discarded = new AtomicInteger();

            try (AbortAwareRegionFile region = new AbortAwareRegionFile(mca, dir, version, false, discarded)) {
                writeGuarded(region, pos, makePayload("good-v1", 2048));
                writeGuarded(region, adjacent, makePayload("adjacent", 512));
                assertEquals(0, discarded.get());

                assertInstanceOf(ConcurrentModificationException.class,
                        runGuarded(region, pos, failingTag(new ConcurrentModificationException("cme"))));
                assertInstanceOf(IOException.class,
                        runGuarded(region, pos, failingTag(new IOException("disk glitch"))));
                assertInstanceOf(IllegalStateException.class,
                        runGuarded(region, pos, failingTag(new IllegalStateException("bug"))));
                CompoundTag oversizedUtf = new CompoundTag();
                oversizedUtf.put("tooLong", StringTag.valueOf("x".repeat(70_000)));
                assertInstanceOf(IOException.class, runGuarded(region, pos, oversizedUtf));
                assertInstanceOf(ConcurrentModificationException.class,
                        runGuarded(region, absent, failingTag(new ConcurrentModificationException("absent"))));

                assertEquals(5, discarded.get(), "every aborted write must discard its exact ChunkBuffer");
                assertFalse(RegionFileWriteAbort.hasActiveThreadState(), "ThreadLocal state must be cleared");
                assertFalse(region.hasChunk(absent));

                try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                    assertNotNull(in);
                    assertEquals("good-v1", NbtIo.read(in).getString("marker"));
                }
                try (DataInputStream in = region.getChunkDataInputStream(adjacent)) {
                    assertNotNull(in);
                    assertEquals("adjacent", NbtIo.read(in).getString("marker"));
                }

                // Subsequent valid write succeeds normally and is not discarded.
                writeGuarded(region, pos, makePayload("good-v2", 1024));
                assertEquals(5, discarded.get());
                try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                    assertNotNull(in);
                    assertEquals("good-v2", NbtIo.read(in).getString("marker"));
                }

                region.clear(pos);
                assertFalse(region.hasChunk(pos));
            }
        }
    }

    @Test
    void wrappedStreamStillAbortsCleanlyWithZeroThreadLocalLeak(@TempDir Path tempDir) throws Exception {
        Path mca = tempDir.resolve("r.0.0.mca");
        ChunkPos pos = new ChunkPos(2, 2);
        AtomicInteger discarded = new AtomicInteger();

        try (AbortAwareRegionFile region = new AbortAwareRegionFile(
                mca, tempDir, RegionFileVersion.VERSION_DEFLATE, false, discarded)) {
            writeGuarded(region, pos, makePayload("wrapped-good", 256));

            DataOutputStream opened = RegionFileWriteAbort.openTrackedStream(region, pos);
            DataOutputStream wrapped = new DataOutputStream(new FilterOutputStream(opened));
            assertThrows(ConcurrentModificationException.class,
                    () -> RegionFileWriteAbort.writeTrackingAbort(
                            failingTag(new ConcurrentModificationException("wrapped-cme")),
                            wrapped
                    ));
            RegionFileWriteAbort.closeCheckingAbort(wrapped);

            assertEquals(1, discarded.get(), "wrapped stream must still discard its ChunkBuffer");
            assertFalse(RegionFileWriteAbort.hasActiveThreadState(), "open stack must not leak on wrapper");
            try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                assertNotNull(in);
                assertEquals("wrapped-good", NbtIo.read(in).getString("marker"));
            }
        }
    }

    @Test
    void directNestedSameRegionWriteCommitsWhileOuterAbortedBufferDiscards(@TempDir Path tempDir)
            throws Exception {
        Path dirA = tempDir.resolve("dimA");
        Path dirB = tempDir.resolve("dimB");
        Files.createDirectories(dirA);
        Files.createDirectories(dirB);
        ChunkPos sharedPos = new ChunkPos(1, 1);
        AtomicInteger discardedA = new AtomicInteger();
        AtomicInteger discardedB = new AtomicInteger();

        try (AbortAwareRegionFile regionA = new AbortAwareRegionFile(
                     dirA.resolve("r.0.0.mca"), dirA, RegionFileVersion.VERSION_NONE, false, discardedA);
             AbortAwareRegionFile regionB = new AbortAwareRegionFile(
                     dirB.resolve("r.0.0.mca"), dirB, RegionFileVersion.VERSION_NONE, false, discardedB)) {
            writeGuarded(regionA, sharedPos, makePayload("a-initial", 128));
            writeGuarded(regionB, sharedPos, makePayload("b-initial", 128));

            AtomicBoolean outerBufferDiscarded = new AtomicBoolean(false);
            ByteArrayOutputStream outerRawBuffer = new ByteArrayOutputStream() {
                @Override
                public void close() throws IOException {
                    // Direct vanilla writes (bypassing RegionFileWriteAbort) on BOTH regionB
                    // and the EXACT SAME regionA instance at the SAME ChunkPos (1, 1) must commit normally.
                    try (DataOutputStream directB = regionB.getChunkDataOutputStream(sharedPos)) {
                        NbtIo.write(makePayload("b-direct-nested", 128), directB);
                    }
                    try (DataOutputStream directA = regionA.getChunkDataOutputStream(sharedPos)) {
                        NbtIo.write(makePayload("a-direct-nested", 128), directA);
                    }
                    outerBufferDiscarded.set(RegionFileWriteAbort.shouldDiscardBuffer(this));
                }
            };
            regionA.armNextCustomOuterBuffer(outerRawBuffer);
            DataOutputStream outerStream = RegionFileWriteAbort.openTrackedStream(regionA, sharedPos);
            assertThrows(ConcurrentModificationException.class,
                    () -> RegionFileWriteAbort.writeTrackingAbort(
                            failingTag(new ConcurrentModificationException("outer-cme")),
                            outerStream
                    ));
            RegionFileWriteAbort.closeCheckingAbort(outerStream);

            assertTrue(outerBufferDiscarded.get(), "outer aborted buffer must be discarded");
            assertEquals(0, discardedA.get(), "direct nested write on regionA must not inherit outer abort");
            assertEquals(0, discardedB.get(), "direct nested write on regionB must not inherit outer abort");
            assertFalse(RegionFileWriteAbort.hasActiveThreadState());

            try (DataInputStream inB = regionB.getChunkDataInputStream(sharedPos)) {
                assertNotNull(inB);
                assertEquals("b-direct-nested", NbtIo.read(inB).getString("marker"));
            }
            try (DataInputStream inA = regionA.getChunkDataInputStream(sharedPos)) {
                assertNotNull(inA);
                assertEquals("a-direct-nested", NbtIo.read(inA).getString("marker"));
            }
        }
    }

    @Test
    void secondaryCloseFailureIsSuppressedAndOriginalExceptionStaysPrimary(@TempDir Path tempDir)
            throws Exception {
        ConcurrentModificationException primary = new ConcurrentModificationException("primary");
        IOException closeFailure = new IOException("close-boom");
        ChunkPos pos = new ChunkPos(7, 8);
        AtomicBoolean sawDiscard = new AtomicBoolean(false);
        ByteArrayOutputStream rawBuffer = new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                sawDiscard.set(RegionFileWriteAbort.shouldDiscardBuffer(this));
                throw closeFailure;
            }
        };
        Throwable caught = null;
        try (CustomStreamRegionFile region = new CustomStreamRegionFile(
                tempDir.resolve("secondary.mca"), tempDir, rawBuffer, new DataOutputStream(rawBuffer))) {
            DataOutputStream stream = RegionFileWriteAbort.openTrackedStream(region, pos);
            try {
                RegionFileWriteAbort.writeTrackingAbort(failingTag(primary), stream);
            } catch (Throwable failure) {
                try {
                    RegionFileWriteAbort.closeCheckingAbort(stream);
                } catch (Throwable suppressed) {
                    failure.addSuppressed(suppressed);
                }
                caught = failure;
            }
        }

        assertSame(primary, caught);
        assertEquals(1, caught.getSuppressed().length);
        assertSame(closeFailure, caught.getSuppressed()[0]);
        assertTrue(sawDiscard.get());
        assertFalse(RegionFileWriteAbort.hasActiveThreadState());
    }

    @Test
    void abortedDeflaterStreamStillEndsNativeDeflater(@TempDir Path tempDir) throws Exception {
        ChunkPos pos = new ChunkPos(3, 4);
        Deflater[] ownedDeflater = new Deflater[1];
        AtomicBoolean sawDiscard = new AtomicBoolean(false);
        ByteArrayOutputStream rawBuffer = new ByteArrayOutputStream() {
            @Override
            public void close() {
                sawDiscard.set(RegionFileWriteAbort.shouldDiscardBuffer(this));
            }
        };
        DeflaterOutputStream deflaterStream = new DeflaterOutputStream(rawBuffer) {
            {
                ownedDeflater[0] = this.def;
            }
        };
        try (CustomStreamRegionFile region = new CustomStreamRegionFile(
                tempDir.resolve("deflater.mca"), tempDir, rawBuffer, new DataOutputStream(deflaterStream))) {
            DataOutputStream out = RegionFileWriteAbort.openTrackedStream(region, pos);
            assertThrows(
                    ConcurrentModificationException.class,
                    () -> RegionFileWriteAbort.writeTrackingAbort(
                            failingTag(new ConcurrentModificationException("boom")),
                            out
                    )
            );
            assertDoesNotThrow(() -> RegionFileWriteAbort.closeCheckingAbort(out));
        }

        // JDK 17 marks a closed Deflater with zsRef == 0 and throws NullPointerException on use.
        assertThrows(NullPointerException.class, () -> ownedDeflater[0].deflate(new byte[16]));
        assertTrue(sawDiscard.get(), "exact ChunkBuffer must be marked discarded during Deflater close");
        assertFalse(RegionFileWriteAbort.hasActiveThreadState());
    }

    @Test
    void oversizedExternalChunkAbortLeavesExistingExternalChunkIntact(@TempDir Path tempDir) throws Exception {
        Path mca = tempDir.resolve("r.0.0.mca");
        ChunkPos pos = new ChunkPos(5, 6);
        AtomicInteger discarded = new AtomicInteger();
        try (AbortAwareRegionFile region = new AbortAwareRegionFile(
                mca, tempDir, RegionFileVersion.VERSION_NONE, false, discarded)) {
            writeGuarded(region, pos, makePayload("external-good", 1_100_000));
            Path externalFile = tempDir.resolve("c.5.6.mcc");
            assertTrue(Files.exists(externalFile), "oversized uncompressed chunk should write .mcc");

            assertInstanceOf(
                    ConcurrentModificationException.class,
                    runGuarded(region, pos, failingTag(new ConcurrentModificationException("external-cme")))
            );
            assertEquals(1, discarded.get());
            assertFalse(RegionFileWriteAbort.hasActiveThreadState());

            try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                assertNotNull(in);
                assertEquals("external-good", NbtIo.read(in).getString("marker"));
            }
        }
    }

    private static void writeGuarded(AbortAwareRegionFile region, ChunkPos pos, CompoundTag tag) throws IOException {
        DataOutputStream out = RegionFileWriteAbort.openTrackedStream(region, pos);
        try {
            RegionFileWriteAbort.writeTrackingAbort(tag, out);
        } catch (Throwable failure) {
            try {
                RegionFileWriteAbort.closeCheckingAbort(out);
            } catch (Throwable suppressed) {
                failure.addSuppressed(suppressed);
            }
            throw failure;
        }
        RegionFileWriteAbort.closeCheckingAbort(out);
    }

    private static Throwable runGuarded(AbortAwareRegionFile region, ChunkPos pos, CompoundTag tag)
            throws IOException {
        DataOutputStream out = RegionFileWriteAbort.openTrackedStream(region, pos);
        try {
            RegionFileWriteAbort.writeTrackingAbort(tag, out);
        } catch (Throwable failure) {
            try {
                RegionFileWriteAbort.closeCheckingAbort(out);
            } catch (Throwable suppressed) {
                failure.addSuppressed(suppressed);
            }
            return failure;
        }
        RegionFileWriteAbort.closeCheckingAbort(out);
        return null;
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

    /**
     * Mirrors {@code RegionFileDiscardWriteMixin} + {@code RegionFileChunkBufferAbortMixin}
     * on real Forge {@code RegionFile} streams without requiring Mixin bytecode weaving.
     */
    private static final class AbortAwareRegionFile extends RegionFile {
        private final RegionFileVersion version;
        private final AtomicInteger discarded;
        private final AtomicReference<OutputStream> nextCustomOuterBuffer = new AtomicReference<>();

        AbortAwareRegionFile(
                Path file,
                Path externalDir,
                RegionFileVersion version,
                boolean sync,
                AtomicInteger discarded
        ) throws IOException {
            super(file, externalDir, version, sync);
            this.version = version;
            this.discarded = discarded;
        }

        void armNextCustomOuterBuffer(OutputStream outerBuffer) {
            this.nextCustomOuterBuffer.set(outerBuffer);
        }

        @Override
        public DataOutputStream getChunkDataOutputStream(ChunkPos pos) throws IOException {
            OutputStream customOuter = this.nextCustomOuterBuffer.getAndSet(null);
            if (customOuter != null) {
                RegionFileWriteAbort.recordChunkBuffer(customOuter);
                return new DataOutputStream(customOuter);
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(8096) {
                {
                    write(0);
                    write(0);
                    write(0);
                    write(0);
                    write(AbortAwareRegionFile.this.version.getId());
                }

                @Override
                public void close() throws IOException {
                    if (RegionFileWriteAbort.shouldDiscardBuffer(this)) {
                        AbortAwareRegionFile.this.discarded.incrementAndGet();
                        return;
                    }
                    java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(this.buf, 0, this.count);
                    bb.putInt(0, this.count - 5 + 1);
                    AbortAwareRegionFile.this.write(pos, bb);
                }
            };
            RegionFileWriteAbort.recordChunkBuffer(buffer);
            return new DataOutputStream(this.version.wrap((OutputStream) buffer));
        }
    }

    private static final class CustomStreamRegionFile extends RegionFile {
        private final OutputStream rawBuffer;
        private final DataOutputStream stream;

        CustomStreamRegionFile(Path file, Path externalDir, OutputStream rawBuffer, DataOutputStream stream)
                throws IOException {
            super(file, externalDir, RegionFileVersion.VERSION_NONE, false);
            this.rawBuffer = rawBuffer;
            this.stream = stream;
        }

        @Override
        public DataOutputStream getChunkDataOutputStream(ChunkPos pos) {
            RegionFileWriteAbort.recordChunkBuffer(this.rawBuffer);
            return this.stream;
        }
    }
}
