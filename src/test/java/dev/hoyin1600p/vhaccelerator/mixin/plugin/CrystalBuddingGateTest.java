package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.lang.reflect.Proxy;
import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.Test;

class CrystalBuddingGateTest {
    private static final String MIXIN = "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters."
            + "CrystalBuddingChunkLoadMixin";

    @Test
    void buddingGateNeedsOnlyVaultPresenceOnEitherPhysicalSide() {
        // Any config/ownership query at gate time is a bug: the setting must be read live.
        GateInputs inputs = (GateInputs) Proxy.newProxyInstance(GateInputs.class.getClassLoader(),
                new Class<?>[] {GateInputs.class}, (proxy, method, args) -> {
                    throw new AssertionError("Unexpected gate input: " + method.getName());
                });
        for (boolean client : new boolean[] {false, true}) {
            for (boolean vault : new boolean[] {false, true}) {
                GateFactsBuilder facts = new GateFactsBuilder();
                facts.physicalClient = client;
                facts.vaultHuntersLoaded = vault;
                assertEquals(vault, new MixinGateRules(facts.build(), inputs).shouldApply(MIXIN));
            }
        }
    }

    @Test
    void existingVaultClientHooksRemainDisabledOnDedicatedServer() {
        GateFactsBuilder facts = new GateFactsBuilder();
        facts.vaultHuntersLoaded = true;
        GateInputs inputs = (GateInputs) Proxy.newProxyInstance(GateInputs.class.getClassLoader(),
                new Class<?>[] {GateInputs.class}, (proxy, method, args) -> false);
        assertFalse(new MixinGateRules(facts.build(), inputs).shouldApply(
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.CascadeFilterFirstMixin"));
    }

    @Test
    void challengeUnloadGuardMixinsNeedOnlyVaultPresenceOnEitherPhysicalSide() {
        GateInputs inputs = (GateInputs) Proxy.newProxyInstance(GateInputs.class.getClassLoader(),
                new Class<?>[] {GateInputs.class}, (proxy, method, args) -> {
                    throw new AssertionError("Unexpected gate input: " + method.getName());
                });
        for (String mixin : List.of(
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.ChallengeDataAccessor",
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.ChallengeDataNullKeyGuardMixin",
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.ChallengeDataUnloadGuardMixin",
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.ChallengeManagerUnloadGuardMixin",
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.ChallengeControllerNullGuardMixin",
                "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.EliteControllerNullZoneMixin")) {
            for (boolean client : new boolean[] {false, true}) {
                for (boolean vault : new boolean[] {false, true}) {
                    GateFactsBuilder facts = new GateFactsBuilder();
                    facts.physicalClient = client;
                    facts.vaultHuntersLoaded = vault;
                    assertEquals(vault, new MixinGateRules(facts.build(), inputs).shouldApply(mixin),
                            mixin + " client=" + client + " vault=" + vault);
                }
            }
        }
    }

    @Test
    void commonCorrectnessSettingDefaultsOnWithoutRestart() {
        ForgeConfigSpec.ValueSpec spec = VHAcceleratorConfig.COMMON_SPEC.getSpec().get(
                List.of("compatibility", "fixBuddingCrystalChunkLoad"));
        assertEquals(Boolean.TRUE, spec.getDefault());
        assertFalse(spec.needsWorldRestart());
        assertTrue(spec.getComment().contains("Read live"));

        ForgeConfigSpec.ValueSpec challengeSpec = VHAcceleratorConfig.COMMON_SPEC.getSpec().get(
                List.of("compatibility", "fixVaultChallengeUnloadHang"));
        assertEquals(Boolean.TRUE, challengeSpec.getDefault());
        assertFalse(challengeSpec.needsWorldRestart());
        assertTrue(challengeSpec.getComment().contains("Read live"));

        ForgeConfigSpec.ValueSpec controllerSpec = VHAcceleratorConfig.COMMON_SPEC.getSpec().get(
                List.of("compatibility", "fixVaultChallengeControllerNpe"));
        assertEquals(Boolean.TRUE, controllerSpec.getDefault());
        assertFalse(controllerSpec.needsWorldRestart());
        assertTrue(controllerSpec.getComment().contains("Read live"));
    }
}
