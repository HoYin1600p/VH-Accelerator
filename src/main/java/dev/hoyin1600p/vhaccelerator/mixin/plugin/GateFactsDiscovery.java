package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.backport.BootstrapBackportConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCommonConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.shape.ShapeLaunchPolicy;
import dev.hoyin1600p.vhaccelerator.compat.farsight.FarsightBoundOwner;
import dev.hoyin1600p.vhaccelerator.compat.ferritecore.FerriteCorePropertyMaps;
import dev.hoyin1600p.vhaccelerator.compat.smoothboot.SmoothBootThreadPriorities;
import dev.hoyin1600p.vhaccelerator.compat.targetdummy.TargetDummySetupFix;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultVersion;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.LoadingModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Reads the loaded-mod list and launch configuration into {@link GateFacts} during mixin selection. */
public final class GateFactsDiscovery {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");

    private GateFactsDiscovery() {
    }

    /** Never throws: a failed mod-list query is recorded in the facts instead. */
    public static GateFacts discover() {
        GateFactsBuilder b = new GateFactsBuilder();
        b.commonMasterEnabled = !BootstrapCompareMode.enabled()
                && BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true);
        b.indexCraftTweakerRecipeRemovals = BootstrapCommonConfig.bool(
                "optimizations", "indexCraftTweakerRecipeRemovals", true);
        b.decocraftTrimmingEnabled = BootstrapCommonConfig.bool("compatibility", "trimDecocraftModels", true);
        // Dedicated servers only; a client decides at run time from its own launch snapshot.
        b.launchShapeCache = ShapeLaunchPolicy.serverSelected(ShapeLaunchPolicy.Feature.CACHE);
        b.flatShapeMerger = ShapeLaunchPolicy.serverSelected(ShapeLaunchPolicy.Feature.MERGER);
        b.compactBuildingGadgetsTemplates = BootstrapCommonConfig.bool(
                "compatibility", "compactBuildingGadgetsTemplates", true);
        b.skipReturningPlayerSpawnSearch = !BootstrapCompareMode.enabled()
                && BootstrapCommonConfig.bool(
                        "optimizations", "enableCommonOptimizations", true)
                && BootstrapCommonConfig.bool(
                        "optimizations", "skipReturningPlayerSpawnSearch", true);
        b.optimizeChunkLighting = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "optimizeChunkLighting", true);
        b.fixVanillaAndForgeMemoryLeaks = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "fixVanillaAndForgeMemoryLeaks", true);
        b.fixModMemoryLeaks = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "compatibility", "fixModMemoryLeaks", true);
        b.optimizeWorldgen = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "optimizeWorldgen", true);
        b.hardenPacketAndNbtParsing = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "hardenPacketAndNbtParsing", true);
        b.indexCraftingRecipes = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "indexCraftingRecipes", true);
        b.optimizeServerTick = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "optimizeServerTick", true);
        b.optimizeStructureAndChunkGen = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "optimizeStructureAndChunkGen", true);
        b.optimizeEntityAndNetwork = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "optimizeEntityAndNetwork", true);
        b.fixVanillaGameplayBugs = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "fixVanillaGameplayBugs", true);
        b.guardTickingCrashExceptions = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "optimizations", "guardTickingCrashExceptions", false);
        b.fixDeadVaultLoginRescue = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "compatibility", "fixDeadVaultLoginRescue", true);
        b.preserveRefinedStorageCraftingTasks = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "compatibility", "preserveRefinedStorageCraftingTasks", true);
        b.skipUnloadedRefinedStorageTicking = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "compatibility", "skipUnloadedRefinedStorageTicking", true);
        b.sortQuarkModuleRegistration = b.commonMasterEnabled
                && BootstrapCommonConfig.bool(
                        "compatibility", "sortQuarkModuleRegistration", true);
        b.suppressLightspeedCaches = BootstrapCommonConfig.bool(
                "compatibility", "suppressLightspeedCaches", true);
        b.bootstrapConfigValid = BootstrapCommonConfig.boolValid("optimizations", "enableCommonOptimizations")
                && BootstrapCommonConfig.boolValid("compatibility", "suppressLightspeedCaches")
                && BootstrapCompareMode.captureValid()
                && BootstrapBackportConfig.captureValid(BackportFeature.RESOURCE_PACK_INDEXING);
        boolean compareMode = BootstrapCompareMode.enabled();
        b.optimizeVaultGeneration = resolveOptimizeVaultGeneration(
                compareMode,
                b.commonMasterEnabled,
                BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneration", true));
        b.optimizeVaultTemplateLoading = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultTemplateLoading", true);
        b.optimizeVaultStreamingNbtLoad = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultStreamingNbtLoad", true);
        b.optimizeVaultRoomCachePrefetch = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultRoomCachePrefetch", true);
        b.optimizeVaultJigsawPrefetch = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultJigsawPrefetch", true);
        b.optimizeVaultGeneratorPool = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneratorPool", true);
        b.optimizeVaultSectionSlicing = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultSectionSlicing", true);
        b.optimizeVaultSectionEviction = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultSectionEviction", true);
        b.optimizeVaultSectionPlacement = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultSectionPlacement", true);
        b.optimizeVaultPartialBlockState = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultPartialBlockState", true);
        b.optimizeVaultTileMapper = b.optimizeVaultGeneration
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultTileMapper", true);
        try {
            Class.forName(
                    "optifine.OptiFineTransformationService",
                    false,
                    GateFactsDiscovery.class.getClassLoader()
            );
            b.optifinePresent = true;
        } catch (ClassNotFoundException ignored) {
            b.optifinePresent = false;
        } catch (RuntimeException | LinkageError failure) {
            b.optifinePresent = true;
            LOGGER.debug(
                    "Could not safely exclude OptiFine from vanilla resource indexing",
                    failure
            );
        }
        Dist dist = FMLEnvironment.dist;
        b.physicalClient = dist == Dist.CLIENT;
        b.dedicatedServer = dist == Dist.DEDICATED_SERVER;
        try {
            LoadingModList modList = LoadingModList.get();
            b.modListKnown = modList != null;
            // Budding crystal correctness hooks run on both physical sides.
            b.vaultHuntersLoaded = modList != null && modList.getModFileById("the_vault") != null;
            if (b.vaultHuntersLoaded) {
                var parsedVault = VaultVersion.fromLoadingModList(modList);
                if (parsedVault.isEmpty() || !parsedVault.get().isKnownTrack()) {
                    LOGGER.info(
                            "Unrecognized the_vault version '{}'; keeping conservative Vault version gates",
                            VaultVersion.rawFromLoadingModList(modList).orElse("<missing>")
                    );
                }
            }
            b.vhapiLoaded = modList != null && modList.getModFileById("vhapi") != null;
            b.vaultCdfCompatible = !b.vhapiLoaded && ModPresence.vaultCdfCompatible(modList);
            b.vaultCdfLazyCompatible = ModPresence.vaultCdfLazyCompatible(modList);
            b.worldZonesCompaction = !b.physicalClient && b.commonMasterEnabled && !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("compatibility", "compactWorldZonesMemberships", true)
                    && ModPresence.worldZonesCompatible(modList);
            b.targetDummySetupFix = ModPresence.hasVersion(modList, "dummmmmmy", "1.18-1.5.2")
                    && TargetDummySetupFix.enabled();
            b.modernFixLoaded = modList != null && modList.getModFileById("modernfix") != null;
            try {
                b.lightspeedLoaded = modList != null
                        && modList.getModFileById(LightspeedCoordinator.LIGHTSPEED_MOD_ID) != null;
                b.lightspeedPresenceKnown = true;
            } catch (RuntimeException | LinkageError failure) {
                b.lightspeedPresenceKnown = false;
                b.lightspeedLoaded = false;
                b.lightspeedSuppressionSupported = false;
                b.lightspeedAuthorizedArchive = null;
                LOGGER.debug("Lightspeed presence could not be probed during mixin selection", failure);
            }
            if (b.lightspeedLoaded && b.dedicatedServer) {
                try {
                    b.lightspeedAuthorizedArchive = ModPresence.lightspeedAuthorizedArchive(modList);
                    b.lightspeedSuppressionSupported = b.lightspeedAuthorizedArchive != null;
                } catch (RuntimeException | LinkageError failure) {
                    b.lightspeedSuppressionSupported = false;
                    b.lightspeedAuthorizedArchive = null;
                    LOGGER.debug("Lightspeed archive could not be verified during mixin selection", failure);
                }
            }
            b.architecturyLoaded = modList != null && modList.getModFileById("architectury") != null;
            b.ctmInstalled = modList != null && modList.getModFileById("ctm") != null;
            b.buildScapeInstalled = modList != null
                    && modList.getModFileById("buildscape") != null;
            b.buildScapeReloadBarrierFix = b.buildScapeInstalled
                    && ModPresence.hasResource(modList, "buildscape",
                    "com/kingodogo/buildscape/mixin/SimpleReloadInstanceMixin.class");
            b.smoothBootPriorityRestore = modList != null
                    && modList.getModFileById("smoothboot") != null
                    && !BootstrapCompareMode.enabled()
                    && SmoothBootThreadPriorities.enabled();
            b.ferriteCoreLoaded = modList != null
                    && modList.getModFileById("ferritecore") != null;
            b.canaryLoaded = modList != null && modList.getModFileById("canary") != null;
            b.lithiumLoaded = modList != null && modList.getModFileById("lithium") != null;
            b.lightEngineOverrideLoaded = modList != null && (
                    modList.getModFileById("starlight") != null
                            || modList.getModFileById("phosphor") != null
                            || modList.getModFileById("radon") != null
                            || modList.getModFileById("alfheim") != null
            );
            b.forgetMeChunkLoaded = modList != null
                    && modList.getModFileById("forgetmechunk") != null;
            b.debugifyLoaded = modList != null
                    && modList.getModFileById("debugify") != null;
            b.memoryLeakFixLoaded = modList != null
                    && modList.getModFileById("memoryleakfix") != null;
            b.allTheLeaksLoaded = modList != null
                    && modList.getModFileById("alltheleaks") != null;
            b.putAPlugInItLoaded = modList != null
                    && modList.getModFileById("putapluginit") != null;
            b.saturnLoaded = modList != null
                    && modList.getModFileById("saturn") != null;
            b.curiosLoaded = modList != null
                    && modList.getModFileById("curios") != null;
            b.sparkLoaded = modList != null
                    && modList.getModFileById("spark") != null;
            b.pneumaticCraftLoaded = modList != null
                    && modList.getModFileById("pneumaticcraft") != null;
            b.vaultIntegrationsLoaded = modList != null
                    && modList.getModFileById("vaultintegrations") != null;
            b.ae2Loaded = modList != null
                    && modList.getModFileById("ae2") != null;
            b.refinedStorageLoaded = modList != null
                    && modList.getModFileById("refinedstorage") != null;
            b.terraBlenderLoaded = modList != null
                    && modList.getModFileById("terrablender") != null;
            b.terraBlenderFixLoaded = modList != null
                    && modList.getModFileById("terrablenderfix") != null;
            b.crashExploitFixerLoaded = modList != null
                    && modList.getModFileById("crashexploitfixer") != null;
            b.fastSuiteLoaded = modList != null
                    && modList.getModFileById("fastsuite") != null;
            b.radiumLoaded = modList != null
                    && modList.getModFileById("radium") != null;
            b.structureLayoutOptimizerLoaded = modList != null
                    && modList.getModFileById("structure_layout_optimizer") != null;
            b.noisiumLoaded = modList != null
                    && modList.getModFileById("noisium") != null;
            b.c2meLoaded = modList != null
                    && modList.getModFileById("c2me") != null;
            b.vmpLoaded = modList != null
                    && modList.getModFileById("vmp") != null;
            b.kryptonLoaded = modList != null && (
                    modList.getModFileById("krypton") != null
                            || modList.getModFileById("kryptonreforged") != null
            );
            b.plutoLoaded = modList != null
                    && modList.getModFileById("pluto") != null;
            b.packetSizeModLoaded = modList != null && (
                    modList.getModFileById("packetfixer") != null
                            || modList.getModFileById("xlpackets") != null
                            || modList.getModFileById("xlpacket") != null
                            || modList.getModFileById("connectivity") != null
                            || modList.getModFileById("biggerpacketsplease") != null
                            || modList.getModFileById("packetsizedoubler") != null
                            || modList.getModFileById("packet_size_doubler") != null
                            || modList.getModFileById("randompatches") != null
                            || modList.getModFileById("notenoughbandwidth") != null
            );
            b.neruinaLoaded = modList != null && (
                    modList.getModFileById("neruina") != null
                            || modList.getModFileById("errormanager") != null
            );
            b.masuCraftFixesLoaded = modList != null
                    && modList.getModFileById("masucraftfixes") != null;
            b.rsChunkFixLoaded = modList != null
                    && modList.getModFileById("rschunkfix") != null;
            b.quarkLoaded = modList != null
                    && modList.getModFileById("quark") != null;
            b.vaultDeadVaultsPresent = b.vaultHuntersLoaded
                    && ModPresence.vaultDeadVaultsPresent(modList);
            b.vaultOffThreadDisconnectFixed = b.vaultHuntersLoaded
                    && ModPresence.vaultOffThreadDisconnectFixed(modList);
            b.vaultChallengeControllerFixed = b.vaultHuntersLoaded
                    && ModPresence.vaultChallengeControllerFixed(modList);
            boolean viStorageFixPresent = b.vaultIntegrationsLoaded
                    && ModPresence.hasResourceFailClosed(modList, "vaultintegrations",
                            "iskallia/vaultintegrations/storage/StorageFix.class");
            b.vaultIntegrationsRsChunkFixActive = viStorageFixPresent
                    && dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RefinedStorageCompatLayouts
                            .isVaultIntegrationsRsChunkFixActive(GateFactsDiscovery.class.getClassLoader(), true);
            // Both sides: Decocraft parses its Blockbench models at block registration.
            b.decocraftCompatible = ModPresence.hasVersion(
                    modList,
                    "decocraft",
                    "3.0.4-1.18.2"
            );
            b.copycatsLoaded = modList != null && modList.getModFileById("copycats") != null;
            b.create051i = ModPresence.hasVersion(modList, "create", "0.5.1.i");
            b.geckoLib3057 = ModPresence.hasVersion(modList, "geckolib3", "3.0.57");
            b.arsNouveauGeckoLib = ModPresence.hasVersion(modList, "ars_nouveau", "2.9.0");
            b.everyCompatPackCache = (ModPresence.hasVersion(modList, "selene", "1.18.2-1.17.14")
                    || ModPresence.hasVersion(modList, "selene", "1.18.2-1.17.17"))
                    && (ModPresence.hasVersion(modList, "everycomp", "1.18.2-1.5.18")
                    || ModPresence.hasVersion(modList, "everycomp", "1.18.2-1.6.7"));
            b.parallelKubeJsFilters = ModPresence.hasVersion(modList, "kubejs", "1802.5.5-build.569")
                    && !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool(
                            "optimizations", "parallelKubeJsRecipeFilters", true);
            b.indexKubeJsRecipeRemovals = ModPresence.hasVersion(modList, "kubejs", "1802.5.5-build.569")
                    && !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool(
                            "optimizations", "indexKubeJsRecipeRemovals", true);
            b.asyncChunkDiskReads = !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool(
                            "optimizations", "asyncChunkDiskReads", true);
            b.indexObjectHolderDispatch = b.commonMasterEnabled && !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("optimizations", "indexObjectHolderDispatch", true);
            // Dedicated servers only; the shape of StateDefinition itself is checked by the compat group preflight.
            b.lazyStatePropertyCodecs = !b.physicalClient && b.commonMasterEnabled && !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("optimizations", "lazyBlockStatePropertyCodecs", true);
            // Both sides: Forge fills the block-state id map the same way on a client and a server. The map and
            // Forge layouts are checked at run time and any mismatch keeps the original fill.
            b.presizeBlockStateIdMap = b.commonMasterEnabled && !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("optimizations", "presizeBlockStateIdMap", true);
            b.releaseLevelPinningReferences = BootstrapCommonConfig.bool(
                    "compatibility", "releaseLevelPinningReferences", true);
            b.renderOptimizationLoaded = modList != null
                    && modList.getModFileById("vault_render_optimization") != null;
            b.ferriteCorePropertyMaps = ModPresence.hasVersion(modList, "ferritecore", "4.2.2")
                    && !BootstrapCompareMode.enabled()
                    && FerriteCorePropertyMaps.enabled();
            // Exact common-safe removal hooks also run on dedicated servers.
            b.craftTweakerRemovalsCompatible = ModPresence.hasVersion(
                    modList, "crafttweaker", "9.1.213");
            // Both sides: a singleplayer world loads AE2Things disks too. Presence only; the exact
            // class layout is checked by the compatibility group's preflight.
            b.ae2ThingsStringSharing = b.commonMasterEnabled
                    && modList != null && modList.getModFileById("ae2things") != null
                    && BootstrapCommonConfig.bool("compatibility", "shareAe2ThingsDiskStrings", true);
            // Both sides: the integrated server runs loot modifiers too. Presence only (LootJS applies its
            // filters through KubeJS, so both must be installed); the exact class layout is checked by the
            // compatibility group's preflight.
            b.lootJsRegexShortCircuit = b.commonMasterEnabled && !BootstrapCompareMode.enabled()
                    && modList != null && modList.getModFileById("lootjs") != null
                    && modList.getModFileById("kubejs") != null
                    && BootstrapCommonConfig.bool("compatibility", "shortCircuitLootJsRegexFilters", true);
            // Dedicated servers only: the converted-fuel lists exist for Thermal's JEI plugin, a client mod.
            // The exact class layout is checked by the compatibility group's preflight.
            b.thermalDeferredFuelLists = !b.physicalClient && b.commonMasterEnabled && !BootstrapCompareMode.enabled()
                    && modList != null && modList.getModFileById("thermal") != null
                    && BootstrapCommonConfig.bool("compatibility", "deferThermalConvertedFuels", true);
            b.buildingGadgetsTemplatesCompatible = !b.physicalClient && b.commonMasterEnabled
                    && b.compactBuildingGadgetsTemplates && ModPresence.buildingGadgetsTemplatesCompatible(modList);
            if (b.physicalClient) {
                b.jeiLoaded = modList != null && modList.getModFileById("jei") != null;
                if (b.jeiLoaded
                        && modList.findResource(
                                "mezz/jei/common/startup/JeiStarter.class"
                        ) != null) {
                    b.jeiGeneration = 10;
                } else if (b.jeiLoaded
                        && modList.findResource(
                                "mezz/jei/startup/JeiStarter.class"
                        ) != null) {
                    b.jeiGeneration = 9;
                }
                b.vaultCascadeScan = b.vaultHuntersLoaded && ModPresence.vaultStillScansCascadeStacks(modList);
                b.vaultEventDispatchCopies = b.vaultHuntersLoaded && ModPresence.vaultEventDispatchCopies(modList);
                b.vaultEmptyItemStackFixed = b.vaultHuntersLoaded && ModPresence.vaultEmptyItemStackFixed(modList);
                b.powahLoaded = modList != null && modList.getModFileById("powah") != null;
                b.jeiTweakerLoaded =
                        modList != null && modList.getModFileById("jeitweaker") != null;
                b.jerLoaded = modList != null
                        && modList.getModFileById("jeresources") != null;
                b.craftTweakerLoaded = modList != null
                        && modList.getModFileById("crafttweaker") != null;
                b.thermalLoaded = modList != null
                        && modList.getModFileById("thermal") != null;
                b.ironFurnacesLoaded = modList != null
                        && modList.getModFileById("ironfurnaces") != null;
                b.industrialForegoingLoaded = modList != null
                        && modList.getModFileById("industrialforegoing") != null;
                b.elevatorLoaded = modList != null
                        && modList.getModFileById("elevatorid") != null;
                b.extraStorageLoaded = modList != null
                        && modList.getModFileById("extrastorage") != null;
                b.sophisticatedCoreLoaded = modList != null
                        && modList.getModFileById("sophisticatedcore") != null;
                b.supplementariesLoaded = modList != null
                        && modList.getModFileById("supplementaries") != null;
                b.ctmCompatible = ModPresence.hasVersion(
                        modList,
                        "ctm",
                        "1.18.2-1.1.5+5"
                );
                b.mekanismModelBakeCompatible = ModPresence.hasVersion(
                        modList,
                        "mekanism",
                        "10.2.5"
                );
                b.cableTiersModelBakeCompatible = ModPresence.hasVersion(
                        modList,
                        "cabletiers",
                        "1.18.2-0.56"
                );
                b.cloudStorageModelBakeCompatible = ModPresence.hasVersion(
                        modList,
                        "cloudstorage",
                        "1.1.0"
                );
                b.megaCellsModelBakeCompatible = ModPresence.hasVersion(
                        modList,
                        "megacells",
                        "1.4.2-1.18.2"
                );
                b.everyCompatDebugDumpCompatible = ModPresence.hasVersion(
                        modList,
                        "everycomp",
                        "1.18.2-1.6.7"
                ) && ModPresence.hasVersion(
                        modList,
                        "selene",
                        "1.18.2-1.17.14"
                );
                b.xaeroMinimapCompatible = ModPresence.hasVersion(
                        modList,
                        "xaerominimap",
                        "25.2.10"
                );
                b.xaeroWorldMapCompatible = ModPresence.hasVersion(
                        modList,
                        "xaeroworldmap",
                        "1.39.12"
                );
                b.xaeroMinimapLoaded = modList.getModFileById("xaerominimap") != null;
                b.xaeroWorldMapLoaded = modList.getModFileById("xaeroworldmap") != null;
                b.farsightLoaded = FarsightBoundOwner.farsightLoaded(modList);
                b.vroOwnsFarsightBound = FarsightBoundOwner.vroOwnsBound(modList);
                b.fastIpPingLoaded = modList != null && modList.getModFileById("fastipping") != null;
                b.serverPingerFixerLoaded = modList != null && modList.getModFileById("serverpingerfixer") != null;
            }
        } catch (RuntimeException exception) {
            b.modDiscoveryFailed = true;
            b.modListKnown = false;
            b.targetDummySetupFix = false;
            b.smoothBootPriorityRestore = false;
            b.modernFixLoaded = false;
            b.lightspeedPresenceKnown = false;
            b.lightspeedLoaded = false;
            b.lightspeedSuppressionSupported = false;
            b.lightspeedAuthorizedArchive = null;
            b.buildScapeReloadBarrierFix = false;
            b.ferriteCoreLoaded = false;
            b.canaryLoaded = false;
            b.lithiumLoaded = false;
            b.lightEngineOverrideLoaded = true;
            b.forgetMeChunkLoaded = true;
            b.debugifyLoaded = true;
            b.saturnLoaded = true;
            b.fastIpPingLoaded = true;
            b.serverPingerFixerLoaded = true;
            b.curiosLoaded = false;
            b.sparkLoaded = false;
            b.pneumaticCraftLoaded = false;
            b.vaultIntegrationsLoaded = false;
            b.terraBlenderLoaded = false;
            b.terraBlenderFixLoaded = true;
            b.crashExploitFixerLoaded = true;
            b.fastSuiteLoaded = true;
            b.radiumLoaded = true;
            b.structureLayoutOptimizerLoaded = true;
            b.noisiumLoaded = true;
            b.c2meLoaded = true;
            b.vmpLoaded = true;
            b.kryptonLoaded = true;
            b.plutoLoaded = true;
            b.neruinaLoaded = true;
            b.masuCraftFixesLoaded = true;
            b.rsChunkFixLoaded = true;
            b.vaultIntegrationsRsChunkFixActive = true;
            b.vaultDeadVaultsPresent = true;
            b.vaultOffThreadDisconnectFixed = true;
            b.vaultChallengeControllerFixed = true;
            b.quarkLoaded = false;
            b.launchShapeCache = false;
            b.flatShapeMerger = false;
            b.jeiLoaded = false;
            b.jeiGeneration = 0;
            b.vaultHuntersLoaded = false;
            b.vhapiLoaded = false;
            b.vaultCdfCompatible = false;
            b.vaultCdfLazyCompatible = false;
            b.powahLoaded = false;
            b.jeiTweakerLoaded = false;
            b.jerLoaded = false;
            b.craftTweakerLoaded = false;
            b.craftTweakerRemovalsCompatible = false;
            b.buildingGadgetsTemplatesCompatible = false;
            b.thermalLoaded = false;
            b.ironFurnacesLoaded = false;
            b.industrialForegoingLoaded = false;
            b.ae2Loaded = false;
            b.elevatorLoaded = false;
            b.extraStorageLoaded = false;
            b.refinedStorageLoaded = false;
            b.sophisticatedCoreLoaded = false;
            b.supplementariesLoaded = false;
            b.ctmCompatible = false;
            b.ctmInstalled = false;
            b.mekanismModelBakeCompatible = false;
            b.cableTiersModelBakeCompatible = false;
            b.cloudStorageModelBakeCompatible = false;
            b.megaCellsModelBakeCompatible = false;
            b.everyCompatDebugDumpCompatible = false;
            b.decocraftCompatible = false;
            b.ferriteCorePropertyMaps = false;
            b.ae2ThingsStringSharing = false;
            b.lootJsRegexShortCircuit = false;
            b.thermalDeferredFuelLists = false;
            b.indexObjectHolderDispatch = false;
            b.lazyStatePropertyCodecs = false;
            b.presizeBlockStateIdMap = false;
            b.renderOptimizationLoaded = true;
            b.xaeroMinimapCompatible = false;
            b.xaeroWorldMapCompatible = false;
            b.xaeroMinimapLoaded = false;
            b.xaeroWorldMapLoaded = false;
            b.farsightLoaded = false;
            LOGGER.debug("Loaded mods could not be queried during mixin selection", exception);
        }
        return b.build();
    }

    static boolean resolveOptimizeVaultGeneration(
            boolean compareMode,
            boolean commonMasterEnabled,
            boolean settingEnabled) {
        return !compareMode && commonMasterEnabled && settingEnabled;
    }
}
