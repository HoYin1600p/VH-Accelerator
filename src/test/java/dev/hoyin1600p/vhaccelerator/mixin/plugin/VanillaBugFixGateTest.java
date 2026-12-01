package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import java.util.List;
import org.junit.jupiter.api.Test;

class VanillaBugFixGateTest {
    private static final List<String> BUGFIX_MIXINS = List.of(
            "dev.hoyin1600p.vhaccelerator.mixin.bugfix.ServerPlayerTeleportSyncMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.bugfix.ServerPlayerSpectatorSleepMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.bugfix.PufferfishDeadStingMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.bugfix.MobDeadTargetCleanupMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.bugfix.FishingHookPullAttributionMixin"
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
        b.fixVanillaGameplayBugs = true;
        return b;
    }

    @Test
    void appliesOnBothPhysicalSidesWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            for (String mixin : BUGFIX_MIXINS) {
                assertTrue(rules.shouldApply(mixin), "Expected apply for " + mixin);
            }
        }
    }

    @Test
    void yieldsToDebugifyAndRespectsDisableAndDiscoveryFailure() {
        GateFactsBuilder withDebugify = baseline(false);
        withDebugify.debugifyLoaded = true;
        assertAllBlocked(withDebugify);

        GateFactsBuilder disabled = baseline(true);
        disabled.fixVanillaGameplayBugs = false;
        assertAllBlocked(disabled);

        GateFactsBuilder failed = baseline(false);
        failed.modDiscoveryFailed = true;
        assertAllBlocked(failed);
    }

    private static void assertAllBlocked(GateFactsBuilder builder) {
        MixinGateRules rules = new MixinGateRules(builder.build(), NO_BACKPORTS);
        for (String mixin : BUGFIX_MIXINS) {
            assertFalse(rules.shouldApply(mixin), "Expected block for " + mixin);
        }
    }
}
