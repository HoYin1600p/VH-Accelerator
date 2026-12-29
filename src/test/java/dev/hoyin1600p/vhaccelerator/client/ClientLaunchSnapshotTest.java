package dev.hoyin1600p.vhaccelerator.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.client.model.SelectorPredicateCache;
import dev.hoyin1600p.vhaccelerator.client.profiling.LaunchTimer;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClientLaunchSnapshotTest {
    private Map<ForgeConfigSpec.BooleanValue, Boolean> savedSnapshot;
    private boolean savedCaptured;
    private long savedLaunchEndNanos;
    private Boolean savedCompareModeValue;
    private boolean savedCompareModeValid;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void saveState() throws Exception {
        savedSnapshot = (Map<ForgeConfigSpec.BooleanValue, Boolean>)
                snapshotField("launchBooleanSnapshot").get(null);
        savedCaptured = snapshotField("launchSnapshotCaptured").getBoolean(null);
        savedLaunchEndNanos = launchEndNanos().get();
        savedCompareModeValue = (Boolean) compareModeField("launchValue").get(null);
        savedCompareModeValid = compareModeField("captureValid").getBoolean(null);

        resetSelectorPredicateCache();
        BootstrapCompareMode.set(false);
    }

    @AfterEach
    void restoreState() throws Exception {
        resetSelectorPredicateCache();
        snapshotField("launchBooleanSnapshot").set(null, savedSnapshot);
        snapshotField("launchSnapshotCaptured").setBoolean(null, savedCaptured);
        launchEndNanos().set(savedLaunchEndNanos);
        compareModeField("launchValue").set(null, savedCompareModeValue);
        compareModeField("captureValid").setBoolean(null, savedCompareModeValid);
    }

    @Test
    void capturedValueReturnsDefaultWhenNotCaptured() throws Exception {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        ForgeConfigSpec.BooleanValue option = builder.define("testOption", true);

        setSnapshot(Map.of(option, true), false);

        assertFalse(ClientLaunchSnapshot.capturedValue(option, false));
        assertTrue(ClientLaunchSnapshot.capturedValue(option, true));
    }

    @Test
    void capturedValueReturnsDefaultForMissingKeyAfterCapture() throws Exception {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        ForgeConfigSpec.BooleanValue option = builder.define("missingOption", true);

        setSnapshot(Map.of(), true);

        assertFalse(ClientLaunchSnapshot.capturedValue(option, false));
        assertTrue(ClientLaunchSnapshot.capturedValue(option, true));
    }

    @Test
    void capturedValueStaysFalseAfterLaunchTimerFinishesUnlikeLiveValue() throws Exception {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        ForgeConfigSpec.BooleanValue option = builder.define("cacheMultipartSelectorPredicates", true);
        ForgeConfigSpec spec = builder.build();
        CommentedConfig config = CommentedConfig.inMemory();
        config.set("cacheMultipartSelectorPredicates", true);
        spec.setConfig(config);

        setSnapshot(Map.of(option, false), true);
        launchEndNanos().set(1L);

        assertTrue(LaunchTimer.isFinished());
        assertTrue(option.get());
        assertTrue(ClientLaunchSnapshot.launchValue(option, true));
        assertFalse(ClientLaunchSnapshot.capturedValue(option, true));
    }

    @Test
    void selectorPredicateCacheCaptureHonorsMasterSwitchIsWriteOnceAndRespectsCompareMode()
            throws Exception {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        ForgeConfigSpec.BooleanValue master = builder.define("enableClientOptimizations", true);
        ForgeConfigSpec.BooleanValue setting = builder.define("cacheMultipartSelectorPredicates", true);

        setSnapshot(Map.of(master, false, setting, true), true);
        SelectorPredicateCache.captureLaunchSetting(
                !VHAcceleratorConfig.compareModeEnabled()
                        && ClientLaunchSnapshot.capturedValue(master, true)
                        && ClientLaunchSnapshot.capturedValue(setting, true)
        );
        assertFalse(SelectorPredicateCache.enabled());

        // Write-once: subsequent capture call is ignored.
        SelectorPredicateCache.captureLaunchSetting(true);
        assertFalse(SelectorPredicateCache.enabled());

        // Reset, capture enabled, verify write-once against false, and verify Compare Mode override.
        resetSelectorPredicateCache();
        setSnapshot(Map.of(master, true, setting, true), true);
        SelectorPredicateCache.captureLaunchSetting(
                !VHAcceleratorConfig.compareModeEnabled()
                        && ClientLaunchSnapshot.capturedValue(master, true)
                        && ClientLaunchSnapshot.capturedValue(setting, true)
        );
        assertTrue(SelectorPredicateCache.enabled());

        SelectorPredicateCache.captureLaunchSetting(false);
        assertTrue(SelectorPredicateCache.enabled());

        BootstrapCompareMode.set(true);
        assertFalse(SelectorPredicateCache.enabled());
        BootstrapCompareMode.set(false);
        assertTrue(SelectorPredicateCache.enabled());
    }

    private static void setSnapshot(
            Map<ForgeConfigSpec.BooleanValue, Boolean> snapshot,
            boolean captured
    ) throws Exception {
        snapshotField("launchBooleanSnapshot").set(null, snapshot);
        snapshotField("launchSnapshotCaptured").setBoolean(null, captured);
    }

    private static Field snapshotField(String name) throws Exception {
        Field field = ClientLaunchSnapshot.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Field compareModeField(String name) throws Exception {
        Field field = BootstrapCompareMode.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static AtomicLong launchEndNanos() throws Exception {
        Field field = LaunchTimer.class.getDeclaredField("END_NANOS");
        field.setAccessible(true);
        return (AtomicLong) field.get(null);
    }

    private static void resetSelectorPredicateCache() throws Exception {
        Method reset = SelectorPredicateCache.class.getDeclaredMethod("resetLaunchForTest");
        reset.setAccessible(true);
        reset.invoke(null);
    }
}
