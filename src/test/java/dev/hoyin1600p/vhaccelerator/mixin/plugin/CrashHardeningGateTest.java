package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class CrashHardeningGateTest {
    private static final String TAG_PARSER =
            "dev.hoyin1600p.vhaccelerator.mixin.security.TagParserDepthLimitMixin";
    private static final String TRANSLATABLE =
            "dev.hoyin1600p.vhaccelerator.mixin.security.TranslatableComponentGuardMixin";
    private static final String BYTE_BUF =
            "dev.hoyin1600p.vhaccelerator.mixin.security.FriendlyByteBufGuardMixin";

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
        b.hardenPacketAndNbtParsing = true;
        return b;
    }

    @Test
    void appliesOnBothPhysicalSidesWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            assertTrue(rules.shouldApply(TAG_PARSER));
            assertTrue(rules.shouldApply(TRANSLATABLE));
            assertTrue(rules.shouldApply(BYTE_BUF));
        }
    }

    @Test
    void respectsConfigDisableCrashExploitFixerYieldAndDiscoveryFailure() {
        GateFactsBuilder disabled = baseline(false);
        disabled.hardenPacketAndNbtParsing = false;
        MixinGateRules disabledRules = new MixinGateRules(disabled.build(), NO_BACKPORTS);
        assertFalse(disabledRules.shouldApply(TAG_PARSER));
        assertFalse(disabledRules.shouldApply(TRANSLATABLE));
        assertFalse(disabledRules.shouldApply(BYTE_BUF));

        GateFactsBuilder withCef = baseline(true);
        withCef.crashExploitFixerLoaded = true;
        MixinGateRules cefRules = new MixinGateRules(withCef.build(), NO_BACKPORTS);
        assertFalse(cefRules.shouldApply(TAG_PARSER));
        assertFalse(cefRules.shouldApply(TRANSLATABLE));
        assertFalse(cefRules.shouldApply(BYTE_BUF));

        GateFactsBuilder failed = baseline(false);
        failed.modDiscoveryFailed = true;
        MixinGateRules failedRules = new MixinGateRules(failed.build(), NO_BACKPORTS);
        assertFalse(failedRules.shouldApply(TAG_PARSER));
        assertFalse(failedRules.shouldApply(TRANSLATABLE));
        assertFalse(failedRules.shouldApply(BYTE_BUF));
    }
}
