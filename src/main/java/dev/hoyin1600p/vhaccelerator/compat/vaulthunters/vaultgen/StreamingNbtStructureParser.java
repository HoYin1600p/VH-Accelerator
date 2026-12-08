package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import java.io.DataInput;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;

/**
 * Pure-Minecraft/Java streaming binary NBT decoder for Minecraft/Vault Hunters structure
 * {@code .nbt} files.
 *
 * <p>Reads the compressed stream with an 8 KiB GZIP buffer and an unsynchronized 8 KiB buffered
 * {@link DataInput}, decoding the hot {@code "blocks"} list directly into compact primitive
 * parallel arrays ({@code stateIds}, {@code posX}, {@code posY}, {@code posZ}, {@code hasPos})
 * and a lazily allocated {@code CompoundTag[]} only when block entity NBT is present. This avoids
 * allocating millions of short-lived {@link CompoundTag}, {@link ListTag}, {@code IntTag}, and
 * interned key-map entries per vault.</p>
 *
 * <p>Small top-level sections ({@code "palette"}, {@code "palettes"}, {@code "entities"}) and
 * optional per-block {@code "nbt"} payloads delegate directly to vanilla {@link ListTag#TYPE} and
 * {@link CompoundTag#TYPE} for 100% fidelity. Any unexpected NBT layout returns {@code null} so
 * the caller can fall back cleanly to vanilla {@code NbtIo.readCompressed}.</p>
 */
public final class StreamingNbtStructureParser {
    public static final int MISSING_STATE = Integer.MIN_VALUE;

    private static final int GZIP_BUFFER_SIZE = 8192;
    private static final int READ_BUFFER_SIZE = 8192;
    private static final int MAX_SKIP_DEPTH = 512;

    private static final int TAG_END = 0;
    private static final int TAG_BYTE = 1;
    private static final int TAG_SHORT = 2;
    private static final int TAG_INT = 3;
    private static final int TAG_LONG = 4;
    private static final int TAG_FLOAT = 5;
    private static final int TAG_DOUBLE = 6;
    private static final int TAG_BYTE_ARRAY = 7;
    private static final int TAG_STRING = 8;
    private static final int TAG_LIST = 9;
    private static final int TAG_COMPOUND = 10;
    private static final int TAG_INT_ARRAY = 11;
    private static final int TAG_LONG_ARRAY = 12;

    private StreamingNbtStructureParser() {
    }

    public record ParsedStructure(
            int sizeX,
            int sizeY,
            int sizeZ,
            ListTag palette,
            boolean multiplePalettes,
            ListTag entities,
            int blockCount,
            int[] stateIds,
            int[] posX,
            int[] posY,
            int[] posZ,
            boolean[] hasPos,
            CompoundTag[] blockNbts) {
    }

