package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import org.junit.jupiter.api.Test;

class RecipeIndexGateTest {
    private static final String RECIPE_MANAGER =
            "dev.hoyin1600p.vhaccelerator.mixin.recipe.RecipeManagerIndexMixin";
    private static final String INGREDIENT_INVALIDATION =
            "dev.hoyin1600p.vhaccelerator.mixin.recipe.IngredientInvalidationMixin";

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
        b.indexCraftingRecipes = true;
        return b;
    }

    @Test
    void appliesOnBothPhysicalSidesWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), NO_BACKPORTS);
            assertTrue(rules.shouldApply(RECIPE_MANAGER));
            assertTrue(rules.shouldApply(INGREDIENT_INVALIDATION));
        }
    }

    @Test
    void respectsConfigDisableFastSuiteYieldAndDiscoveryFailure() {
        GateFactsBuilder disabled = baseline(false);
        disabled.indexCraftingRecipes = false;
        MixinGateRules disabledRules = new MixinGateRules(disabled.build(), NO_BACKPORTS);
        assertFalse(disabledRules.shouldApply(RECIPE_MANAGER));
        assertFalse(disabledRules.shouldApply(INGREDIENT_INVALIDATION));

        GateFactsBuilder withFastSuite = baseline(true);
        withFastSuite.fastSuiteLoaded = true;
        MixinGateRules fsRules = new MixinGateRules(withFastSuite.build(), NO_BACKPORTS);
        assertFalse(fsRules.shouldApply(RECIPE_MANAGER));
        assertFalse(fsRules.shouldApply(INGREDIENT_INVALIDATION));

        GateFactsBuilder failed = baseline(false);
        failed.modDiscoveryFailed = true;
        MixinGateRules failedRules = new MixinGateRules(failed.build(), NO_BACKPORTS);
        assertFalse(failedRules.shouldApply(RECIPE_MANAGER));
        assertFalse(failedRules.shouldApply(INGREDIENT_INVALIDATION));
    }
}
