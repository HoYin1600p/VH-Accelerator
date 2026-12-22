package dev.hoyin1600p.vhaccelerator.backport.modernfix.dfu;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.DataFixerUpper;
import com.mojang.datafixers.types.Type;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class DfuIdleBlasterTest {
    private final AtomicLong now = new AtomicLong();
    private final AtomicInteger clears = new AtomicInteger();
    private final DfuIdleBlaster blaster =
            new DfuIdleBlaster(100, now::get, clears::incrementAndGet);

    @Test
    void neverUsedNeverClears() {
        now.set(1_000);

        assertFalse(blaster.clearIfIdle());
        assertEquals(0, clears.get());
    }

    @Test
    void clearsOncePerIdlePeriod() {
        blaster.touch();
        now.set(99);
        assertFalse(blaster.clearIfIdle());

        now.set(100);
        assertTrue(blaster.clearIfIdle());
        now.set(500);
        assertFalse(blaster.clearIfIdle());
        assertEquals(1, clears.get());

        blaster.touch();
        now.set(600);
        assertTrue(blaster.clearIfIdle());
        assertEquals(2, clears.get());
    }

    @Test
    void useRestartsTheIdleTimer() {
        blaster.touch();
        now.set(90);
        blaster.touch();
        now.set(150);

        assertFalse(blaster.clearIfIdle());
        now.set(190);
        assertTrue(blaster.clearIfIdle());
    }

    @Test
    void onlyThreadSafeMapsAreCleared() {
        assertNull(DfuIdleBlaster.threadSafeMap(Holder.class, "plain", new Holder()));
        assertNotNull(DfuIdleBlaster.threadSafeMap(Holder.class, "concurrent", new Holder()));
        assertNull(DfuIdleBlaster.threadSafeMap(Holder.class, "absent", new Holder()));
    }

    /** Fails if the bundled DataFixerUpper no longer has the layout the clearer expects. */
    @Test
    void bundledDataFixerUpperLayoutResolves() {
        assertNotNull(DfuIdleBlaster.threadSafeMap(Type.class, "REWRITE_CACHE", null));
        assertDoesNotThrow(() -> DataFixerUpper.class.getDeclaredField("rules"));
    }

    private static final class Holder {
        final Map<String, String> plain = new HashMap<>();
        final Map<String, String> concurrent = new ConcurrentHashMap<>();
    }
}
