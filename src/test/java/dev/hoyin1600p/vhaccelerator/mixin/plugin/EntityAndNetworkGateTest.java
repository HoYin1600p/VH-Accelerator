package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import java.util.List;
import org.junit.jupiter.api.Test;

class EntityAndNetworkGateTest {
    private static final String COLLIDE_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.entitynet.EntityZeroCollideMixin";
    private static final String TRACKED_RANGE_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.entitynet.TrackedEntityFastRangeMixin";
    private static final List<String> KRYPTON_MIXINS = List.of(
            "dev.hoyin1600p.vhaccelerator.mixin.entitynet.FriendlyByteBufVarIntMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.entitynet.Varint21FrameDecoderMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.entitynet.Varint21LengthFieldPrependerMixin"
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
        b.optimizeEntityAndNetwork = true;
        return b;
    }

    @Test
    void appliesOnBothPhysicalSidesWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            assertTrue(rules.shouldApply(COLLIDE_MIXIN));
            assertTrue(rules.shouldApply(TRACKED_RANGE_MIXIN));
            for (String mixin : KRYPTON_MIXINS) {
                assertTrue(rules.shouldApply(mixin), "Expected apply for " + mixin);
            }
        }
    }

    @Test
    void yieldsIndependentlyToCompetingEntityAndNetworkMods() {
        GateFactsBuilder withVmp = baseline(false);
        withVmp.vmpLoaded = true;
        MixinGateRules vmpRules = new MixinGateRules(withVmp.build(), NO_BACKPORTS);
        assertFalse(vmpRules.shouldApply(COLLIDE_MIXIN));
        assertFalse(vmpRules.shouldApply(TRACKED_RANGE_MIXIN));
        for (String mixin : KRYPTON_MIXINS) {
            assertTrue(vmpRules.shouldApply(mixin), "Network mixins should stay on when only VMP is loaded");
        }

        GateFactsBuilder withCanary = baseline(false);
        withCanary.canaryLoaded = true;
        MixinGateRules canaryRules = new MixinGateRules(withCanary.build(), NO_BACKPORTS);
        assertFalse(canaryRules.shouldApply(COLLIDE_MIXIN));
        assertTrue(canaryRules.shouldApply(TRACKED_RANGE_MIXIN));
        for (String mixin : KRYPTON_MIXINS) {
            assertTrue(canaryRules.shouldApply(mixin));
        }

        GateFactsBuilder withKrypton = baseline(true);
        withKrypton.kryptonLoaded = true;
        MixinGateRules kryptonRules = new MixinGateRules(withKrypton.build(), NO_BACKPORTS);
        assertTrue(kryptonRules.shouldApply(COLLIDE_MIXIN));
        assertTrue(kryptonRules.shouldApply(TRACKED_RANGE_MIXIN));
        for (String mixin : KRYPTON_MIXINS) {
            assertFalse(kryptonRules.shouldApply(mixin));
        }

        GateFactsBuilder withPluto = baseline(false);
        withPluto.plutoLoaded = true;
        MixinGateRules plutoRules = new MixinGateRules(withPluto.build(), NO_BACKPORTS);
        assertTrue(plutoRules.shouldApply(COLLIDE_MIXIN));
        assertTrue(plutoRules.shouldApply(TRACKED_RANGE_MIXIN));
        for (String mixin : KRYPTON_MIXINS) {
            assertFalse(plutoRules.shouldApply(mixin));
        }

        GateFactsBuilder withPacketSizeMod = baseline(false);
        withPacketSizeMod.packetSizeModLoaded = true;
        MixinGateRules packetSizeRules = new MixinGateRules(withPacketSizeMod.build(), NO_BACKPORTS);
        assertTrue(packetSizeRules.shouldApply(COLLIDE_MIXIN));
        assertTrue(packetSizeRules.shouldApply(TRACKED_RANGE_MIXIN));
        assertTrue(packetSizeRules.shouldApply(KRYPTON_MIXINS.get(0)),
                "FriendlyByteBufVarIntMixin should remain active with packet-size mods");
        assertFalse(packetSizeRules.shouldApply(KRYPTON_MIXINS.get(1)),
                "Varint21FrameDecoderMixin must yield to packet-size mods");
        assertFalse(packetSizeRules.shouldApply(KRYPTON_MIXINS.get(2)),
                "Varint21LengthFieldPrependerMixin must yield to packet-size mods");
    }

    @Test
    void respectsDisableAndDiscoveryFailure() {
        GateFactsBuilder disabled = baseline(false);
        disabled.optimizeEntityAndNetwork = false;
        assertAllBlocked(disabled);

        GateFactsBuilder failed = baseline(true);
        failed.modDiscoveryFailed = true;
        assertAllBlocked(failed);
    }

    private static void assertAllBlocked(GateFactsBuilder builder) {
        MixinGateRules rules = new MixinGateRules(builder.build(), NO_BACKPORTS);
        assertFalse(rules.shouldApply(COLLIDE_MIXIN));
        assertFalse(rules.shouldApply(TRACKED_RANGE_MIXIN));
        for (String mixin : KRYPTON_MIXINS) {
            assertFalse(rules.shouldApply(mixin), "Expected block for " + mixin);
        }
    }
}
