package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.embeddedt.modernfix.core.ModernFixMixinPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SelectorPredicateCacheGateTest {
    private static final String MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.client.SelectorPredicateCacheMixin";
    private static final String MODEL_OPT_KEY = "mixin.perf.model_optimizations";
    private static final String DYNAMIC_RES_KEY = "mixin.perf.dynamic_resources";
    private static final String DYNAMIC_PARENT = "perf.dynamic_resources";
    private static final String MODEL_OPT_PARENT = "perf.model_optimizations";
    private static final String DYNAMIC_MIXIN = "perf.dynamic_resources.ModelBakeryMixin";
    private static final String SELECTOR_MIXIN = "perf.model_optimizations.SelectorMixin";

    private Boolean previousCompareMode;

    @BeforeEach
    void setUp() throws Exception {
        previousCompareMode = readCompareModeLaunchValue();
        writeCompareModeLaunchValue(Boolean.FALSE);
        ModernFixMixinPlugin.uninstall();
    }

    @AfterEach
    void tearDown() throws Exception {
        ModernFixMixinPlugin.uninstall();
        writeCompareModeLaunchValue(previousCompareMode);
    }

    private static GateFactsBuilder clientFacts() {
        GateFactsBuilder builder = new GateFactsBuilder();
        builder.physicalClient = true;
        builder.modListKnown = true;
        return builder;
    }

    private static boolean shouldApply(GateFactsBuilder builder) {
        GateFacts facts = builder.build();
        return new MixinGateRules(facts, new LiveGateInputs(new ModernFixProbe(facts)))
                .shouldApply(MIXIN);
    }

    @Test
    void physicalClientWithoutModernFixApplies() {
        assertTrue(shouldApply(clientFacts()));
    }

    @Test
    void dedicatedServerSkips() {
        GateFactsBuilder facts = clientFacts();
        facts.physicalClient = false;
        assertFalse(shouldApply(facts));
    }

    @Test
    void compareModeSkips() {
        BootstrapCompareMode.set(true);
        assertFalse(shouldApply(clientFacts()));
    }

    @Test
    void unknownOrFailedDiscoverySkips() {
        GateFactsBuilder failed = clientFacts();
        failed.modDiscoveryFailed = true;
        assertFalse(shouldApply(failed));

        GateFactsBuilder unknown = clientFacts();
        unknown.modListKnown = false;
        assertFalse(shouldApply(unknown));
    }

    @Test
    void modernFixBothKeysPresentAndBothFalseApplies() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false,
                Set.of(MODEL_OPT_KEY, DYNAMIC_RES_KEY)
        );
        assertTrue(shouldApply(facts));
    }

    @Test
    void modernFixEnabledDynamicResourcesParentWithDisabledChildFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, true,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false,
                Set.of(MODEL_OPT_KEY, DYNAMIC_RES_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixEnabledModelOptimizationsParentWithDisabledChildFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, true,
                        SELECTOR_MIXIN, false
                ),
                false,
                Set.of(MODEL_OPT_KEY, DYNAMIC_RES_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixSelectorMixinEnabledSkips() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, true
                ),
                false,
                Set.of(MODEL_OPT_KEY, DYNAMIC_RES_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixDynamicResourcesEnabledSkips() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, true,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false,
                Set.of(MODEL_OPT_KEY, DYNAMIC_RES_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixMissingModelOptimizationsKeyFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false,
                Set.of(DYNAMIC_RES_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixMissingDynamicResourcesKeyFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false,
                Set.of(MODEL_OPT_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixNullModelOptimizationsEntryFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        Map<String, Object> optionMap = new HashMap<>();
        optionMap.put(MODEL_OPT_KEY, null);
        optionMap.put(DYNAMIC_RES_KEY, new Object());
        ModernFixMixinPlugin.install(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false
        );
        ((ModernFixMixinPlugin) ModernFixMixinPlugin.instance).config =
                new ModernFixMixinPlugin.Config(optionMap);
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixNullDynamicResourcesEntryFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;
        Map<String, Object> optionMap = new HashMap<>();
        optionMap.put(MODEL_OPT_KEY, new Object());
        optionMap.put(DYNAMIC_RES_KEY, null);
        ModernFixMixinPlugin.install(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false
        );
        ((ModernFixMixinPlugin) ModernFixMixinPlugin.instance).config =
                new ModernFixMixinPlugin.Config(optionMap);
        assertFalse(shouldApply(facts));
    }

    @Test
    void modernFixNullInstanceOrNullConfigOrThrowingProbeFailsClosed() {
        GateFactsBuilder facts = clientFacts();
        facts.modernFixLoaded = true;

        // instance == null
        ModernFixMixinPlugin.uninstall();
        assertFalse(shouldApply(facts));

        // config == null
        ModernFixMixinPlugin.install(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false
        );
        assertFalse(shouldApply(facts));

        // throwing getOptionMap()
        ModernFixMixinPlugin.install(
                Map.of(
                        DYNAMIC_PARENT, false,
                        DYNAMIC_MIXIN, false,
                        MODEL_OPT_PARENT, false,
                        SELECTOR_MIXIN, false
                ),
                false
        );
        ((ModernFixMixinPlugin) ModernFixMixinPlugin.instance).config = new Object() {
            @SuppressWarnings("unused")
            public Map<String, Object> getOptionMap() {
                throw new RuntimeException("boom");
            }
        };
        assertFalse(shouldApply(facts));

        // non-Map return from getOptionMap()
        ((ModernFixMixinPlugin) ModernFixMixinPlugin.instance).config = new Object() {
            @SuppressWarnings("unused")
            public String getOptionMap() {
                return "not a map";
            }
        };
        assertFalse(shouldApply(facts));

        // throwing isOptionEnabled()
        ModernFixMixinPlugin.installWithOptionMap(
                Map.of(),
                null,
                Set.of(MODEL_OPT_KEY, DYNAMIC_RES_KEY)
        );
        assertFalse(shouldApply(facts));
    }

    @Test
    void gateInputsDefaultFailsClosed() {
        GateInputs minimal = new GateInputs() {
            @Override
            public boolean debugEnabled() {
                return false;
            }

            @Override
            public boolean vhaOwns(BackportFeature feature) {
                return false;
            }

            @Override
            public boolean modernFixOptionEnabled(String option) {
                return false;
            }

            @Override
            public boolean modernFixDynamicResourcesEnabled() {
                return false;
            }

            @Override
            public void buildScapeInteropApplied() {
            }

            @Override
            public void ctmMixinApplied() {
            }

            @Override
            public void modernFixBakeDecision(boolean dynamicResources) {
            }
        };
        assertFalse(minimal.modernFixSelectorMixinVerifiedDisabled());
    }

    private static Boolean readCompareModeLaunchValue() throws Exception {
        Field field = BootstrapCompareMode.class.getDeclaredField("launchValue");
        field.setAccessible(true);
        return (Boolean) field.get(null);
    }

    private static void writeCompareModeLaunchValue(Boolean value) throws Exception {
        Field field = BootstrapCompareMode.class.getDeclaredField("launchValue");
        field.setAccessible(true);
        field.set(null, value);
    }
}
