package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import java.util.List;
import org.junit.jupiter.api.Test;

class TickCrashGuardGateTest {
    private static final List<String> GUARD_MIXINS = List.of(
            "dev.hoyin1600p.vhaccelerator.mixin.tickguard.EntityQuarantineFlagMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tickguard.LevelTickingEntityGuardMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tickguard.BoundTickingBlockEntityGuardMixin"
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

    private static GateFactsBuilder baseline(boolean physicalClient, boolean enabled) {
        GateFactsBuilder b = new GateFactsBuilder();
        b.physicalClient = physicalClient;
        b.modListKnown = true;
        b.commonMasterEnabled = true;
        b.guardTickingCrashExceptions = enabled;
        return b;
    }

    @Test
    void disabledByDefaultAndAppliesWhenOptedIn() {
        for (boolean client : new boolean[] {true, false}) {
            assertAllBlocked(baseline(client, false));

            MixinGateRules enabledRules = new MixinGateRules(baseline(client, true).build(), NO_BACKPORTS);
            for (String mixin : GUARD_MIXINS) {
                assertTrue(enabledRules.shouldApply(mixin), "Expected apply for " + mixin);
            }
        }
    }

    @Test
    void yieldsToNeruinaAndRespectsDiscoveryFailure() {
        GateFactsBuilder withNeruina = baseline(false, true);
        withNeruina.neruinaLoaded = true;
        assertAllBlocked(withNeruina);

        GateFactsBuilder failed = baseline(true, true);
        failed.modDiscoveryFailed = true;
        assertAllBlocked(failed);
    }

    private static void assertAllBlocked(GateFactsBuilder builder) {
        MixinGateRules rules = new MixinGateRules(builder.build(), NO_BACKPORTS);
        for (String mixin : GUARD_MIXINS) {
            assertFalse(rules.shouldApply(mixin), "Expected block for " + mixin);
        }
    }
}
