package dev.hoyin1600p.vhaccelerator.storagefix;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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
    void unguardedControlCorruptsPreviousChunkWhileAbortGuardDiscardsAndPreserves(@TempDir Path tempDir)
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

        // Guarded across DEFLATE, GZIP, and NONE using a real RegionFile subclass so the full
        // compression wrapper close() -> ChunkBuffer.close() -> RegionFile.write() chain executes.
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

            try (AbortAwareRegionFile region = new AbortAwareRegionFile(mca, dir, version, false)) {
                writeGuarded(region, pos, makePayload("good-v1", 2048));
                writeGuarded(region, adjacent, makePayload("adjacent", 512));
                assertEquals(0, region.discarded.get());

                // 4 failing writes on existing chunk + 1 on absent chunk = 5 discarded commits.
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

                assertEquals(5, region.discarded.get(), "every aborted write must reach and cancel RegionFile.write");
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
                assertEquals(5, region.discarded.get());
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
    void discardStateIsScopedToExactRegionFileAndSupportsNestedNormalCloses(@TempDir Path tempDir)
            throws Exception {
        Path dirA = tempDir.resolve("dimA");
        Path dirB = tempDir.resolve("dimB");
        Files.createDirectories(dirA);
        Files.createDirectories(dirB);
        ChunkPos sharedPos = new ChunkPos(1, 1);

        try (AbortAwareRegionFile regionA = new AbortAwareRegionFile(
                     dirA.resolve("r.0.0.mca"), dirA, RegionFileVersion.VERSION_NONE, false);
             AbortAwareRegionFile regionB = new AbortAwareRegionFile(
                     dirB.resolve("r.0.0.mca"), dirB, RegionFileVersion.VERSION_NONE, false)) {
            writeGuarded(regionA, sharedPos, makePayload("a-good", 128));
            writeGuarded(regionB, sharedPos, makePayload("b-initial", 128));

            // Abort regionA at (1, 1), and inside regionA's close trigger:
            // 1. A legitimate write to regionB at the SAME ChunkPos (1, 1).
            // 2. A nested normal write to regionA at the SAME ChunkPos (1, 1).
            AtomicBoolean regionBNotDiscarded = new AtomicBoolean(false);
            AtomicBoolean outerStillActiveAfterNested = new AtomicBoolean(false);
            DataOutputStream outerStream = new DataOutputStream(new ByteArrayOutputStream() {
                @Override
                public void close() throws IOException {
                    assertTrue(RegionFileWriteAbort.isDiscardingWrite(regionA, sharedPos),
                            "outer abort frame must be active for (regionA, (1, 1))");
                    regionBNotDiscarded.set(!RegionFileWriteAbort.isDiscardingWrite(regionB, sharedPos));
                    writeGuarded(regionB, sharedPos, makePayload("b-nested", 128));
                    // Nested normal close on regionA must push pass-through and commit.
                    writeGuarded(regionA, sharedPos, makePayload("a-nested-normal", 128));
                    // After nested normal close finishes, outer abort frame is still active on top.
                    outerStillActiveAfterNested.set(RegionFileWriteAbort.isDiscardingWrite(regionA, sharedPos));
                }
            });
            RegionFileWriteAbort.bindRegionForTest(outerStream, regionA);
            outerStream.writeByte(1);
            assertThrows(ConcurrentModificationException.class,
                    () -> RegionFileWriteAbort.writeTrackingAbort(
                            failingTag(new ConcurrentModificationException("abort-callback")),
                            outerStream
                    ));
            RegionFileWriteAbort.closeCheckingAbort(outerStream, sharedPos);

            assertTrue(regionBNotDiscarded.get(), "same ChunkPos on a different RegionFile must not be discarded");
            assertTrue(outerStillActiveAfterNested.get(), "outer abort frame must remain after nested close");
            assertEquals(0, regionB.discarded.get());
            assertEquals(0, regionA.discarded.get(), "nested normal write on regionA must commit");

            try (DataInputStream inB = regionB.getChunkDataInputStream(sharedPos)) {
                assertNotNull(inB);
                assertEquals("b-nested", NbtIo.read(inB).getString("marker"));
            }
            try (DataInputStream inA = regionA.getChunkDataInputStream(sharedPos)) {
                assertNotNull(inA);
                assertEquals("a-nested-normal", NbtIo.read(inA).getString("marker"));
            }
            assertFalse(RegionFileWriteAbort.hasActiveThreadState());
        }
    }

    @Test
    void secondaryCloseFailureIsSuppressedAndOriginalExceptionStaysPrimary() {
        ConcurrentModificationException primary = new ConcurrentModificationException("primary");
        IOException closeFailure = new IOException("close-boom");
        ChunkPos pos = new ChunkPos(7, 8);

        DataOutputStream stream = new DataOutputStream(new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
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
        assertFalse(RegionFileWriteAbort.hasActiveThreadState());
    }

    @Test
    void abortedDeflaterStreamStillEndsNativeDeflater(@TempDir Path tempDir) throws Exception {
        Path mca = tempDir.resolve("r.0.0.mca");
        ChunkPos pos = new ChunkPos(3, 4);
        try (AbortAwareRegionFile region = new AbortAwareRegionFile(
                mca, tempDir, RegionFileVersion.VERSION_DEFLATE, false)) {
            Deflater[] ownedDeflater = new Deflater[1];
            AtomicBoolean sawDiscard = new AtomicBoolean(false);
            DeflaterOutputStream deflaterStream = new DeflaterOutputStream(new ByteArrayOutputStream() {
                @Override
                public void close() {
                    sawDiscard.set(RegionFileWriteAbort.isDiscardingWrite(region, pos));
                }
            }) {
                {
                    ownedDeflater[0] = this.def;
                }
            };
            DataOutputStream out = new DataOutputStream(deflaterStream);

            assertThrows(
                    ConcurrentModificationException.class,
                    () -> RegionFileWriteAbort.writeTrackingAbort(
                            failingTag(new ConcurrentModificationException("boom")),
                            out
                    )
            );
            RegionFileWriteAbort.closeCheckingAbort(out, pos);

            // JDK 17 marks a closed Deflater with zsRef == 0 and throws NullPointerException on use.
            assertThrows(NullPointerException.class, () -> ownedDeflater[0].deflate(new byte[16]));
            assertFalse(sawDiscard.get(), "unbound stream must not match unrelated RegionFile");
            assertFalse(RegionFileWriteAbort.hasActiveThreadState());
        }
    }

    @Test
    void oversizedExternalChunkAbortLeavesExistingExternalChunkIntact(@TempDir Path tempDir) throws Exception {
        Path mca = tempDir.resolve("r.0.0.mca");
        ChunkPos pos = new ChunkPos(5, 6);
        try (AbortAwareRegionFile region = new AbortAwareRegionFile(
                mca, tempDir, RegionFileVersion.VERSION_NONE, false)) {
            writeGuarded(region, pos, makePayload("external-good", 1_100_000));
            Path externalFile = tempDir.resolve("c.5.6.mcc");
            assertTrue(Files.exists(externalFile), "oversized uncompressed chunk should write .mcc");

            assertInstanceOf(
                    ConcurrentModificationException.class,
                    runGuarded(region, pos, failingTag(new ConcurrentModificationException("external-cme")))
            );
            assertEquals(1, region.discarded.get());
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
                RegionFileWriteAbort.closeCheckingAbort(out, pos);
            } catch (Throwable suppressed) {
                failure.addSuppressed(suppressed);
            }
            throw failure;
        }
        RegionFileWriteAbort.closeCheckingAbort(out, pos);
    }

    private static Throwable runGuarded(AbortAwareRegionFile region, ChunkPos pos, CompoundTag tag)
            throws IOException {
        DataOutputStream out = RegionFileWriteAbort.openTrackedStream(region, pos);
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

    private static final class AbortAwareRegionFile extends RegionFile {
        final AtomicInteger discarded = new AtomicInteger();

        AbortAwareRegionFile(Path file, Path externalDir, RegionFileVersion version, boolean sync)
                throws IOException {
            super(file, externalDir, version, sync);
        }

        @Override
        protected synchronized void write(ChunkPos pos, ByteBuffer data) throws IOException {
            if (RegionFileWriteAbort.isDiscardingWrite(this, pos)) {
                this.discarded.incrementAndGet();
                return;
            }
            super.write(pos, data);
        }
    }
}
