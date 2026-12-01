package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class WorldgenOptimizationGateTest {
    private static final String FLAT_TREE =
            "dev.hoyin1600p.vhaccelerator.mixin.worldgen.ClimateRTreeFlatSearchMixin";
    private static final String COLUMN_CACHE =
            "dev.hoyin1600p.vhaccelerator.mixin.worldgen.ClimateSamplerColumnCacheMixin";
    private static final String NOISE_CHUNK =
            "dev.hoyin1600p.vhaccelerator.mixin.worldgen.NoiseChunkWorldgenMixin";
    private static final String TERRABLENDER =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.terrablender.TerraBlenderSurfaceRuleMixin";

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
        b.optimizeWorldgen = true;
        b.terraBlenderLoaded = true;
        return b;
    }

    @Test
    void appliesWorldgenAndTerraBlenderOnBothPhysicalSides() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            assertTrue(rules.shouldApply(FLAT_TREE));
            assertTrue(rules.shouldApply(COLUMN_CACHE));
            assertTrue(rules.shouldApply(NOISE_CHUNK));
            assertTrue(rules.shouldApply(TERRABLENDER));
        }
    }

    @Test
    void respectsConfigDisableTerraBlenderPresenceAndTerraBlenderFixYield() {
        GateFactsBuilder disabled = baseline(false);
        disabled.optimizeWorldgen = false;
        MixinGateRules disabledRules = new MixinGateRules(disabled.build(), NO_BACKPORTS);
        assertFalse(disabledRules.shouldApply(FLAT_TREE));
        assertFalse(disabledRules.shouldApply(COLUMN_CACHE));
        assertFalse(disabledRules.shouldApply(NOISE_CHUNK));
        assertFalse(disabledRules.shouldApply(TERRABLENDER));

        GateFactsBuilder noTb = baseline(false);
        noTb.terraBlenderLoaded = false;
        MixinGateRules noTbRules = new MixinGateRules(noTb.build(), NO_BACKPORTS);
        assertTrue(noTbRules.shouldApply(FLAT_TREE));
        assertFalse(noTbRules.shouldApply(TERRABLENDER));

        GateFactsBuilder withTbFix = baseline(true);
        withTbFix.terraBlenderFixLoaded = true;
        MixinGateRules tbFixRules = new MixinGateRules(withTbFix.build(), NO_BACKPORTS);
        assertTrue(tbFixRules.shouldApply(FLAT_TREE));
        assertFalse(tbFixRules.shouldApply(TERRABLENDER));
    }
}
