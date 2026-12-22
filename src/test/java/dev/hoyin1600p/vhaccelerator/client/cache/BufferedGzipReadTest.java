package dev.hoyin1600p.vhaccelerator.client.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class BufferedGzipReadTest {
    private static final int RECORDS = 20_000;

    @Test
    void bufferingKeepsPayloadsIdenticalWithFarFewerInflaterReads() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(bytes))) {
            for (int index = 0; index < RECORDS; index++) {
                output.writeInt(index);
                output.writeUTF("minecraft:block/entry_" + index);
            }
        }

        CountingInputStream direct = inflater(bytes.toByteArray());
        List<String> unbuffered = readRecords(direct);
        CountingInputStream underlying = inflater(bytes.toByteArray());
        List<String> buffered = readRecords(new BufferedInputStream(underlying, 65_536));

        assertEquals(unbuffered, buffered);
        assertEquals(RECORDS, buffered.size());
        assertTrue(underlying.reads * 100 < direct.reads,
                underlying.reads + " buffered vs " + direct.reads + " direct reads");
    }

    private static CountingInputStream inflater(byte[] compressed) throws IOException {
        return new CountingInputStream(
                new GZIPInputStream(new ByteArrayInputStream(compressed), 8_192));
    }

    private static List<String> readRecords(InputStream source) throws IOException {
        try (DataInputStream input = new DataInputStream(source)) {
            List<String> records = new ArrayList<>(RECORDS);
            for (int index = 0; index < RECORDS; index++) {
                records.add(input.readInt() + "=" + input.readUTF());
            }
            assertEquals(-1, input.read(), "No trailing data");
            return records;
        }
    }

    private static final class CountingInputStream extends FilterInputStream {
        private long reads;

        private CountingInputStream(InputStream source) {
            super(source);
        }

        @Override
        public int read() throws IOException {
            reads++;
            return super.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            reads++;
            return super.read(buffer, offset, length);
        }
    }
}
