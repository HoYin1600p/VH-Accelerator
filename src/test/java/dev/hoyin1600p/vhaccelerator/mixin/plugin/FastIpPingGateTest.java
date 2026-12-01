package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class FastIpPingGateTest {
    private static final String RESOLVER_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.client.network.ServerNameResolverFastIpMixin";
    private static final String PINGER_POOL_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.client.network.ServerSelectionListPingerPoolMixin";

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
        GateFactsBuilder builder = new GateFactsBuilder();
        builder.physicalClient = physicalClient;
        builder.modListKnown = true;
        return builder;
    }

    @Test
    void appliesOnlyOnPhysicalClientWithKnownModList() {
        MixinGateRules clientRules = new MixinGateRules(baseline(true).build(), NO_BACKPORTS);
        assertTrue(clientRules.shouldApply(RESOLVER_MIXIN));
        assertTrue(clientRules.shouldApply(PINGER_POOL_MIXIN));

        MixinGateRules serverRules = new MixinGateRules(baseline(false).build(), NO_BACKPORTS);
        assertFalse(serverRules.shouldApply(RESOLVER_MIXIN));
        assertFalse(serverRules.shouldApply(PINGER_POOL_MIXIN));

        GateFactsBuilder failed = baseline(true);
        failed.modDiscoveryFailed = true;
        MixinGateRules failedRules = new MixinGateRules(failed.build(), NO_BACKPORTS);
        assertFalse(failedRules.shouldApply(RESOLVER_MIXIN));
        assertFalse(failedRules.shouldApply(PINGER_POOL_MIXIN));
    }

    @Test
    void yieldsIndependentlyToFastIpPingAndServerPingerFixer() {
        GateFactsBuilder withFastIpPing = baseline(true);
        withFastIpPing.fastIpPingLoaded = true;
        MixinGateRules fastIpRules = new MixinGateRules(withFastIpPing.build(), NO_BACKPORTS);
        assertFalse(fastIpRules.shouldApply(RESOLVER_MIXIN));
        assertTrue(fastIpRules.shouldApply(PINGER_POOL_MIXIN));

        GateFactsBuilder withPingerFixer = baseline(true);
        withPingerFixer.serverPingerFixerLoaded = true;
        MixinGateRules pingerRules = new MixinGateRules(withPingerFixer.build(), NO_BACKPORTS);
        assertTrue(pingerRules.shouldApply(RESOLVER_MIXIN));
        assertFalse(pingerRules.shouldApply(PINGER_POOL_MIXIN));
    }
}
