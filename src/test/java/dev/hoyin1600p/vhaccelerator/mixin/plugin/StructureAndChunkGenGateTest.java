package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import java.util.List;
import org.junit.jupiter.api.Test;

class StructureAndChunkGenGateTest {
    private static final String JIGSAW_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.structgen.JigsawBoxOctreeMixin";

    private static final List<String> NOISIUM_MIXINS = List.of(
            "dev.hoyin1600p.vhaccelerator.mixin.structgen.PalettedContainerUncheckedSetMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.structgen.LevelChunkSectionDirectWriteMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.structgen.NoiseChunkFillDirectWriteMixin"
    );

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
        b.optimizeStructureAndChunkGen = true;
        return b;
    }

    @Test
    void appliesOnBothPhysicalSidesWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            assertTrue(rules.shouldApply(JIGSAW_MIXIN));
            for (String mixin : NOISIUM_MIXINS) {
                assertTrue(rules.shouldApply(mixin), "Expected apply for " + mixin);
            }
        }
    }

    @Test
    void yieldsIndependentlyToCompetingMods() {
        GateFactsBuilder withSlo = baseline(false);
        withSlo.structureLayoutOptimizerLoaded = true;
        MixinGateRules sloRules = new MixinGateRules(withSlo.build(), NO_BACKPORTS);
        assertFalse(sloRules.shouldApply(JIGSAW_MIXIN));
        for (String mixin : NOISIUM_MIXINS) {
            assertTrue(sloRules.shouldApply(mixin), "Noisium mixins should stay on when only SLO is loaded");
        }

        GateFactsBuilder withNoisium = baseline(false);
        withNoisium.noisiumLoaded = true;
        MixinGateRules noisiumRules = new MixinGateRules(withNoisium.build(), NO_BACKPORTS);
        assertTrue(noisiumRules.shouldApply(JIGSAW_MIXIN), "Jigsaw octree should stay on when only Noisium is loaded");
        for (String mixin : NOISIUM_MIXINS) {
            assertFalse(noisiumRules.shouldApply(mixin));
        }

        GateFactsBuilder withC2me = baseline(true);
        withC2me.c2meLoaded = true;
        MixinGateRules c2meRules = new MixinGateRules(withC2me.build(), NO_BACKPORTS);
        assertTrue(c2meRules.shouldApply(JIGSAW_MIXIN), "Jigsaw octree should stay on when only C2ME is loaded");
        for (String mixin : NOISIUM_MIXINS) {
            assertFalse(c2meRules.shouldApply(mixin));
        }
    }

    @Test
    void respectsDisableAndDiscoveryFailure() {
        GateFactsBuilder disabled = baseline(false);
        disabled.optimizeStructureAndChunkGen = false;
        assertAllBlocked(disabled);

        GateFactsBuilder failed = baseline(true);
        failed.modDiscoveryFailed = true;
        assertAllBlocked(failed);
    }

    private static void assertAllBlocked(GateFactsBuilder builder) {
        MixinGateRules rules = new MixinGateRules(builder.build(), NO_BACKPORTS);
        assertFalse(rules.shouldApply(JIGSAW_MIXIN));
        for (String mixin : NOISIUM_MIXINS) {
            assertFalse(rules.shouldApply(mixin), "Expected block for " + mixin);
        }
    }
}
