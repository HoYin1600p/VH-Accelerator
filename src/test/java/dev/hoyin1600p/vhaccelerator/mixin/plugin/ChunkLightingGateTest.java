package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class ChunkLightingGateTest {
    private static final String LAYER_STORAGE_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.lighting.LayerLightSectionStorageMixin";
    private static final String SKY_STORAGE_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.lighting.SkyLightSectionStorageMixin";
    private static final String CLIENT_UNLOAD_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.client.ClientPacketListenerLightUnloadMixin";

    @Test
    void appliesOnClientAndDedicatedServerWhenEnabledAndNoOverrideInstalled() {
        MixinGateRules clientRules = rules(baseBuilder(true));
        assertTrue(clientRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertTrue(clientRules.shouldApply(SKY_STORAGE_MIXIN));
        assertTrue(clientRules.shouldApply(CLIENT_UNLOAD_MIXIN));

        MixinGateRules serverRules = rules(baseBuilder(false));
        assertTrue(serverRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertTrue(serverRules.shouldApply(SKY_STORAGE_MIXIN));
        assertFalse(serverRules.shouldApply(CLIENT_UNLOAD_MIXIN));
    }

    @Test
    void yieldsToLightEngineOverridesAndDisabledConfigAndUnknownDiscovery() {
        GateFactsBuilder withOverride = baseBuilder(true);
        withOverride.lightEngineOverrideLoaded = true;
        MixinGateRules overrideRules = rules(withOverride);
        assertFalse(overrideRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertFalse(overrideRules.shouldApply(SKY_STORAGE_MIXIN));
        assertFalse(overrideRules.shouldApply(CLIENT_UNLOAD_MIXIN));

        GateFactsBuilder disabled = baseBuilder(true);
        disabled.optimizeChunkLighting = false;
        MixinGateRules disabledRules = rules(disabled);
        assertFalse(disabledRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertFalse(disabledRules.shouldApply(SKY_STORAGE_MIXIN));
        assertFalse(disabledRules.shouldApply(CLIENT_UNLOAD_MIXIN));

        GateFactsBuilder failed = baseBuilder(true);
        failed.modDiscoveryFailed = true;
        MixinGateRules failedRules = rules(failed);
        assertFalse(failedRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertFalse(failedRules.shouldApply(SKY_STORAGE_MIXIN));
        assertFalse(failedRules.shouldApply(CLIENT_UNLOAD_MIXIN));
    }

    @Test
    void clientUnloadHookYieldsToForgetMeChunkAndDebugifyWhileStorageFixStaysActive() {
        GateFactsBuilder withForgetMeChunk = baseBuilder(true);
        withForgetMeChunk.forgetMeChunkLoaded = true;
        MixinGateRules fmcRules = rules(withForgetMeChunk);
        assertTrue(fmcRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertTrue(fmcRules.shouldApply(SKY_STORAGE_MIXIN));
        assertFalse(fmcRules.shouldApply(CLIENT_UNLOAD_MIXIN));

        GateFactsBuilder withDebugify = baseBuilder(true);
        withDebugify.debugifyLoaded = true;
        MixinGateRules debugifyRules = rules(withDebugify);
        assertTrue(debugifyRules.shouldApply(LAYER_STORAGE_MIXIN));
        assertTrue(debugifyRules.shouldApply(SKY_STORAGE_MIXIN));
        assertFalse(debugifyRules.shouldApply(CLIENT_UNLOAD_MIXIN));
    }

    private static GateFactsBuilder baseBuilder(boolean client) {
        GateFactsBuilder b = new GateFactsBuilder();
        b.physicalClient = client;
        b.modListKnown = true;
        b.modDiscoveryFailed = false;
        b.commonMasterEnabled = true;
        b.optimizeChunkLighting = true;
        return b;
    }

    private static MixinGateRules rules(GateFactsBuilder builder) {
        GateFacts facts = builder.build();
        return new MixinGateRules(facts, new GateInputs() {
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
        });
    }
}
