package dev.hoyin1600p.vhaccelerator.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.CorruptedFrameException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class VarIntSupportTest {

    @Test
    void varIntSizeAndEncodingMatchVanillaAcrossAllBoundariesAndRandomInts() {
        int[] boundaries = new int[] {
                0, 1, 2, 63, 64, 126, 127, 128, 129,
                255, 256, 16382, 16383, 16384, 16385,
                2097150, 2097151, 2097152, 2097153,
                268435454, 268435455, 268435456, 268435457,
                Integer.MAX_VALUE - 1, Integer.MAX_VALUE,
                -1, -2, -127, -128, -129, -16384, -2097152,
                Integer.MIN_VALUE + 1, Integer.MIN_VALUE
        };

        for (int v : boundaries) {
            assertMatchesVanilla(v);
        }

        Random rng = new Random(0xC0FFEE_10L);
        for (int i = 0; i < 100_000; i++) {
            int value = switch (i % 5) {
                case 0 -> rng.nextInt(128);
                case 1 -> 128 + rng.nextInt(16384 - 128);
                case 2 -> 16384 + rng.nextInt(2097152 - 16384);
                case 3 -> 2097152 + rng.nextInt(268435456 - 2097152);
                default -> rng.nextInt();
            };
            assertMatchesVanilla(value);
        }
    }

    private static void assertMatchesVanilla(int value) {
        int expectedSize = FriendlyByteBuf.getVarIntSize(value);
        assertEquals(expectedSize, VarIntSupport.getVarIntSize(value), "Size mismatch for " + value);

        ByteBuf vanillaRaw = Unpooled.buffer(8);
        ByteBuf fastRaw = Unpooled.buffer(8);
        try {
            FriendlyByteBuf vanillaBuf = new FriendlyByteBuf(vanillaRaw);
            vanillaBuf.writeVarInt(value);
            VarIntSupport.writeVarInt(fastRaw, value);

            assertEquals(expectedSize, fastRaw.readableBytes(), "Written byte count mismatch for " + value);
            byte[] expectedBytes = new byte[vanillaRaw.readableBytes()];
            byte[] actualBytes = new byte[fastRaw.readableBytes()];
            vanillaRaw.getBytes(0, expectedBytes);
            fastRaw.getBytes(0, actualBytes);
            assertArrayEquals(expectedBytes, actualBytes, "Encoded bytes mismatch for " + value);

            int decoded = new FriendlyByteBuf(fastRaw).readVarInt();
            assertEquals(value, decoded, "Round-trip decode mismatch for " + value);
        } finally {
            vanillaRaw.release();
            fastRaw.release();
        }
    }

    @Test
    void frameCodecHandlesAllHeaderSizesTrickleStreamsAndCoalescedPackets() {
        int[] payloadSizes = new int[] {0, 1, 7, 127, 128, 1024, 16383, 16384, 24576};
        Random rng = new Random(0xFA12E_21L);

        ByteBuf stream = Unpooled.buffer();
        List<byte[]> expectedPayloads = new ArrayList<>();
        try {
            for (int size : payloadSizes) {
                byte[] payload = new byte[size];
                rng.nextBytes(payload);
                expectedPayloads.add(payload);

                ByteBuf msg = Unpooled.wrappedBuffer(payload);
                try {
                    VarIntSupport.encodeVarInt21Frame(msg, stream);
                } finally {
                    msg.release();
                }
            }

            // Feed stream 1 byte at a time to exercise incomplete-header & incomplete-body resets.
            ByteBuf trickle = Unpooled.buffer();
            List<Object> decoded = new ArrayList<>();
            try {
                while (stream.isReadable()) {
                    trickle.writeByte(stream.readByte());
                    VarIntSupport.decodeVarInt21Frame(trickle, decoded);
                }
                assertEquals(expectedPayloads.size(), decoded.size());
                assertEquals(0, trickle.readableBytes());
                for (int i = 0; i < expectedPayloads.size(); i++) {
                    ByteBuf frame = (ByteBuf) decoded.get(i);
                    try {
                        byte[] actual = new byte[frame.readableBytes()];
                        frame.readBytes(actual);
                        assertArrayEquals(expectedPayloads.get(i), actual, "Payload mismatch at index " + i);
                    } finally {
                        frame.release();
                    }
                }
            } finally {
                trickle.release();
            }
        } finally {
            stream.release();
        }
    }

    @Test
    void frameCodecRejectsOverlongHeadersAndPayloads() {
        ByteBuf corrupted = Unpooled.wrappedBuffer(new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, 0x01});
        List<Object> out = new ArrayList<>();
        try {
            CorruptedFrameException ex = assertThrows(
                    CorruptedFrameException.class,
                    () -> VarIntSupport.decodeVarInt21Frame(corrupted, out)
            );
            assertTrue(ex.getMessage().contains("21-bit"));
            assertTrue(out.isEmpty());
        } finally {
            corrupted.release();
        }

        // 2^21 bytes requires a 4-byte VarInt header, exceeding Varint21LengthFieldPrepender's 3-byte cap.
        ByteBuf oversized = Unpooled.buffer(1 << 21);
        ByteBuf encoded = Unpooled.buffer(16);
        try {
            oversized.writerIndex(1 << 21);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> VarIntSupport.encodeVarInt21Frame(oversized, encoded)
            );
        } finally {
            oversized.release();
            encoded.release();
        }
    }
}
