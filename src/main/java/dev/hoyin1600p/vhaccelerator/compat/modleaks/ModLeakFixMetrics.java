package dev.hoyin1600p.vhaccelerator.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight, allocation-free diagnostic counters for mod-specific memory-leak
 * fixes. Logged once on server stop / client world unload so diagnostic runs
 * and production logs confirm activation and measure activity.
 */
public final class ModLeakFixMetrics {
    private static final AtomicLong CURIOS_CLONE_REVIVES = new AtomicLong();
    private static final AtomicLong CURIOS_CLONE_INVALIDATES = new AtomicLong();
    private static final AtomicLong SPARK_PLUGIN_CLEARS = new AtomicLong();
    private static final AtomicLong PNC_DRONE_UNREGISTERS = new AtomicLong();
    private static final AtomicLong PNC_CONTROLLER_INIT_SKIPS = new AtomicLong();
    private static final AtomicLong PNC_CONTROLLER_SERVER_REGISTERS = new AtomicLong();
    private static final AtomicLong PNC_CONTROLLER_UNLOAD_UNREGISTERS = new AtomicLong();
    private static final AtomicLong SOPHISTICATED_CLIENT_CACHE_CLEARS = new AtomicLong();
    private static final AtomicLong SOPHISTICATED_CLIENT_CACHE_ENTRIES = new AtomicLong();
    private static final AtomicLong JADE_TARGET_CLEARS = new AtomicLong();
    private static final AtomicLong VAULT_INTEGRATIONS_ALTAR_CONDUIT_GRIDS = new AtomicLong();

    private ModLeakFixMetrics() {
    }

    public static void recordCuriosCloneRevive() {
        CURIOS_CLONE_REVIVES.incrementAndGet();
    }

    public static void recordCuriosCloneInvalidate() {
        CURIOS_CLONE_INVALIDATES.incrementAndGet();
    }

    public static void recordSparkPluginClear() {
        SPARK_PLUGIN_CLEARS.incrementAndGet();
    }

    public static void recordPncDroneUnregister() {
        PNC_DRONE_UNREGISTERS.incrementAndGet();
    }

    public static void recordPncControllerInitSkip() {
        PNC_CONTROLLER_INIT_SKIPS.incrementAndGet();
    }

    public static void recordPncControllerServerRegister() {
        PNC_CONTROLLER_SERVER_REGISTERS.incrementAndGet();
    }

    public static void recordPncControllerUnloadUnregister() {
        PNC_CONTROLLER_UNLOAD_UNREGISTERS.incrementAndGet();
    }

    public static void recordSophisticatedClientCacheClear(int entries) {
        SOPHISTICATED_CLIENT_CACHE_CLEARS.incrementAndGet();
        if (entries > 0) {
            SOPHISTICATED_CLIENT_CACHE_ENTRIES.addAndGet(entries);
        }
    }

    public static void recordJadeTargetClear() {
        JADE_TARGET_CLEARS.incrementAndGet();
    }

    public static void recordVaultIntegrationsAltarConduitGridDestroyed() {
        VAULT_INTEGRATIONS_ALTAR_CONDUIT_GRIDS.incrementAndGet();
    }

    public static long curiosCloneRevives() {
        return CURIOS_CLONE_REVIVES.get();
    }

    public static long curiosCloneInvalidates() {
        return CURIOS_CLONE_INVALIDATES.get();
    }

    public static long sparkPluginClears() {
        return SPARK_PLUGIN_CLEARS.get();
    }

    public static long pncDroneUnregisters() {
        return PNC_DRONE_UNREGISTERS.get();
    }

    public static long pncControllerInitSkips() {
        return PNC_CONTROLLER_INIT_SKIPS.get();
    }

    public static long pncControllerServerRegisters() {
        return PNC_CONTROLLER_SERVER_REGISTERS.get();
    }

    public static long pncControllerUnloadUnregisters() {
        return PNC_CONTROLLER_UNLOAD_UNREGISTERS.get();
    }

    public static long sophisticatedClientCacheClears() {
        return SOPHISTICATED_CLIENT_CACHE_CLEARS.get();
    }

    public static long sophisticatedClientCacheEntries() {
        return SOPHISTICATED_CLIENT_CACHE_ENTRIES.get();
    }

    public static long jadeTargetClears() {
        return JADE_TARGET_CLEARS.get();
    }

    public static long vaultIntegrationsAltarConduitGridsDestroyed() {
        return VAULT_INTEGRATIONS_ALTAR_CONDUIT_GRIDS.get();
    }

    public static String summaryLine(String phase) {
        return "[VHA][ModLeaks] (" + phase + ") curiosClone=" + CURIOS_CLONE_REVIVES.get()
                + "/" + CURIOS_CLONE_INVALIDATES.get()
                + ", sparkPluginClears=" + SPARK_PLUGIN_CLEARS.get()
                + ", pncDrones=" + PNC_DRONE_UNREGISTERS.get()
                + ", pncControllers=" + PNC_CONTROLLER_INIT_SKIPS.get()
                + "/" + PNC_CONTROLLER_SERVER_REGISTERS.get()
                + "/" + PNC_CONTROLLER_UNLOAD_UNREGISTERS.get()
                + ", sophisticatedCache=" + SOPHISTICATED_CLIENT_CACHE_CLEARS.get()
                + " (entries=" + SOPHISTICATED_CLIENT_CACHE_ENTRIES.get() + ")"
                + ", jadeTargetClears=" + JADE_TARGET_CLEARS.get()
                + ", vaultIntegrationsConduitGrids=" + VAULT_INTEGRATIONS_ALTAR_CONDUIT_GRIDS.get();
    }

    public static void logSummary(String phase) {
        VHAccelerator.LOGGER.info(summaryLine(phase));
    }

    public static void resetForTest() {
        CURIOS_CLONE_REVIVES.set(0L);
        CURIOS_CLONE_INVALIDATES.set(0L);
        SPARK_PLUGIN_CLEARS.set(0L);
        PNC_DRONE_UNREGISTERS.set(0L);
        PNC_CONTROLLER_INIT_SKIPS.set(0L);
        PNC_CONTROLLER_SERVER_REGISTERS.set(0L);
        PNC_CONTROLLER_UNLOAD_UNREGISTERS.set(0L);
        SOPHISTICATED_CLIENT_CACHE_CLEARS.set(0L);
        SOPHISTICATED_CLIENT_CACHE_ENTRIES.set(0L);
        JADE_TARGET_CLEARS.set(0L);
        VAULT_INTEGRATIONS_ALTAR_CONDUIT_GRIDS.set(0L);
    }
}
