package dev.hoyin1600p.vhaccelerator.mixin.plugin;

/**
 * What the mixin plugin learned about the running game while it loaded:
 * which side it is, which mods are present, and which versions are the exact
 * ones VH Accelerator's compatibility mixins were written for. Immutable once
 * built; {@link GateFactsDiscovery} fills a {@link GateFactsBuilder} during {@code onLoad}.
 */
public final class GateFacts {
    public boolean discoveryKnown() {
        return modListKnown && !modDiscoveryFailed;
    }

    /** Bounded bootstrap evidence; values contain no loaded mod instances. */
    public java.util.Map<String, Object> diagnosticFacts() {
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        for (var field : GateFacts.class.getDeclaredFields()) {
            if (field.getType() == boolean.class || field.getType() == int.class) {
                try {
                    result.put(field.getName(), field.get(this));
                } catch (IllegalAccessException inaccessible) {
                    result.put(field.getName(), "unavailable");
                }
            }
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    public final boolean modernFixLoaded;
    final boolean modDiscoveryFailed;
    final boolean modListKnown;
    public final boolean ferriteCoreLoaded;
    final boolean canaryLoaded;
    final boolean lithiumLoaded;
    final boolean launchShapeCache;
    final boolean flatShapeMerger;
    final boolean optifinePresent;
    final boolean jeiLoaded;
    final int jeiGeneration;
    final boolean vaultHuntersLoaded;
    final boolean vhapiLoaded;
    final boolean vaultCdfCompatible;
    final boolean vaultCdfLazyCompatible;
    final boolean worldZonesCompaction;
    final boolean powahLoaded;
    final boolean jeiTweakerLoaded;
    final boolean jerLoaded;
    final boolean craftTweakerLoaded;
    final boolean craftTweakerRemovalsCompatible;
    final boolean buildingGadgetsTemplatesCompatible;
    final boolean compactBuildingGadgetsTemplates;
    final boolean indexCraftTweakerRecipeRemovals;
    final boolean thermalLoaded;
    final boolean ironFurnacesLoaded;
    final boolean industrialForegoingLoaded;
    final boolean ae2Loaded;
    final boolean elevatorLoaded;
    final boolean extraStorageLoaded;
    final boolean refinedStorageLoaded;
    final boolean sophisticatedCoreLoaded;
    final boolean supplementariesLoaded;
    final boolean ctmCompatible;
    final boolean ctmInstalled;
    final boolean buildScapeInstalled;
    final boolean buildScapeReloadBarrierFix;
    final boolean mekanismModelBakeCompatible;
    final boolean cableTiersModelBakeCompatible;
    final boolean cloudStorageModelBakeCompatible;
    final boolean megaCellsModelBakeCompatible;
    final boolean everyCompatDebugDumpCompatible;
    final boolean decocraftCompatible;
    final boolean commonMasterEnabled;
    final boolean decocraftTrimmingEnabled;
    final boolean ferriteCorePropertyMaps;
    final boolean ae2ThingsStringSharing;
    final boolean lootJsRegexShortCircuit;
    final boolean thermalDeferredFuelLists;
    final boolean indexObjectHolderDispatch;
    final boolean lazyStatePropertyCodecs;
    final boolean presizeBlockStateIdMap;
    final boolean renderOptimizationLoaded;
    final boolean releaseLevelPinningReferences;
    final boolean copycatsLoaded;
    final boolean parallelKubeJsFilters;
    final boolean indexKubeJsRecipeRemovals;
    final boolean asyncChunkDiskReads;
    final boolean create051i;
    final boolean geckoLib3057;
    final boolean arsNouveauGeckoLib;
    final boolean everyCompatPackCache;
    final boolean vaultCascadeScan;
    final boolean vaultEventDispatchCopies;
    final boolean vaultEmptyItemStackFixed;
    final boolean xaeroMinimapCompatible;
    final boolean xaeroWorldMapCompatible;
    final boolean xaeroMinimapLoaded;
    final boolean xaeroWorldMapLoaded;
    final boolean farsightLoaded;
    final boolean vroOwnsFarsightBound;
    public final boolean physicalClient;
    final boolean targetDummySetupFix;
    final boolean smoothBootPriorityRestore;
    final boolean skipReturningPlayerSpawnSearch;
    final boolean architecturyLoaded;
    final boolean optimizeChunkLighting;
    final boolean lightEngineOverrideLoaded;
    final boolean forgetMeChunkLoaded;
    final boolean debugifyLoaded;
    final boolean fixVanillaAndForgeMemoryLeaks;
    final boolean memoryLeakFixLoaded;
    final boolean allTheLeaksLoaded;
    final boolean putAPlugInItLoaded;
    final boolean fastIpPingLoaded;
    final boolean serverPingerFixerLoaded;
    final boolean fixModMemoryLeaks;
    final boolean curiosLoaded;
    final boolean sparkLoaded;
    final boolean pneumaticCraftLoaded;
    final boolean optimizeWorldgen;
    final boolean terraBlenderLoaded;
    final boolean terraBlenderFixLoaded;
    final boolean hardenPacketAndNbtParsing;
    final boolean crashExploitFixerLoaded;
    final boolean indexCraftingRecipes;
    final boolean fastSuiteLoaded;
    final boolean optimizeServerTick;
    final boolean radiumLoaded;
    final boolean optimizeStructureAndChunkGen;
    final boolean structureLayoutOptimizerLoaded;
    final boolean noisiumLoaded;
    final boolean c2meLoaded;
    final boolean optimizeEntityAndNetwork;
    final boolean vmpLoaded;
    final boolean kryptonLoaded;
    final boolean plutoLoaded;
    final boolean packetSizeModLoaded;
    final boolean fixVanillaGameplayBugs;
    final boolean guardTickingCrashExceptions;
    final boolean neruinaLoaded;

    GateFacts(GateFactsBuilder builder) {
        this.modernFixLoaded = builder.modernFixLoaded;
        this.modDiscoveryFailed = builder.modDiscoveryFailed;
        this.modListKnown = builder.modListKnown;
        this.ferriteCoreLoaded = builder.ferriteCoreLoaded;
        this.canaryLoaded = builder.canaryLoaded;
        this.lithiumLoaded = builder.lithiumLoaded;
        this.launchShapeCache = builder.launchShapeCache;
        this.flatShapeMerger = builder.flatShapeMerger;
        this.optifinePresent = builder.optifinePresent;
        this.jeiLoaded = builder.jeiLoaded;
        this.jeiGeneration = builder.jeiGeneration;
        this.vaultHuntersLoaded = builder.vaultHuntersLoaded;
        this.vhapiLoaded = builder.vhapiLoaded;
        this.vaultCdfCompatible = builder.vaultCdfCompatible;
        this.vaultCdfLazyCompatible = builder.vaultCdfLazyCompatible;
        this.worldZonesCompaction = builder.worldZonesCompaction;
        this.powahLoaded = builder.powahLoaded;
        this.jeiTweakerLoaded = builder.jeiTweakerLoaded;
        this.jerLoaded = builder.jerLoaded;
        this.craftTweakerLoaded = builder.craftTweakerLoaded;
        this.craftTweakerRemovalsCompatible = builder.craftTweakerRemovalsCompatible;
        this.buildingGadgetsTemplatesCompatible = builder.buildingGadgetsTemplatesCompatible;
        this.compactBuildingGadgetsTemplates = builder.compactBuildingGadgetsTemplates;
        this.indexCraftTweakerRecipeRemovals = builder.indexCraftTweakerRecipeRemovals;
        this.thermalLoaded = builder.thermalLoaded;
        this.ironFurnacesLoaded = builder.ironFurnacesLoaded;
        this.industrialForegoingLoaded = builder.industrialForegoingLoaded;
        this.ae2Loaded = builder.ae2Loaded;
        this.elevatorLoaded = builder.elevatorLoaded;
        this.extraStorageLoaded = builder.extraStorageLoaded;
        this.refinedStorageLoaded = builder.refinedStorageLoaded;
        this.sophisticatedCoreLoaded = builder.sophisticatedCoreLoaded;
        this.supplementariesLoaded = builder.supplementariesLoaded;
        this.ctmCompatible = builder.ctmCompatible;
        this.ctmInstalled = builder.ctmInstalled;
        this.buildScapeInstalled = builder.buildScapeInstalled;
        this.buildScapeReloadBarrierFix = builder.buildScapeReloadBarrierFix;
        this.mekanismModelBakeCompatible = builder.mekanismModelBakeCompatible;
        this.cableTiersModelBakeCompatible = builder.cableTiersModelBakeCompatible;
        this.cloudStorageModelBakeCompatible = builder.cloudStorageModelBakeCompatible;
        this.megaCellsModelBakeCompatible = builder.megaCellsModelBakeCompatible;
        this.everyCompatDebugDumpCompatible = builder.everyCompatDebugDumpCompatible;
        this.decocraftCompatible = builder.decocraftCompatible;
        this.commonMasterEnabled = builder.commonMasterEnabled;
        this.decocraftTrimmingEnabled = builder.decocraftTrimmingEnabled;
        this.ferriteCorePropertyMaps = builder.ferriteCorePropertyMaps;
        this.ae2ThingsStringSharing = builder.ae2ThingsStringSharing;
        this.lootJsRegexShortCircuit = builder.lootJsRegexShortCircuit;
        this.thermalDeferredFuelLists = builder.thermalDeferredFuelLists;
        this.indexObjectHolderDispatch = builder.indexObjectHolderDispatch;
        this.lazyStatePropertyCodecs = builder.lazyStatePropertyCodecs;
        this.presizeBlockStateIdMap = builder.presizeBlockStateIdMap;
        this.renderOptimizationLoaded = builder.renderOptimizationLoaded;
        this.releaseLevelPinningReferences = builder.releaseLevelPinningReferences;
        this.copycatsLoaded = builder.copycatsLoaded;
        this.parallelKubeJsFilters = builder.parallelKubeJsFilters;
        this.indexKubeJsRecipeRemovals = builder.indexKubeJsRecipeRemovals;
        this.asyncChunkDiskReads = builder.asyncChunkDiskReads;
        this.create051i = builder.create051i;
        this.geckoLib3057 = builder.geckoLib3057;
        this.arsNouveauGeckoLib = builder.arsNouveauGeckoLib;
        this.everyCompatPackCache = builder.everyCompatPackCache;
        this.vaultCascadeScan = builder.vaultCascadeScan;
        this.vaultEventDispatchCopies = builder.vaultEventDispatchCopies;
        this.vaultEmptyItemStackFixed = builder.vaultEmptyItemStackFixed;
        this.xaeroMinimapCompatible = builder.xaeroMinimapCompatible;
        this.xaeroWorldMapCompatible = builder.xaeroWorldMapCompatible;
        this.xaeroMinimapLoaded = builder.xaeroMinimapLoaded;
        this.xaeroWorldMapLoaded = builder.xaeroWorldMapLoaded;
        this.farsightLoaded = builder.farsightLoaded;
        this.vroOwnsFarsightBound = builder.vroOwnsFarsightBound;
        this.physicalClient = builder.physicalClient;
        this.targetDummySetupFix = builder.targetDummySetupFix;
        this.smoothBootPriorityRestore = builder.smoothBootPriorityRestore;
        this.skipReturningPlayerSpawnSearch = builder.skipReturningPlayerSpawnSearch;
        this.architecturyLoaded = builder.architecturyLoaded;
        this.optimizeChunkLighting = builder.optimizeChunkLighting;
        this.lightEngineOverrideLoaded = builder.lightEngineOverrideLoaded;
        this.forgetMeChunkLoaded = builder.forgetMeChunkLoaded;
        this.debugifyLoaded = builder.debugifyLoaded;
        this.fixVanillaAndForgeMemoryLeaks = builder.fixVanillaAndForgeMemoryLeaks;
        this.memoryLeakFixLoaded = builder.memoryLeakFixLoaded;
        this.allTheLeaksLoaded = builder.allTheLeaksLoaded;
        this.putAPlugInItLoaded = builder.putAPlugInItLoaded;
        this.fastIpPingLoaded = builder.fastIpPingLoaded;
        this.serverPingerFixerLoaded = builder.serverPingerFixerLoaded;
        this.fixModMemoryLeaks = builder.fixModMemoryLeaks;
        this.curiosLoaded = builder.curiosLoaded;
        this.sparkLoaded = builder.sparkLoaded;
        this.pneumaticCraftLoaded = builder.pneumaticCraftLoaded;
        this.optimizeWorldgen = builder.optimizeWorldgen;
        this.terraBlenderLoaded = builder.terraBlenderLoaded;
        this.terraBlenderFixLoaded = builder.terraBlenderFixLoaded;
        this.hardenPacketAndNbtParsing = builder.hardenPacketAndNbtParsing;
        this.crashExploitFixerLoaded = builder.crashExploitFixerLoaded;
        this.indexCraftingRecipes = builder.indexCraftingRecipes;
        this.fastSuiteLoaded = builder.fastSuiteLoaded;
        this.optimizeServerTick = builder.optimizeServerTick;
        this.radiumLoaded = builder.radiumLoaded;
        this.optimizeStructureAndChunkGen = builder.optimizeStructureAndChunkGen;
        this.structureLayoutOptimizerLoaded = builder.structureLayoutOptimizerLoaded;
        this.noisiumLoaded = builder.noisiumLoaded;
        this.c2meLoaded = builder.c2meLoaded;
        this.optimizeEntityAndNetwork = builder.optimizeEntityAndNetwork;
        this.vmpLoaded = builder.vmpLoaded;
        this.kryptonLoaded = builder.kryptonLoaded;
        this.plutoLoaded = builder.plutoLoaded;
        this.packetSizeModLoaded = builder.packetSizeModLoaded;
        this.fixVanillaGameplayBugs = builder.fixVanillaGameplayBugs;
        this.guardTickingCrashExceptions = builder.guardTickingCrashExceptions;
        this.neruinaLoaded = builder.neruinaLoaded;
    }
}
