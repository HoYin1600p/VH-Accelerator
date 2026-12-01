package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServerTickGateTest {
    private static final List<String> TICK_MIXINS = List.of(
            "dev.hoyin1600p.vhaccelerator.mixin.tick.ServerLevelInactiveNavMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.ServerLevelEntityCallbacksNavMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.PathNavigationActiveTrackingMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.LivingEntityEquipmentAllocMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.LevelDirectionAllocMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.RedStoneWireDirectionAllocMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.PistonDirectionAllocMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.BrainEmptyProviderCacheMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.tick.BrainProviderFastMakeMixin"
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
        b.optimizeServerTick = true;
        return b;
    }

    @Test
    void appliesOnBothPhysicalSidesWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            for (String mixin : TICK_MIXINS) {
                assertTrue(rules.shouldApply(mixin), "Expected apply for " + mixin);
            }
        }
    }

    @Test
    void yieldsToCanaryRadiumLithiumAndRespectsDisable() {
        GateFactsBuilder disabled = baseline(false);
        disabled.optimizeServerTick = false;
        assertAllBlocked(disabled);

        GateFactsBuilder withCanary = baseline(false);
        withCanary.canaryLoaded = true;
        assertAllBlocked(withCanary);

        GateFactsBuilder withRadium = baseline(true);
        withRadium.radiumLoaded = true;
        assertAllBlocked(withRadium);

        GateFactsBuilder withLithium = baseline(false);
        withLithium.lithiumLoaded = true;
        assertAllBlocked(withLithium);

        GateFactsBuilder failed = baseline(true);
        failed.modDiscoveryFailed = true;
        assertAllBlocked(failed);
    }

    private static void assertAllBlocked(GateFactsBuilder builder) {
        MixinGateRules rules = new MixinGateRules(builder.build(), NO_BACKPORTS);
        for (String mixin : TICK_MIXINS) {
            assertFalse(rules.shouldApply(mixin), "Expected block for " + mixin);
        }
    }
}
