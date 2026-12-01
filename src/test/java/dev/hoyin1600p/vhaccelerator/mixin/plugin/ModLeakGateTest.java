package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class ModLeakGateTest {
    private static final String CURIOS =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks.CuriosPlayerCloneLeakMixin";
    private static final String SPARK =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks.SparkServerPluginLeakMixin";
    private static final String PNC =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks.PncProgrammableControllerLeakMixin";

    private static final GateInputs NO_BACKPORTS = new GateInputs() {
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

        @Override
        public boolean startupAdapterSupported(String mixinClassName) {
            return false;
        }
    };

    private static GateFactsBuilder baseline(boolean physicalClient) {
        GateFactsBuilder b = new GateFactsBuilder();
        b.physicalClient = physicalClient;
        b.modListKnown = true;
        b.commonMasterEnabled = true;
        b.fixModMemoryLeaks = true;
        b.curiosLoaded = true;
        b.sparkLoaded = true;
        b.pneumaticCraftLoaded = true;
        return b;
    }

    @Test
    void appliesOnBothClientAndDedicatedServerWhenTargetModsPresent() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            assertTrue(rules.shouldApply(CURIOS));
            assertTrue(rules.shouldApply(SPARK));
            assertTrue(rules.shouldApply(PNC));
        }
    }

    @Test
    void gatesIndependentlyOnModPresenceConfigAndAllTheLeaksYield() {
        GateFactsBuilder onlyCurios = baseline(false);
        onlyCurios.sparkLoaded = false;
        onlyCurios.pneumaticCraftLoaded = false;
        MixinGateRules curiosRules = new MixinGateRules(onlyCurios.build(), NO_BACKPORTS);
        assertTrue(curiosRules.shouldApply(CURIOS));
        assertFalse(curiosRules.shouldApply(SPARK));
        assertFalse(curiosRules.shouldApply(PNC));

        GateFactsBuilder disabled = baseline(true);
        disabled.fixModMemoryLeaks = false;
        MixinGateRules disabledRules = new MixinGateRules(disabled.build(), NO_BACKPORTS);
        assertFalse(disabledRules.shouldApply(CURIOS));
        assertFalse(disabledRules.shouldApply(SPARK));
        assertFalse(disabledRules.shouldApply(PNC));

        GateFactsBuilder withAtl = baseline(true);
        withAtl.allTheLeaksLoaded = true;
        MixinGateRules atlRules = new MixinGateRules(withAtl.build(), NO_BACKPORTS);
        assertFalse(atlRules.shouldApply(CURIOS));
        assertFalse(atlRules.shouldApply(SPARK));
        assertFalse(atlRules.shouldApply(PNC));
    }
}