    /**
     * Parses a GZIP-compressed structure {@code .nbt} stream.
     *
     * @return the decoded structure, or {@code null} if an unexpected NBT layout requires fallback
     *     to vanilla {@code NbtIo.readCompressed}.
     */
    public static ParsedStructure parseCompressed(InputStream rawStream) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(rawStream, GZIP_BUFFER_SIZE)) {
            return parseUncompressed(new UnsyncBufferedDataInput(gzip, READ_BUFFER_SIZE));
        }
    }

    /**
     * Parses an already-decompressed binary NBT structure stream.
     */
    static ParsedStructure parseUncompressed(UnsyncBufferedDataInput in) throws IOException {
        int rootType = in.readUnsignedByte();
        if (rootType != TAG_COMPOUND) {
            return null;
        }
        // Skip root compound name (usually empty string).
        int rootNameLen = in.readUnsignedShort();
        if (rootNameLen > 0) {
            in.skipFully(rootNameLen);
        }

        int sizeX = 0;
        int sizeY = 0;
        int sizeZ = 0;
        ListTag palette = null;
        ListTag palettes = null;
        ListTag entities = null;
        int blockCount = 0;
        int[] stateIds = null;
        int[] posX = null;
        int[] posY = null;
        int[] posZ = null;
        boolean[] hasPos = null;
        CompoundTag[] blockNbts = null;

        byte[] keyScratch = new byte[64];

        while (true) {
            int tagType = in.readUnsignedByte();
            if (tagType == TAG_END) {
                break;
            }
            String key = in.readUTF();
            if (tagType == TAG_LIST && "blocks".equals(key)) {
                int elemType = in.readUnsignedByte();
                int count = in.readInt();
                if (count < 0) {
                    return null;
                }
                if (count == 0) {
                    blockCount = 0;
                    stateIds = new int[0];
                    posX = new int[0];
                    posY = new int[0];
                    posZ = new int[0];
                    hasPos = new boolean[0];
                    blockNbts = null;
                    continue;
                }
                if (elemType != TAG_COMPOUND) {
                    return null;
                }
                blockCount = count;
                stateIds = new int[count];
                posX = new int[count];
                posY = new int[count];
                posZ = new int[count];
                hasPos = new boolean[count];
                blockNbts = null;

                for (int i = 0; i < count; i++) {
                    int state = MISSING_STATE;
                    boolean foundPos = false;
                    int px = 0;
                    int py = 0;
                    int pz = 0;
                    CompoundTag blockNbt = null;

                    while (true) {
                        int fieldType = in.readUnsignedByte();
                        if (fieldType == TAG_END) {
                            break;
                        }
                        int keyLen = in.readUnsignedShort();
                        if (keyLen == 5 && fieldType == TAG_INT) {
                            in.readFully(keyScratch, 0, 5);
                            if (keyScratch[0] == 's'
                                    && keyScratch[1] == 't'
                                    && keyScratch[2] == 'a'
                                    && keyScratch[3] == 't'
                                    && keyScratch[4] == 'e') {
                                state = in.readInt();
                                continue;
                            }
                            skipTag(in, fieldType, 0);
                            continue;
                        }
                        if (keyLen == 3 && (fieldType == TAG_LIST || fieldType == TAG_COMPOUND)) {
                            in.readFully(keyScratch, 0, 3);
                            if (fieldType == TAG_LIST
                                    && keyScratch[0] == 'p'
                                    && keyScratch[1] == 'o'
                                    && keyScratch[2] == 's') {
                                int posElemType = in.readUnsignedByte();
                                int posLen = in.readInt();
                                if (posLen < 0) {
                                    return null;
                                }
                                if (posLen == 0) {
                                    px = 0;
                                    py = 0;
                                    pz = 0;
                                    foundPos = true;
                                } else if (posElemType == TAG_INT) {
                                    px = in.readInt();
                                    py = posLen >= 2 ? in.readInt() : 0;
                                    pz = posLen >= 3 ? in.readInt() : 0;
                                    if (posLen > 3) {
                                        in.skipFully((long) (posLen - 3) * 4L);
                                    }
                                    foundPos = true;
                                } else {
                                    // Non-int pos list: vanilla getList("pos", 3) returns empty list -> (0,0,0).
                                    skipListPayload(in, posElemType, posLen, 1);
                                    px = 0;
                                    py = 0;
                                    pz = 0;
                                    foundPos = true;
                                }
                                continue;
                            }
                            if (fieldType == TAG_COMPOUND
                                    && keyScratch[0] == 'n'
                                    && keyScratch[1] == 'b'
                                    && keyScratch[2] == 't') {
                                blockNbt = CompoundTag.TYPE.load(in, 0, NbtAccounter.UNLIMITED);
                                continue;
                            }
                            skipTag(in, fieldType, 0);
                            continue;
                        }
                        if (keyLen > 0) {
                            in.skipFully(keyLen);
                        }
                        skipTag(in, fieldType, 0);
                    }

                    stateIds[i] = state;
                    posX[i] = px;
                    posY[i] = py;
                    posZ[i] = pz;
                    hasPos[i] = foundPos;
                    if (blockNbt != null) {
                        if (blockNbts == null) {
                            blockNbts = new CompoundTag[count];
                        }
                        blockNbts[i] = blockNbt;
                    }
                }
            } else if (tagType == TAG_LIST && "size".equals(key)) {
                int elemType = in.readUnsignedByte();
                int len = in.readInt();
                if (len < 0) {
                    return null;
                }
                if (len == 0) {
                    sizeX = 0;
                    sizeY = 0;
                    sizeZ = 0;
                } else if (elemType == TAG_INT) {
                    sizeX = in.readInt();
                    sizeY = len >= 2 ? in.readInt() : 0;
                    sizeZ = len >= 3 ? in.readInt() : 0;
                    if (len > 3) {
                        in.skipFully((long) (len - 3) * 4L);
                    }
                } else {
                    skipListPayload(in, elemType, len, 0);
                }
            } else if (tagType == TAG_LIST && "palette".equals(key)) {
                palette = ListTag.TYPE.load(in, 0, NbtAccounter.UNLIMITED);
            } else if (tagType == TAG_LIST && "palettes".equals(key)) {
                palettes = ListTag.TYPE.load(in, 0, NbtAccounter.UNLIMITED);
            } else if (tagType == TAG_LIST && "entities".equals(key)) {
                entities = ListTag.TYPE.load(in, 0, NbtAccounter.UNLIMITED);
            } else {
                skipTag(in, tagType, 0);
            }
        }

        boolean multiplePalettes = false;
        ListTag effectivePalette;
        if (palettes != null) {
            multiplePalettes = true;
            effectivePalette = palettes.getList(0);
        } else if (palette != null && (palette.isEmpty() || palette.getElementType() == TAG_COMPOUND)) {
            effectivePalette = palette;
        } else {
            effectivePalette = new ListTag();
        }

        ListTag effectiveEntities = (entities != null
                && (entities.isEmpty() || entities.getElementType() == TAG_COMPOUND))
                ? entities
                : new ListTag();

        if (stateIds == null) {
            stateIds = new int[0];
            posX = new int[0];
            posY = new int[0];
            posZ = new int[0];
            hasPos = new boolean[0];
        }

        return new ParsedStructure(
                sizeX,
                sizeY,
                sizeZ,
                effectivePalette,
                multiplePalettes,
                effectiveEntities,
                blockCount,
                stateIds,
                posX,
                posY,
                posZ,
                hasPos,
                blockNbts);
    }

    private static void skipTag(UnsyncBufferedDataInput in, int tagType, int depth) throws IOException {
        if (depth > MAX_SKIP_DEPTH) {
            throw new IOException("NBT nesting depth exceeded " + MAX_SKIP_DEPTH);
        }
        switch (tagType) {
            case TAG_END -> {
                // no payload
            }
            case TAG_BYTE -> in.skipFully(1);
            case TAG_SHORT -> in.skipFully(2);
            case TAG_INT, TAG_FLOAT -> in.skipFully(4);
            case TAG_LONG, TAG_DOUBLE -> in.skipFully(8);
            case TAG_BYTE_ARRAY -> {
                int len = in.readInt();
                if (len < 0) {
                    throw new IOException("Negative byte array length: " + len);
                }
                in.skipFully(len);
            }
            case TAG_STRING -> {
                int len = in.readUnsignedShort();
                if (len > 0) {
                    in.skipFully(len);
                }
            }
            case TAG_LIST -> {
                int elemType = in.readUnsignedByte();
                int len = in.readInt();
                if (len < 0) {
                    throw new IOException("Negative list length: " + len);
                }
                skipListPayload(in, elemType, len, depth + 1);
            }
            case TAG_COMPOUND -> {
                while (true) {
                    int childType = in.readUnsignedByte();
                    if (childType == TAG_END) {
                        break;
                    }
                    int nameLen = in.readUnsignedShort();
                    if (nameLen > 0) {
                        in.skipFully(nameLen);
                    }
                    skipTag(in, childType, depth + 1);
                }
            }
            case TAG_INT_ARRAY -> {
                int len = in.readInt();
                if (len < 0) {
                    throw new IOException("Negative int array length: " + len);
                }
                in.skipFully((long) len * 4L);
            }
            case TAG_LONG_ARRAY -> {
                int len = in.readInt();
                if (len < 0) {
                    throw new IOException("Negative long array length: " + len);
                }
                in.skipFully((long) len * 8L);
            }
            default -> throw new IOException("Unknown NBT tag type: " + tagType);
        }
    }

    private static void skipListPayload(
            UnsyncBufferedDataInput in,
            int elemType,
            int len,
            int depth) throws IOException {
        if (len == 0) {
            return;
        }
        switch (elemType) {
            case TAG_END -> {
                // empty
            }
            case TAG_BYTE -> in.skipFully(len);
            case TAG_SHORT -> in.skipFully((long) len * 2L);
            case TAG_INT, TAG_FLOAT -> in.skipFully((long) len * 4L);
            case TAG_LONG, TAG_DOUBLE -> in.skipFully((long) len * 8L);
            default -> {
                for (int i = 0; i < len; i++) {
                    skipTag(in, elemType, depth);
                }
            }
        }
    }

    /**
     * Lightweight unsynchronized buffered {@link DataInput} eliminating per-byte
     * {@code BufferedInputStream} monitor acquisition and {@code DataInputStream} overhead on
     * decompressed GZIP streams.
     */
    static final class UnsyncBufferedDataInput implements DataInput {
        private final InputStream in;
        private final byte[] buf;
        private int pos;
        private int limit;

        UnsyncBufferedDataInput(InputStream in, int bufferSize) {
            this.in = in;
            this.buf = new byte[bufferSize];
        }

        private void ensureAvailable(int needed) throws IOException {
            int avail = this.limit - this.pos;
            if (avail >= needed) {
                return;
            }
            if (avail > 0) {
                System.arraycopy(this.buf, this.pos, this.buf, 0, avail);
            }
            this.pos = 0;
            this.limit = avail;
            while (this.limit < needed) {
                int read = this.in.read(this.buf, this.limit, this.buf.length - this.limit);
                if (read < 0) {
                    throw new EOFException();
                }
                this.limit += read;
            }
        }

        void skipFully(long count) throws IOException {
            long remaining = count;
            while (remaining > 0) {
                int avail = this.limit - this.pos;
                if (avail > 0) {
                    int take = (int) Math.min(avail, remaining);
                    this.pos += take;
                    remaining -= take;
                } else {
                    int read = this.in.read(this.buf, 0, this.buf.length);
                    if (read < 0) {
                        throw new EOFException();
                    }
                    this.pos = 0;
                    this.limit = read;
                }
            }
        }

        @Override
        public void readFully(byte[] b) throws IOException {
            readFully(b, 0, b.length);
        }

        @Override
        public void readFully(byte[] b, int off, int len) throws IOException {
            int remaining = len;
            int offset = off;
            while (remaining > 0) {
                int avail = this.limit - this.pos;
                if (avail <= 0) {
                    int read = this.in.read(this.buf, 0, this.buf.length);
                    if (read < 0) {
                        throw new EOFException();
                    }
                    this.pos = 0;
                    this.limit = read;
                    avail = read;
                }
                int take = Math.min(avail, remaining);
                System.arraycopy(this.buf, this.pos, b, offset, take);
                this.pos += take;
                offset += take;
                remaining -= take;
            }
        }

        @Override
        public int skipBytes(int n) throws IOException {
            if (n <= 0) {
                return 0;
            }
            int skipped = 0;
            while (skipped < n) {
                int avail = this.limit - this.pos;
                if (avail > 0) {
                    int take = Math.min(avail, n - skipped);
                    this.pos += take;
                    skipped += take;
                } else {
                    int read = this.in.read(this.buf, 0, this.buf.length);
                    if (read < 0) {
                        break;
                    }
                    this.pos = 0;
                    this.limit = read;
                }
            }
            return skipped;
        }

        @Override
        public boolean readBoolean() throws IOException {
            return readUnsignedByte() != 0;
        }

        @Override
        public byte readByte() throws IOException {
            if (this.pos >= this.limit) {
                ensureAvailable(1);
            }
            return this.buf[this.pos++];
        }

        @Override
        public int readUnsignedByte() throws IOException {
            if (this.pos >= this.limit) {
                ensureAvailable(1);
            }
            return this.buf[this.pos++] & 0xFF;
        }

        @Override
        public short readShort() throws IOException {
            ensureAvailable(2);
            int p = this.pos;
            this.pos = p + 2;
            return (short) (((this.buf[p] & 0xFF) << 8) | (this.buf[p + 1] & 0xFF));
        }

        @Override
        public int readUnsignedShort() throws IOException {
            ensureAvailable(2);
            int p = this.pos;
            this.pos = p + 2;
            return ((this.buf[p] & 0xFF) << 8) | (this.buf[p + 1] & 0xFF);
        }

        @Override
        public char readChar() throws IOException {
            return (char) readUnsignedShort();
        }

        @Override
        public int readInt() throws IOException {
            ensureAvailable(4);
            int p = this.pos;
            this.pos = p + 4;
            return ((this.buf[p] & 0xFF) << 24)
                    | ((this.buf[p + 1] & 0xFF) << 16)
                    | ((this.buf[p + 2] & 0xFF) << 8)
                    | (this.buf[p + 3] & 0xFF);
        }

        @Override
        public long readLong() throws IOException {
            ensureAvailable(8);
            int p = this.pos;
            this.pos = p + 8;
            return (((long) this.buf[p] & 0xFFL) << 56)
                    | (((long) this.buf[p + 1] & 0xFFL) << 48)
                    | (((long) this.buf[p + 2] & 0xFFL) << 40)
                    | (((long) this.buf[p + 3] & 0xFFL) << 32)
                    | (((long) this.buf[p + 4] & 0xFFL) << 24)
                    | (((long) this.buf[p + 5] & 0xFFL) << 16)
                    | (((long) this.buf[p + 6] & 0xFFL) << 8)
                    | ((long) this.buf[p + 7] & 0xFFL);
        }

        @Override
        public float readFloat() throws IOException {
            return Float.intBitsToFloat(readInt());
        }

        @Override
        public double readDouble() throws IOException {
            return Double.longBitsToDouble(readLong());
        }

        @Override
        public String readLine() throws IOException {
            throw new UnsupportedOperationException("readLine is not used by binary NBT");
        }

        @Override
        public String readUTF() throws IOException {
            return DataInputStream.readUTF(this);
        }
    }
}
