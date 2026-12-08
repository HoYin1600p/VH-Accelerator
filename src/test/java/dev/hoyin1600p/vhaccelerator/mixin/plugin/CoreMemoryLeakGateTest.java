package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class CoreMemoryLeakGateTest {
    private static final String ENTITY_TICK =
            "dev.hoyin1600p.vhaccelerator.mixin.leaks.EntityTickListLeakMixin";
    private static final String FAKE_PLAYER =
            "dev.hoyin1600p.vhaccelerator.mixin.leaks.PlayerListFakeAdvancementsMixin";
    private static final String BRAIN =
            "dev.hoyin1600p.vhaccelerator.mixin.leaks.EntityBrainMemoryLeakMixin";
    private static final String BRAIN_ACCESSOR =
            "dev.hoyin1600p.vhaccelerator.mixin.leaks.BrainMemoryAccessor";
    private static final String LIVING_ACCESSOR =
            "dev.hoyin1600p.vhaccelerator.mixin.leaks.LivingEntityLeakAccessor";
    private static final String CLIENT_TARGET =
            "dev.hoyin1600p.vhaccelerator.mixin.client.leaks.ClientTargetEntityLeakMixin";
    private static final String TEXTURE_BUFFER =
            "dev.hoyin1600p.vhaccelerator.mixin.client.leaks.TextureUtilBufferLeakMixin";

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
        builder.commonMasterEnabled = true;
        builder.fixVanillaAndForgeMemoryLeaks = true;
        return builder;
    }

    @Test
    void appliesEveryCoreLeakMixinOnClientAndCommonOnlyOnDedicatedServer() {
        MixinGateRules clientRules = new MixinGateRules(baseline(true).build(), NO_BACKPORTS);
        assertTrue(clientRules.shouldApply(ENTITY_TICK));
        assertTrue(clientRules.shouldApply(FAKE_PLAYER));
        assertTrue(clientRules.shouldApply(BRAIN));
        assertTrue(clientRules.shouldApply(CLIENT_TARGET));
        assertTrue(clientRules.shouldApply(TEXTURE_BUFFER));

        MixinGateRules serverRules = new MixinGateRules(baseline(false).build(), NO_BACKPORTS);
        assertTrue(serverRules.shouldApply(ENTITY_TICK));
        assertTrue(serverRules.shouldApply(FAKE_PLAYER));
        assertTrue(serverRules.shouldApply(BRAIN));
        assertFalse(serverRules.shouldApply(CLIENT_TARGET));
        assertFalse(serverRules.shouldApply(TEXTURE_BUFFER));
    }

    @Test
    void respectsConfigDisableAndModDiscoveryFailure() {
        GateFactsBuilder disabled = baseline(true);
        disabled.fixVanillaAndForgeMemoryLeaks = false;
        MixinGateRules disabledRules = new MixinGateRules(disabled.build(), NO_BACKPORTS);
        assertFalse(disabledRules.shouldApply(ENTITY_TICK));
        assertFalse(disabledRules.shouldApply(FAKE_PLAYER));
        assertFalse(disabledRules.shouldApply(BRAIN));
        assertFalse(disabledRules.shouldApply(CLIENT_TARGET));
        assertFalse(disabledRules.shouldApply(TEXTURE_BUFFER));

        GateFactsBuilder failedDiscovery = baseline(true);
        failedDiscovery.modDiscoveryFailed = true;
        MixinGateRules failedRules = new MixinGateRules(failedDiscovery.build(), NO_BACKPORTS);
        assertFalse(failedRules.shouldApply(ENTITY_TICK));
        assertFalse(failedRules.shouldApply(FAKE_PLAYER));
        assertFalse(failedRules.shouldApply(BRAIN));
        assertFalse(failedRules.shouldApply(BRAIN_ACCESSOR));
        assertFalse(failedRules.shouldApply(LIVING_ACCESSOR));
        assertFalse(failedRules.shouldApply(CLIENT_TARGET));
        assertFalse(failedRules.shouldApply(TEXTURE_BUFFER));
    }

    @Test
    void yieldsPerFixToAllTheLeaksMemoryLeakFixAndPutAPlugInIt() {
        GateFactsBuilder withAtl = baseline(true);
        withAtl.allTheLeaksLoaded = true;
        MixinGateRules atlRules = new MixinGateRules(withAtl.build(), NO_BACKPORTS);
        assertFalse(atlRules.shouldApply(ENTITY_TICK));
        assertFalse(atlRules.shouldApply(FAKE_PLAYER));
        assertTrue(atlRules.shouldApply(BRAIN));
        assertTrue(atlRules.shouldApply(CLIENT_TARGET));
        assertTrue(atlRules.shouldApply(TEXTURE_BUFFER));

        GateFactsBuilder withMlf = baseline(true);
        withMlf.memoryLeakFixLoaded = true;
        MixinGateRules mlfRules = new MixinGateRules(withMlf.build(), NO_BACKPORTS);
        assertTrue(mlfRules.shouldApply(ENTITY_TICK));
        assertTrue(mlfRules.shouldApply(FAKE_PLAYER));
        assertFalse(mlfRules.shouldApply(BRAIN));
        assertFalse(mlfRules.shouldApply(BRAIN_ACCESSOR));
        assertFalse(mlfRules.shouldApply(LIVING_ACCESSOR));
        assertFalse(mlfRules.shouldApply(CLIENT_TARGET));
        assertFalse(mlfRules.shouldApply(TEXTURE_BUFFER));

        GateFactsBuilder withPapi = baseline(true);
        withPapi.putAPlugInItLoaded = true;
        MixinGateRules papiRules = new MixinGateRules(withPapi.build(), NO_BACKPORTS);
        assertFalse(papiRules.shouldApply(ENTITY_TICK));
        assertTrue(papiRules.shouldApply(FAKE_PLAYER));
        assertFalse(papiRules.shouldApply(BRAIN));
        assertFalse(papiRules.shouldApply(BRAIN_ACCESSOR));
        assertFalse(papiRules.shouldApply(LIVING_ACCESSOR));
        assertFalse(papiRules.shouldApply(CLIENT_TARGET));
        assertFalse(papiRules.shouldApply(TEXTURE_BUFFER));

        // Saturn's @Overwrite TextureUtil.readResource conflicts with TextureUtilBufferLeakMixin,
        // while Saturn's LivingEntity/Brain memory clear coexists safely with EntityBrainMemoryLeakMixin
        // (and Saturn never clears lastHurtByMob / lastHurtByPlayer).
        GateFactsBuilder withSaturn = baseline(true);
        withSaturn.saturnLoaded = true;
        MixinGateRules saturnRules = new MixinGateRules(withSaturn.build(), NO_BACKPORTS);
        assertTrue(saturnRules.shouldApply(ENTITY_TICK));
        assertTrue(saturnRules.shouldApply(FAKE_PLAYER));
        assertTrue(saturnRules.shouldApply(BRAIN));
        assertTrue(saturnRules.shouldApply(BRAIN_ACCESSOR));
        assertTrue(saturnRules.shouldApply(LIVING_ACCESSOR));
        assertTrue(saturnRules.shouldApply(CLIENT_TARGET));
        assertFalse(saturnRules.shouldApply(TEXTURE_BUFFER));
    }
}
