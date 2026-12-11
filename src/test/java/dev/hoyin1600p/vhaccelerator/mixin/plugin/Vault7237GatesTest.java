package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

/** Verifies Forge-version gates for Vault cascade stack indexing and empty ItemStack links. */
class Vault7237GatesTest {
    private static final String EMPTY_STACK_MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.leaks.ItemStackEmptyRepresentationMixin";

    @Test
    void cascadeGateFollowsVaultVersionAcrossRemasteredOriginalMvpAndAsgard() {
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-20.0.3-remastered.6883"));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-22.0.0-remastered.7152"));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-22.0.0-remastered.7209"));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-22.0.1-remastered.7226"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-22.0.1-remastered.7237"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-22.0.1-remastered.7249"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-22.0.2-remastered.7275"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-22.0.3-remastered.7285"));

        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-3.21.5.6573"));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-3.21.6.6884"));
        // Custom MVP 3.21.62 (no bblib dependency) still scans and needs VHA's cascade index.
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-3.21.62"));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-3.21.62", false));
        // Asgard / Wold's 3.21.62+ (declares bblib dependency) already indexes modifiers.
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-3.21.62", true));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-3.21.77", true));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-3.22.0.7210"));
        assertTrue(ModPresence.cascadeStacksScanned("1.18.2-3.22.1.7227"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-3.22.2.7276"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-3.22.3.7286"));

        // Unknown / unparseable / unknown-flavor versions fail closed (do not apply VHA's mixin).
        assertFalse(ModPresence.cascadeStacksScanned(null));
        assertFalse(ModPresence.cascadeStacksScanned("0.0NONE"));
        assertFalse(ModPresence.cascadeStacksScanned("1.18.2-22.0.0-custom.7100"));
    }

    @Test
    void emptyItemStackGateDetectsVault7237AndLaterByVersion() {
        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-20.0.3-remastered.6883"));
        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-22.0.0-remastered.7209"));
        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-22.0.1-remastered.7226"));
        assertTrue(ModPresence.emptyItemStackFixed("1.18.2-22.0.1-remastered.7237"));
        assertTrue(ModPresence.emptyItemStackFixed("1.18.2-22.0.1-remastered.7249"));
        assertTrue(ModPresence.emptyItemStackFixed("1.18.2-22.0.2-remastered.7275"));
        assertTrue(ModPresence.emptyItemStackFixed("1.18.2-22.0.3-remastered.7285"));

        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-3.21.6.6884"));
        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-3.21.62"));
        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-3.22.0.7210"));
        assertFalse(ModPresence.emptyItemStackFixed("1.18.2-3.22.1.7227"));
        assertTrue(ModPresence.emptyItemStackFixed("1.18.2-3.22.2.7276"));
        assertTrue(ModPresence.emptyItemStackFixed("1.18.2-3.22.3.7286"));

        assertFalse(ModPresence.emptyItemStackFixed(null));
        assertFalse(ModPresence.emptyItemStackFixed("0.0NONE"));
    }

    @Test
    void emptyItemStackMixinStepsAsideWhenVaultFixesIt() {
        GateFactsBuilder withoutFix = new GateFactsBuilder();
        withoutFix.physicalClient = true;
        withoutFix.modListKnown = true;
        withoutFix.releaseLevelPinningReferences = true;
        withoutFix.vaultEmptyItemStackFixed = false;

        GateFactsBuilder withFix = new GateFactsBuilder();
        withFix.physicalClient = true;
        withFix.modListKnown = true;
        withFix.releaseLevelPinningReferences = true;
        withFix.vaultEmptyItemStackFixed = true;

        assertTrue(new MixinGateRules(withoutFix.build(), NO_OP_INPUTS).shouldApply(EMPTY_STACK_MIXIN));
        assertFalse(new MixinGateRules(withFix.build(), NO_OP_INPUTS).shouldApply(EMPTY_STACK_MIXIN));
    }

    private static final GateInputs NO_OP_INPUTS = new GateInputs() {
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
    };
}
