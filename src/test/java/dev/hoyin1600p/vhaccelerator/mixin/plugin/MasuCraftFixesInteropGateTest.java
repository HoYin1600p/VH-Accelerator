package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies mixin gating and third-party interop yielding for the five clean-room fixes:
 * <ol>
 *   <li>Off-thread disconnect deadlock protection ({@code OffThreadDisconnectDeadlockMixin})</li>
 *   <li>Dead-vault login rescue ({@code DeadVaultLoginRescueMixin})</li>
 *   <li>Refined Storage crafting task save preservation ({@code RsCraftingTaskSaveMixin})</li>
 *   <li>Refined Storage unloaded-chunk skip/adoption/reconnect (5 mixins)</li>
 *   <li>Quark deterministic module registration ordering ({@code QuarkModuleOrderMixin})</li>
 * </ol>
 */
final class MasuCraftFixesInteropGateTest {
    private static final String BASE = "dev.hoyin1600p.vhaccelerator.mixin.";
    private static final String DISCONNECT = BASE + "bugfix.OffThreadDisconnectDeadlockMixin";
    private static final String DEAD_VAULT = BASE + "compat.vaulthunters.DeadVaultLoginRescueMixin";
    private static final String RS_CRAFTING = BASE + "compat.refinedstorage.RsCraftingTaskSaveMixin";
    private static final List<String> RS_UNLOADED = List.of(
            BASE + "compat.refinedstorage.RsNetworkUnloadedSkipMixin",
            BASE + "compat.refinedstorage.RsNetworkNodeGraphUnloadedMixin",
            BASE + "compat.refinedstorage.RsNetworkNodeGraphOperatorAdoptMixin",
            BASE + "compat.refinedstorage.RsNetworkListenerUnloadedMixin",
            BASE + "compat.refinedstorage.RsNetworkNodeLoadTrackMixin"
    );
    private static final String QUARK = BASE + "compat.quark.QuarkModuleOrderMixin";

    // Existing VHA mixins that must remain unaffected when MasuCraftFixes is present.
    private static final String SPAWN_SEARCH = BASE + "spawn.PlayerListSpawnSearchMixin";
    private static final String RECIPE_INDEX = BASE + "recipe.RecipeManagerIndexMixin";
    private static final String ALTAR_CONDUIT = BASE + "compat.modleaks.VaultIntegrationsAltarConduitLeakMixin";

    private static final GateInputs NOOP_INPUTS = new GateInputs() {
        @Override
        public boolean debugEnabled() {
            return false;
        }

        @Override
        public boolean vhaOwns(BackportFeature feature) {
            return true;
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

    private static GateFactsBuilder enabledBase(boolean physicalClient) {
        GateFactsBuilder b = new GateFactsBuilder();
        b.physicalClient = physicalClient;
        b.modListKnown = true;
        b.modDiscoveryFailed = false;
        b.commonMasterEnabled = true;

        b.vaultHuntersLoaded = true;
        b.refinedStorageLoaded = true;
        b.quarkLoaded = true;
        b.ae2Loaded = true;
        b.vaultIntegrationsLoaded = true;

        b.fixVanillaGameplayBugs = true;
        b.fixDeadVaultLoginRescue = true;
        b.preserveRefinedStorageCraftingTasks = true;
        b.skipUnloadedRefinedStorageTicking = true;
        b.sortQuarkModuleRegistration = true;

        b.skipReturningPlayerSpawnSearch = true;
        b.indexCraftingRecipes = true;
        b.fixModMemoryLeaks = true;
        return b;
    }

    private static List<String> allFiveFixMixins() {
        return List.of(
                DISCONNECT,
                DEAD_VAULT,
                RS_CRAFTING,
                RS_UNLOADED.get(0),
                RS_UNLOADED.get(1),
                RS_UNLOADED.get(2),
                RS_UNLOADED.get(3),
                RS_UNLOADED.get(4),
                QUARK
        );
    }

    @Test
    void allFiveFixesApplyOnBothClientAndDedicatedServerWhenEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(enabledBase(client).build(), NOOP_INPUTS);
            for (String mixin : allFiveFixMixins()) {
                assertTrue(rules.shouldApply(mixin),
                        "Expected " + mixin + " to apply on client=" + client);
            }
        }
    }

