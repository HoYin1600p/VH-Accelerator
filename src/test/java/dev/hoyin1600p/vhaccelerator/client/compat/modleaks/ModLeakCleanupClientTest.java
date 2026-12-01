package dev.hoyin1600p.vhaccelerator.client.compat.modleaks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakFixMetrics;
import java.lang.reflect.Field;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class ModLeakCleanupClientTest {
    private static final class FakeRayTracing {
        private Object target;
    }

    @BeforeEach
    void reset() {
        ModLeakFixMetrics.resetForTest();
    }

    @Test
    void clearsNonEmptySophisticatedCacheAndTracksEntryCount() {
        ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();
        assertEquals(0, ModLeakCleanupClient.clearCacheMap(cache));
        assertEquals(0L, ModLeakFixMetrics.sophisticatedClientCacheClears());

        cache.put("a", "1");
        cache.put("b", "2");
        cache.put("c", "3");
        assertEquals(3, ModLeakCleanupClient.clearCacheMap(cache));
        assertTrue(cache.isEmpty());
        assertEquals(1L, ModLeakFixMetrics.sophisticatedClientCacheClears());
        assertEquals(3L, ModLeakFixMetrics.sophisticatedClientCacheEntries());
    }

    @Test
    void clearsJadeRayTracingTargetAndIsIdempotent() throws Exception {
        FakeRayTracing fake = new FakeRayTracing();
        fake.target = new Object();
        Field field = FakeRayTracing.class.getDeclaredField("target");
        field.setAccessible(true);

        assertTrue(ModLeakCleanupClient.clearTargetField(fake, field));
        assertNull(fake.target);
        assertEquals(1L, ModLeakFixMetrics.jadeTargetClears());

        assertFalse(ModLeakCleanupClient.clearTargetField(fake, field));
        assertEquals(1L, ModLeakFixMetrics.jadeTargetClears());
    }
}
