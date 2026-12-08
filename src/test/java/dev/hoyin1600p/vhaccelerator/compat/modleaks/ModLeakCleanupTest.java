package dev.hoyin1600p.vhaccelerator.compat.modleaks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class ModLeakCleanupTest {
    private static class FakeSparkBase {
        protected Object platform;
    }

    private static final class FakeSparkServerPlugin extends FakeSparkBase {
        private final Object server;
        private Map<String, Object> registeredPermissions;

        FakeSparkServerPlugin(Object server, Object platform, Map<String, Object> permissions) {
            this.server = server;
            this.platform = platform;
            this.registeredPermissions = permissions;
        }
    }

    @BeforeEach
    void reset() {
        ModLeakFixMetrics.resetForTest();
        ModLeakCleanup.clearTrackedForTest();
    }

    @Test
    void clearsSparkServerPluginFieldsAcrossSuperclassAndIsIdempotent() {
        Map<String, Object> perms = new HashMap<>();
        perms.put("spark.all", new Object());
        FakeSparkServerPlugin plugin = new FakeSparkServerPlugin(new Object(), new Object(), perms);

        assertTrue(ModLeakCleanup.clearSparkServerPlugin(plugin));
        assertNull(plugin.server);
        assertNull(plugin.platform);
        assertTrue(plugin.registeredPermissions.isEmpty());
        assertEquals(1L, ModLeakFixMetrics.sparkPluginClears());

        // Second call is an idempotent no-op.
        assertFalse(ModLeakCleanup.clearSparkServerPlugin(plugin));
        assertEquals(1L, ModLeakFixMetrics.sparkPluginClears());
    }

    @Test
    void summaryLineIncludesAllModLeakCounters() {
        ModLeakFixMetrics.recordCuriosCloneRevive();
        ModLeakFixMetrics.recordCuriosCloneInvalidate();
        ModLeakFixMetrics.recordSparkPluginClear();
        ModLeakFixMetrics.recordPncDroneUnregister();
        ModLeakFixMetrics.recordPncControllerInitSkip();
        ModLeakFixMetrics.recordPncControllerServerRegister();
        ModLeakFixMetrics.recordPncControllerUnloadUnregister();
        ModLeakFixMetrics.recordSophisticatedClientCacheClear(12);
        ModLeakFixMetrics.recordJadeTargetClear();
        ModLeakFixMetrics.recordVaultIntegrationsAltarConduitGridDestroyed();

        String line = ModLeakFixMetrics.summaryLine("test");
        assertTrue(line.contains("[VHA][ModLeaks] (test)"));
        assertTrue(line.contains("curiosClone=1/1"));
        assertTrue(line.contains("sparkPluginClears=1"));
        assertTrue(line.contains("pncDrones=1"));
        assertTrue(line.contains("pncControllers=1/1/1"));
        assertTrue(line.contains("sophisticatedCache=1 (entries=12)"));
        assertTrue(line.contains("jadeTargetClears=1"));
        assertTrue(line.contains("vaultIntegrationsConduitGrids=1"));
    }
}