    @Test
    void allFiveFixesYieldWhenMasuCraftFixesLoadedWhileUnrelatedVhaMixinsStayActive() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder b = enabledBase(client);
            b.masuCraftFixesLoaded = true;
            MixinGateRules rules = new MixinGateRules(b.build(), NOOP_INPUTS);

            for (String mixin : allFiveFixMixins()) {
                assertFalse(rules.shouldApply(mixin),
                        "Expected " + mixin + " to yield to MasuCraftFixes on client=" + client);
            }
            assertTrue(rules.shouldApply(SPAWN_SEARCH), "PlayerListSpawnSearchMixin must stay active");
            assertTrue(rules.shouldApply(RECIPE_INDEX), "RecipeManagerIndexMixin must stay active");
            assertTrue(rules.shouldApply(ALTAR_CONDUIT), "VaultIntegrationsAltarConduitLeakMixin must stay active");
        }
    }

    @Test
    void offThreadDisconnectFixStaysActiveAlongsideDebugifyAndNeruina() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder b = enabledBase(client);
            b.debugifyLoaded = true;
            b.neruinaLoaded = true;
            MixinGateRules rules = new MixinGateRules(b.build(), NOOP_INPUTS);

            assertTrue(rules.shouldApply(DISCONNECT),
                    "OffThreadDisconnectDeadlockMixin must not yield to Debugify or Neruina");
            assertFalse(rules.shouldApply(BASE + "bugfix.ServerPlayerTeleportSyncMixin"),
                    "Other gameplay bugfixes still yield to Debugify");
        }
    }

    @Test
    void refinedStorageFixesYieldWhenRsChunkFixLoaded() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder b = enabledBase(client);
            b.rsChunkFixLoaded = true;
            MixinGateRules rules = new MixinGateRules(b.build(), NOOP_INPUTS);

            assertFalse(rules.shouldApply(RS_CRAFTING), "RsCraftingTaskSaveMixin must yield to RSChunkFix");
            for (String mixin : RS_UNLOADED) {
                assertFalse(rules.shouldApply(mixin), mixin + " must yield to RSChunkFix");
            }
            assertTrue(rules.shouldApply(DISCONNECT));
            assertTrue(rules.shouldApply(DEAD_VAULT));
            assertTrue(rules.shouldApply(QUARK));
        }
    }

    @Test
    void unloadedRsChunkFixYieldsWhenVaultIntegrationsRsChunkFixActiveWhileCraftingSaveStaysActive() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder b = enabledBase(client);
            b.vaultIntegrationsRsChunkFixActive = true;
            MixinGateRules rules = new MixinGateRules(b.build(), NOOP_INPUTS);

            for (String mixin : RS_UNLOADED) {
                assertFalse(rules.shouldApply(mixin),
                        mixin + " must yield when VaultIntegrations RS chunk fix is active");
            }
            assertTrue(rules.shouldApply(RS_CRAFTING),
                    "RsCraftingTaskSaveMixin must stay active when VaultIntegrations RS chunk fix is active");
        }
    }

    @Test
    void deadVaultRescueYieldsWhenVaultBuildShipsNativeDeadVaults() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder b = enabledBase(client);
            b.vaultDeadVaultsPresent = true;
            MixinGateRules rules = new MixinGateRules(b.build(), NOOP_INPUTS);

            assertFalse(rules.shouldApply(DEAD_VAULT),
                    "DeadVaultLoginRescueMixin must yield when Vault ships DeadVaults.class on client=" + client);
            assertTrue(rules.shouldApply(DISCONNECT));
            assertTrue(rules.shouldApply(RS_CRAFTING));
            for (String mixin : RS_UNLOADED) {
                assertTrue(rules.shouldApply(mixin));
            }
            assertTrue(rules.shouldApply(QUARK));
        }
    }

    @Test
    void offThreadDisconnectYieldsWhenVaultShipsNativeFixWhileOtherFourFixesStayActive() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder b = enabledBase(client);
            b.vaultOffThreadDisconnectFixed = true;
            MixinGateRules rules = new MixinGateRules(b.build(), NOOP_INPUTS);

            assertFalse(rules.shouldApply(DISCONNECT),
                    "OffThreadDisconnectDeadlockMixin must yield when Vault ships native disconnect fix on client="
                            + client);
            assertTrue(rules.shouldApply(DEAD_VAULT));
            assertTrue(rules.shouldApply(RS_CRAFTING));
            for (String mixin : RS_UNLOADED) {
                assertTrue(rules.shouldApply(mixin));
            }
            assertTrue(rules.shouldApply(QUARK));
        }
    }

    @Test
    void failClosedResourceProbeReturnsTrueWhenModListIsUnavailable() {
        assertTrue(ModPresence.hasResourceFailClosed(
                null, "the_vault", "iskallia/vault/world/data/DeadVaults.class"));
        assertTrue(ModPresence.hasResourceFailClosed(
                null, "vaultintegrations", "iskallia/vaultintegrations/storage/StorageFix.class"));
        assertFalse(ModPresence.hasResource(
                null, "the_vault", "iskallia/vault/world/data/DeadVaults.class"));
    }

    @Test
    void allFiveFixesFailClosedOnDiscoveryFailureUnknownModListOrDisabledToggles() {
        // modDiscoveryFailed == true
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder failed = enabledBase(client);
            failed.modDiscoveryFailed = true;
            MixinGateRules rules = new MixinGateRules(failed.build(), NOOP_INPUTS);
            for (String mixin : allFiveFixMixins()) {
                assertFalse(rules.shouldApply(mixin), mixin + " must fail closed on modDiscoveryFailed");
            }
        }

        // modListKnown == false
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder unknown = enabledBase(client);
            unknown.modListKnown = false;
            MixinGateRules rules = new MixinGateRules(unknown.build(), NOOP_INPUTS);
            for (String mixin : allFiveFixMixins()) {
                assertFalse(rules.shouldApply(mixin), mixin + " must fail closed when modListKnown is false");
            }
        }

        // Individual toggles disabled
        GateFactsBuilder noBugfix = enabledBase(false);
        noBugfix.fixVanillaGameplayBugs = false;
        assertFalse(new MixinGateRules(noBugfix.build(), NOOP_INPUTS).shouldApply(DISCONNECT));

        GateFactsBuilder noDeadVault = enabledBase(false);
        noDeadVault.fixDeadVaultLoginRescue = false;
        assertFalse(new MixinGateRules(noDeadVault.build(), NOOP_INPUTS).shouldApply(DEAD_VAULT));

        GateFactsBuilder noRsCrafting = enabledBase(false);
        noRsCrafting.preserveRefinedStorageCraftingTasks = false;
        assertFalse(new MixinGateRules(noRsCrafting.build(), NOOP_INPUTS).shouldApply(RS_CRAFTING));

        GateFactsBuilder noRsUnloaded = enabledBase(false);
        noRsUnloaded.skipUnloadedRefinedStorageTicking = false;
        MixinGateRules noRsUnloadedRules = new MixinGateRules(noRsUnloaded.build(), NOOP_INPUTS);
        for (String mixin : RS_UNLOADED) {
            assertFalse(noRsUnloadedRules.shouldApply(mixin));
        }

        GateFactsBuilder noQuark = enabledBase(false);
        noQuark.sortQuarkModuleRegistration = false;
        assertFalse(new MixinGateRules(noQuark.build(), NOOP_INPUTS).shouldApply(QUARK));

        // Missing target mod dependencies
        GateFactsBuilder noVault = enabledBase(false);
        noVault.vaultHuntersLoaded = false;
        assertFalse(new MixinGateRules(noVault.build(), NOOP_INPUTS).shouldApply(DEAD_VAULT));

        GateFactsBuilder noRs = enabledBase(false);
        noRs.refinedStorageLoaded = false;
        MixinGateRules noRsRules = new MixinGateRules(noRs.build(), NOOP_INPUTS);
        assertFalse(noRsRules.shouldApply(RS_CRAFTING));
        for (String mixin : RS_UNLOADED) {
            assertFalse(noRsRules.shouldApply(mixin));
        }

        GateFactsBuilder noQuarkMod = enabledBase(false);
        noQuarkMod.quarkLoaded = false;
        assertFalse(new MixinGateRules(noQuarkMod.build(), NOOP_INPUTS).shouldApply(QUARK));
    }
}
