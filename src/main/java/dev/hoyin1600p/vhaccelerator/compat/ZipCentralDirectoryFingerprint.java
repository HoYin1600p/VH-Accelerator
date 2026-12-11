package dev.hoyin1600p.vhaccelerator.compat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.zip.CRC32C;

/**
 * Computes a fast, fail-closed fingerprint of a standard ZIP/JAR archive's Central Directory.
 *
 * <p>The ZIP Central Directory contains every entry's name, CRC-32, compressed size, and
 * uncompressed size. Hashing those raw bytes with hardware-accelerated {@link CRC32C} detects any
 * changed class or resource inside a JAR without decompressing entries, even when a swapped JAR
 * keeps the exact same filename, version string, file size, and modification timestamp.</p>
 *
 * <p>Returns {@code null} for non-regular files, non-default file systems, ZIP64 archives,
 * missing/corrupt End of Central Directory (EOCD) records, or I/O errors so callers fail closed
 * and avoid caching.</p>
 */
public final class ZipCentralDirectoryFingerprint {
    private static final int EOCD_MIN_SIZE = 22;
    private static final int MAX_COMMENT_LENGTH = 65_535;
    private static final int EOCD_SIGNATURE = 0x06054B50;
    private static final int CD_FILE_HEADER_SIGNATURE = 0x02014B50;
    private static final int CD_MIN_HEADER_SIZE = 46;
    private static final int ZIP64_MAGIC_COUNT = 0xFFFF;
    private static final long ZIP64_MAGIC_OFFSET = 0xFFFF_FFFFL;
    private static final int READ_CHUNK_SIZE = 64 * 1024;

    private ZipCentralDirectoryFingerprint() {
    }

    /**
     * Computes the Central Directory fingerprint for {@code path}, or returns {@code null} if
     * the file cannot be safely fingerprinted as a standard non-ZIP64 archive.
     */
    public static String compute(Path path) {
        if (path == null || path.getFileSystem() != FileSystems.getDefault()) {
            return null;
        }
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            long fileSize = channel.size();
            if (fileSize < EOCD_MIN_SIZE) {
                return null;
            }

            int tailSize = (int) Math.min(fileSize, EOCD_MIN_SIZE + MAX_COMMENT_LENGTH);
            long tailStart = fileSize - tailSize;
            byte[] tail = readFully(channel, tailStart, tailSize);
            if (tail == null) {
                return null;
            }

            int eocdPos = findEocdOffset(tail);
            if (eocdPos < 0) {
                return null;
            }

            ByteBuffer eocd = ByteBuffer.wrap(tail, eocdPos, EOCD_MIN_SIZE)
                    .slice()
                    .order(ByteOrder.LITTLE_ENDIAN);
            int diskNumber = Short.toUnsignedInt(eocd.getShort(4));
            int cdStartDisk = Short.toUnsignedInt(eocd.getShort(6));
            int entriesOnDisk = Short.toUnsignedInt(eocd.getShort(8));
            int totalEntries = Short.toUnsignedInt(eocd.getShort(10));
            long cdSize = Integer.toUnsignedLong(eocd.getInt(12));
            long cdOffset = Integer.toUnsignedLong(eocd.getInt(16));
            int commentLength = Short.toUnsignedInt(eocd.getShort(20));

            // Fail closed on multi-disk archives, ZIP64 markers, or inconsistent EOCD bounds.
            if (diskNumber != 0 || cdStartDisk != 0
                    || entriesOnDisk == ZIP64_MAGIC_COUNT
                    || totalEntries == ZIP64_MAGIC_COUNT
                    || entriesOnDisk != totalEntries
                    || cdSize == ZIP64_MAGIC_OFFSET
                    || cdOffset == ZIP64_MAGIC_OFFSET) {
                return null;
            }
            if (eocdPos + EOCD_MIN_SIZE + commentLength != tail.length) {
                return null;
            }
            long eocdFileOffset = tailStart + eocdPos;
            // Require the Central Directory to sit directly before the EOCD (rejecting prepended
            // self-extracting stubs or misaligned offsets, since ZIP64 is already rejected above).
            if (cdOffset > eocdFileOffset || cdSize != eocdFileOffset - cdOffset) {
                return null;
            }
            if (totalEntries > 0) {
                if (cdSize < CD_MIN_HEADER_SIZE) {
                    return null;
                }
                byte[] cdHeader = readFully(channel, cdOffset, 4);
                if (cdHeader == null) {
                    return null;
                }
                int cdSig = ByteBuffer.wrap(cdHeader).order(ByteOrder.LITTLE_ENDIAN).getInt(0);
                if (cdSig != CD_FILE_HEADER_SIGNATURE) {
                    return null;
                }
            } else if (cdSize != 0) {
                return null;
            }

            CRC32C crc = new CRC32C();
            ByteBuffer chunk = ByteBuffer.allocate((int) Math.min(READ_CHUNK_SIZE, Math.max(1L, cdSize)));
            long pos = cdOffset;
            long remaining = cdSize;
            while (remaining > 0) {
                chunk.clear();
                if (remaining < chunk.capacity()) {
                    chunk.limit((int) remaining);
                }
                int read = channel.read(chunk, pos);
                if (read <= 0) {
                    return null;
                }
                chunk.flip();
                crc.update(chunk);
                pos += read;
                remaining -= read;
            }

            return "v1:" + cdOffset + ":" + cdSize + ":" + totalEntries + ":" + Long.toHexString(crc.getValue());
        } catch (IOException | RuntimeException failure) {
            return null;
        }
    }

    private static int findEocdOffset(byte[] tail) {
        for (int i = tail.length - EOCD_MIN_SIZE; i >= 0; i--) {
            if (tail[i] == (byte) 0x50
                    && tail[i + 1] == (byte) 0x4B
                    && tail[i + 2] == (byte) 0x05
                    && tail[i + 3] == (byte) 0x06) {
                int commentLen = Byte.toUnsignedInt(tail[i + 20])
                        | (Byte.toUnsignedInt(tail[i + 21]) << 8);
                if (i + EOCD_MIN_SIZE + commentLen == tail.length) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static byte[] readFully(FileChannel channel, long position, int length) throws IOException {
        byte[] data = new byte[length];
        ByteBuffer buffer = ByteBuffer.wrap(data);
        long pos = position;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, pos);
            if (read <= 0) {
                return null;
            }
            pos += read;
        }
        return data;
    }
}
