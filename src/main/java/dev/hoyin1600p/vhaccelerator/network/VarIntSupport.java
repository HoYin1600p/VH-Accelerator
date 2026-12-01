package dev.hoyin1600p.vhaccelerator.network;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.CorruptedFrameException;
import java.util.List;

/**
 * Pure-Java Krypton/Velocity VarInt encoding, size lookup, and zero-allocation
 * 21-bit length-prefixed Netty framing helpers.
 *
 * <p>Every method is bit-for-bit identical to vanilla Minecraft 1.18.2's
 * {@code FriendlyByteBuf}, {@code Varint21FrameDecoder}, and
 * {@code Varint21LengthFieldPrepender}.
 */
public final class VarIntSupport {
    /**
     * Exact VarInt encoded byte length indexed by {@link Integer#numberOfLeadingZeros(int)}.
     *
     * <p>Index {@code i} holds {@code max(1, ceil((32 - i) / 7))}:
     * 0..3 -&gt; 5 bytes, 4..10 -&gt; 4 bytes, 11..17 -&gt; 3 bytes,
     * 18..24 -&gt; 2 bytes, 25..32 -&gt; 1 byte.
     */
    private static final int[] VARINT_EXACT_BYTE_LENGTHS = new int[33];

    static {
        for (int lz = 0; lz <= 32; lz++) {
            int bits = 32 - lz;
            VARINT_EXACT_BYTE_LENGTHS[lz] = bits == 0 ? 1 : (bits + 6) / 7;
        }
    }

    private VarIntSupport() {
    }

    public static int getVarIntSize(int value) {
        return VARINT_EXACT_BYTE_LENGTHS[Integer.numberOfLeadingZeros(value)];
    }

    public static void writeVarInt(ByteBuf buf, int value) {
        if ((value & (~0 << 7)) == 0) {
            buf.writeByte(value);
        } else if ((value & (~0 << 14)) == 0) {
            int packed = ((value & 0x7F) | 0x80) << 8 | (value >>> 7);
            buf.writeShort(packed);
        } else if ((value & (~0 << 21)) == 0) {
            int packed = ((value & 0x7F) | 0x80) << 16
                    | (((value >>> 7) & 0x7F) | 0x80) << 8
                    | (value >>> 14);
            buf.writeMedium(packed);
        } else if ((value & (~0 << 28)) == 0) {
            int packed = ((value & 0x7F) | 0x80) << 24
                    | (((value >>> 7) & 0x7F) | 0x80) << 16
                    | (((value >>> 14) & 0x7F) | 0x80) << 8
                    | (value >>> 21);
            buf.writeInt(packed);
        } else {
            int packed = ((value & 0x7F) | 0x80) << 24
                    | (((value >>> 7) & 0x7F) | 0x80) << 16
                    | (((value >>> 14) & 0x7F) | 0x80) << 8
                    | (((value >>> 21) & 0x7F) | 0x80);
            buf.writeInt(packed);
            buf.writeByte(value >>> 28);
        }
    }

    public static void decodeVarInt21Frame(ByteBuf in, List<Object> out) {
        in.markReaderIndex();
        int length = 0;
        for (int shift = 0; shift < 21; shift += 7) {
            if (!in.isReadable()) {
                in.resetReaderIndex();
                return;
            }
            byte b = in.readByte();
            length |= (b & 0x7F) << shift;
            if (b >= 0) {
                if (in.readableBytes() >= length) {
                    out.add(in.readBytes(length));
                    EntityAndNetworkMetrics.recordFrameDecoded();
                } else {
                    in.resetReaderIndex();
                }
                return;
            }
        }
        throw new CorruptedFrameException("length wider than 21-bit");
    }

    public static void encodeVarInt21Frame(ByteBuf msg, ByteBuf out) {
        int readable = msg.readableBytes();
        int headerLen = getVarIntSize(readable);
        if (headerLen > 3) {
            throw new IllegalArgumentException("unable to fit " + readable + " into 3");
        }
        out.ensureWritable(headerLen + readable);
        writeVarInt(out, readable);
        out.writeBytes(msg, msg.readerIndex(), readable);
        EntityAndNetworkMetrics.recordFrameEncoded();
    }
}
