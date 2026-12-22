package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class ScopedRefmapIndexTest {
    private static final String MIXIN = "dev/hoyin1600p/vhaccelerator/mixin/ExampleMixin";
    private static final String FOREIGN = "com/example/OtherMixin";
    private static final String REFMAP = "{\"mappings\":{\"" + MIXIN
            + "\":{\"tick\":\"m_1_\",\"load\":\"m_2_\"},\"" + FOREIGN
            + "\":{\"tick\":\"m_3_\"}},\"data\":{}}";

    private final AtomicInteger opened = new AtomicInteger();

    private Supplier<InputStream> source(String json) {
        return () -> {
            opened.incrementAndGet();
            return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
        };
    }

    private ScopedRefmapIndex index(String json) {
        return new ScopedRefmapIndex(true, source(json), ScopedRefmapIndex.MAX_ENTRIES);
    }

    @Test
    void offByDefaultAndNeverOpensTheRefmap() {
        assertTrue(new ScopedRefmapIndex(source(REFMAP)).lookup(MIXIN, "tick").isEmpty());
        assertEquals(0, opened.get());
    }

    @Test
    void looksUpEitherClassNameFormAndParsesOnce() {
        ScopedRefmapIndex index = index(REFMAP);

        assertEquals("m_1_", index.lookup(MIXIN, "tick").orElseThrow());
        assertEquals("m_2_", index.lookup(MIXIN.replace('/', '.'), "load").orElseThrow());
        assertTrue(index.lookup(MIXIN, "absent").isEmpty());
        assertEquals(1, opened.get());
    }

    @Test
    void foreignMixinsAreNotIndexed() {
        assertTrue(index(REFMAP).lookup(FOREIGN, "tick").isEmpty());
    }

    @Test
    void damagedOrMissingRefmapIsEmpty() {
        for (String json : new String[] {"", "{", "[]", "{}", "{\"mappings\":{\"" + MIXIN + "\":1}}"}) {
            assertTrue(index(json).lookup(MIXIN, "tick").isEmpty(), json);
        }
        assertTrue(new ScopedRefmapIndex(true, () -> null, 10).lookup(MIXIN, "tick").isEmpty());
    }

    @Test
    void refmapOverTheEntryLimitIsEmpty() {
        assertTrue(new ScopedRefmapIndex(true, source(REFMAP), 1).lookup(MIXIN, "tick").isEmpty());
    }
}
