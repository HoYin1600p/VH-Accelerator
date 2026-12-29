package dev.hoyin1600p.vhaccelerator.config;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCommonConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

public final class VHAcceleratorConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    static {
        Pair<Common, ForgeConfigSpec> pair = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = pair.getLeft();
        COMMON_SPEC = pair.getRight();
    }

    private VHAcceleratorConfig() {
    }

    public static final class Common {
        public final ForgeConfigSpec.BooleanValue compareMode;
        public final ForgeConfigSpec.BooleanValue timers;
        public final ForgeConfigSpec.BooleanValue debug;
        public final ForgeConfigSpec.BooleanValue jeiRecipeAudit;
        public final ForgeConfigSpec.BooleanValue startupJfr;
        public final ForgeConfigSpec.BooleanValue vaultGenTimers;
        public final ForgeConfigSpec.BooleanValue fastCompatFirstUseCheck;
        public final ForgeConfigSpec.BooleanValue enableCommonOptimizations;
        public final ForgeConfigSpec.BooleanValue optimizeVoxelShapeMerging;
        public final ForgeConfigSpec.BooleanValue cacheLaunchVoxelShapes;
        public final ForgeConfigSpec.BooleanValue streamlineObjectHolderCleanup;
        public final ForgeConfigSpec.BooleanValue parallelReloadPreparation;
        public final ForgeConfigSpec.BooleanValue releaseMixinClassTrees;
        public final ForgeConfigSpec.BooleanValue skipRedundantRegistryValidation;
        public final ForgeConfigSpec.BooleanValue skipRegistryDump;
        public final ForgeConfigSpec.BooleanValue parallelBlockStateInit;
        public final ForgeConfigSpec.BooleanValue lazyBlockStateCache;
        public final ForgeConfigSpec.BooleanValue cacheResourceListing;
        public final ForgeConfigSpec.BooleanValue indexImmutableModResources;
        public final ForgeConfigSpec.BooleanValue indexCraftTweakerRecipeRemovals;
        public final ForgeConfigSpec.BooleanValue parallelKubeJsRecipeFilters;
        public final ForgeConfigSpec.BooleanValue indexKubeJsRecipeRemovals;
        public final ForgeConfigSpec.BooleanValue asyncChunkDiskReads;
        public final ForgeConfigSpec.BooleanValue indexObjectHolderDispatch;
        public final ForgeConfigSpec.BooleanValue lazyBlockStatePropertyCodecs;
        public final ForgeConfigSpec.BooleanValue presizeBlockStateIdMap;
        public final ForgeConfigSpec.BooleanValue skipReturningPlayerSpawnSearch;
        public final ForgeConfigSpec.BooleanValue optimizeChunkLighting;
        public final ForgeConfigSpec.BooleanValue optimizeWorldgen;
        public final ForgeConfigSpec.BooleanValue hardenPacketAndNbtParsing;
        public final ForgeConfigSpec.BooleanValue indexCraftingRecipes;
        public final ForgeConfigSpec.BooleanValue optimizeServerTick;
        public final ForgeConfigSpec.BooleanValue optimizeStructureAndChunkGen;
        public final ForgeConfigSpec.BooleanValue optimizeEntityAndNetwork;
        public final ForgeConfigSpec.BooleanValue fixVanillaGameplayBugs;
        public final ForgeConfigSpec.BooleanValue guardTickingCrashExceptions;
        public final ForgeConfigSpec.BooleanValue fixVanillaAndForgeMemoryLeaks;
        public final ForgeConfigSpec.BooleanValue deferTargetDummyDispenserRegistration;
        public final ForgeConfigSpec.BooleanValue optimizeVaultLootCdf;
        public final ForgeConfigSpec.BooleanValue lazyCompactVaultLootCdf;
        public final ForgeConfigSpec.BooleanValue optimizeVaultGeneration;
        public final ForgeConfigSpec.BooleanValue optimizeVaultTemplateLoading;
        public final ForgeConfigSpec.BooleanValue optimizeVaultStreamingNbtLoad;
        public final ForgeConfigSpec.BooleanValue optimizeVaultRoomCachePrefetch;
        public final ForgeConfigSpec.BooleanValue optimizeVaultJigsawPrefetch;
        public final ForgeConfigSpec.BooleanValue optimizeVaultGeneratorPool;
        public final ForgeConfigSpec.BooleanValue optimizeVaultBedrockEmptyEntitySkip;
        public final ForgeConfigSpec.BooleanValue optimizeVaultUniformBedrockFill;
        public final ForgeConfigSpec.BooleanValue optimizeVaultSectionSlicing;
        public final ForgeConfigSpec.BooleanValue optimizeVaultSectionEviction;
        public final ForgeConfigSpec.BooleanValue optimizeVaultSectionPlacement;
        public final ForgeConfigSpec.BooleanValue optimizeVaultPartialBlockState;
        public final ForgeConfigSpec.BooleanValue optimizeVaultTileMapper;
        public final ForgeConfigSpec.BooleanValue fixBuddingCrystalChunkLoad;
        public final ForgeConfigSpec.BooleanValue fixVaultChallengeUnloadHang;
        public final ForgeConfigSpec.BooleanValue fixVaultChallengeControllerNpe;
        public final ForgeConfigSpec.BooleanValue fixDeadVaultLoginRescue;
        public final ForgeConfigSpec.BooleanValue preserveRefinedStorageCraftingTasks;
        public final ForgeConfigSpec.BooleanValue skipUnloadedRefinedStorageTicking;
        public final ForgeConfigSpec.BooleanValue sortQuarkModuleRegistration;
        public final ForgeConfigSpec.BooleanValue trimDecocraftModels;
        public final ForgeConfigSpec.BooleanValue compactFerriteCorePropertyMaps;
        public final ForgeConfigSpec.BooleanValue compactBuildingGadgetsTemplates;
        public final ForgeConfigSpec.BooleanValue shareAe2ThingsDiskStrings;
        public final ForgeConfigSpec.BooleanValue compactWorldZonesMemberships;
        public final ForgeConfigSpec.BooleanValue shortCircuitLootJsRegexFilters;
        public final ForgeConfigSpec.BooleanValue deferThermalConvertedFuels;
        public final ForgeConfigSpec.BooleanValue releaseLevelPinningReferences;
        public final ForgeConfigSpec.BooleanValue fixModMemoryLeaks;
        public final ForgeConfigSpec.BooleanValue restoreSmoothBootThreadPriorities;
        public final ForgeConfigSpec.BooleanValue suppressLightspeedCaches;
        public final Map<BackportFeature, ForgeConfigSpec.BooleanValue> backports;

        private Common(ForgeConfigSpec.Builder builder) {
            builder.push("compatibility");
            optimizeVaultLootCdf = builder.comment(
                    "Vault Hunters 3.21.62: builds tiered-loot cumulative distributions with faster hash buckets.",
                    "Keeps the original entry order, floating-point calculations and loot generation.",
                    "Dedicated servers still build complete distributions eagerly. Applies to future builds",
                    "of the loot settings; already-built distributions are retained until the next config reload.",
                    "Disabled by Compare Mode and the common optimization master switch; clients also respect",
                    "the client optimization master switch. VHAPI, other versions or changed layouts keep the original method.")
                    .define("optimizeVaultLootCdf", true);
            lazyCompactVaultLootCdf = builder.comment(
                    "Dedicated servers with Vault Hunters 3.21.62 or 3.21.6.6884: computes each tiered-loot",
                    "distribution the first time loot generation reads it, then keeps it as one compact array",
                    "instead of a hash map (about 4.9 times smaller; about 125-135 MB less heap on a full pack).",
                    "Composes with VHAPI: whoever owns the arithmetic still computes the values; this only moves",
                    "when that runs and how the result is stored. Lookups return the same values bit for bit.",
                    "Applies to future builds of the loot settings. Disabled by Compare Mode and the common",
                    "optimization master switch. Other versions, other owners of the distribution's constructor,",
                    "get or getMap, or changed layouts keep the original eager hash map.")
                    .define("lazyCompactVaultLootCdf", true);
            optimizeVaultGeneration = builder.comment(
                    "Master switch for Vault Hunters vault generation optimizations on both clients",
                    "(singleplayer) and dedicated servers. Turning this off disables all Vault",
                    "generation sub-switches at once for clean ABBA testing without changing room",
                    "layouts, RNG, or loot. Restart required. Disabled by Compare Mode and the common",
                    "optimization master switch.")
                    .define("optimizeVaultGeneration", true);
            optimizeVaultTemplateLoading = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): parallelizes lazy",
                    "StructureTemplate .nbt loading on a conservatively capped lower-priority pool",
                    "(half of available threads, capped 2-4, 1 on 1-vCPU hosts), caches per-palette",
                    "BlockState/shape resolution in loadPalette, and parallelizes ModConfigs.cacheTemplates.",
                    "Targets the first-vault cold-start stall after restart. Restart required.")
                    .define("optimizeVaultTemplateLoading", true);
            optimizeVaultStreamingNbtLoad = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): decodes disk-backed",
                    "StructureTemplate .nbt files through a streaming GZIP/NBT reader directly into",
                    "primitive block arrays with an inline primitive (Y,X,Z) sorter instead of allocating",
                    "millions of per-block CompoundTag/ListTag trees. Automatically falls back to vanilla",
                    "NbtIo.readCompressed on any unexpected NBT layout. Restart required.")
                    .define("optimizeVaultStreamingNbtLoad", true);
            optimizeVaultRoomCachePrefetch = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): prefetches the",
                    "vault's selected root room and start StructureTemplates (plus spawn-adjacent tunnels)",
                    "asynchronously before RoomCache.initServer loops sequentially, letting Vault-LazyLoading",
                    "threads decode .nbt files in parallel instead of blocking one room at a time.",
                    "Read-only prefetch using a local ChunkRandom; zero RNG or layout changes. Restart required.")
                    .define("optimizeVaultRoomCachePrefetch", true);
            optimizeVaultJigsawPrefetch = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): asynchronously",
                    "prefetches small-pool (<=8 leaves) jigsaw child StructureTemplates once a root room",
                    "template finishes loading and before JigsawTemplate.computeChildren loops sequentially.",
                    "Never touches RandomSource or vault state; zero RNG or layout changes. Restart required.")
                    .define("optimizeVaultJigsawPrefetch", true);
            optimizeVaultGeneratorPool = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): raises Vault-Gen's",
                    "ThreadPoolExecutor corePoolSize from 1 to VHA's conservative cap (cpus/2 clamped 2-4,",
                    "with allowCoreThreadTimeOut) so BedrockFill and section placements do not serialize",
                    "behind a single thread until 135 tasks queue up. Restart required.")
                    .define("optimizeVaultGeneratorPool", true);
            optimizeVaultBedrockEmptyEntitySkip = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration and",
                    "optimizeVaultSectionPlacement): skips Pass 2 per-coordinate removeBlockEntity()",
                    "loops in BedrockFill direct placement when the fresh ProtoChunk has zero block",
                    "entities and zero pending block-entity NBTs. Read live; no restart required.")
                    .define("optimizeVaultBedrockEmptyEntitySkip", true);
            optimizeVaultUniformBedrockFill = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration and",
                    "optimizeVaultSectionPlacement): fills full aligned 16x16x16 BedrockFill sections",
                    "with no room or starter exclusions in O(1) using a 0-bit SingleValuePalette and",
                    "exact block counts instead of writing 4,096 blocks and scanning recalcBlockCounts().",
                    "Read live; no restart required.")
                    .define("optimizeVaultUniformBedrockFill", true);
            optimizeVaultSectionSlicing = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): replaces",
                    "SectionedTemplate.createParallelTileCollector() with a packed-long FastUtil",
                    "thread-local collector to eliminate per-tile SectionPos allocation and synchronized",
                    "map contention while preserving exact encounter order. Restart required.")
                    .define("optimizeVaultSectionSlicing", true);
            optimizeVaultSectionEviction = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): evicts each placed",
                    "16x16x16 StaticTemplate from SectionedTemplate as soon as it is claimed for",
                    "placement, freeing cached room tile lists for GC while keeping an equivalent",
                    "rebuild fallback (processor RNG is re-rolled) if a chunk ever re-places.",
                    "Note: Vault's SectionedTemplate.getDebugSnapshot() reports unplaced sections.",
                    "Automatically yields to custom Vault builds that ship native placed-section",
                    "eviction. Restart required.")
                    .define("optimizeVaultSectionEviction", true);
            optimizeVaultSectionPlacement = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): accelerates Vault",
                    "ProtoChunk section writes in BlocksToSectionTask and BedrockFill using a two-pass",
                    "direct PalettedContainer writer with single-pass recalcBlockCounts(), cached",
                    "heightmaps, and precomputed 16x16 room-column exclusion masks. Restart required.")
                    .define("optimizeVaultSectionPlacement", true);
            optimizeVaultPartialBlockState = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): fast-paths empty",
                    "PartialBlockProperties (apply/empty/copy) and identity or empty-property",
                    "PartialBlockState rotate/mirror transforms during room slicing. Restart required.")
                    .define("optimizeVaultPartialBlockState", true);
            optimizeVaultTileMapper = builder.comment(
                    "Vault generation sub-switch (requires optimizeVaultGeneration): caches the 12",
                    "primitive integer matrix components in TransformTileProcessor (eliminating 8 Vec4i",
                    "allocations per rotated tile) and fast-paths TileMapper.mapBlock() empty/single-list",
                    "dispatch while preserving exact processor order. Restart required.")
                    .define("optimizeVaultTileMapper", true);
            fixBuddingCrystalChunkLoad = builder.comment(
                    "Prevents Vault Hunters budding crystals from loading neighbouring chunks during chunk loading.",
                    "Schedules initial growth one tick later and skips growth into unloaded chunks.",
                    "Integrated and dedicated server. Read live; no restart required.",
                    "Independent of Compare Mode and the optimization master switch: this is a correctness fix.")
                    .define("fixBuddingCrystalChunkLoad", true);
            fixVaultChallengeUnloadHang = builder.comment(
                    "Prevents Vault Hunters challenge rooms (Elite, Raid, Temple, Wild West, X-Mark, Dragon,",
                    "Protect Villager, Memory, Horde Rush) from ticking against an unloaded, deleting, or closed",
                    "VirtualWorld, which otherwise deadlocks ServerChunkCache.getChunk in managedBlock until",
                    "watchdog kills the server. Purges orphaned managers for missing/deleting Vaults on boot,",
                    "refuses onServerStart attaches to missing/inactive/deleting worlds or on halting servers,",
                    "detaches active managers on WorldEvent.Unload before world.close(), releases listeners on",
                    "ServerStoppedEvent without deleting live rooms, guards server ticks, and skips delayed",
                    "challenge animation and raid hatch tasks on inactive worlds.",
                    "Integrated and dedicated server. Read live; no restart required.",
                    "Independent of Compare Mode and the optimization master switch: this is a correctness fix.")
                    .define("fixVaultChallengeUnloadHang", true);
            fixVaultChallengeControllerNpe = builder.comment(
                    "Prevents Vault Hunters challenge controllers (X-Mark, Raid, Elite, Temple, Wild West,",
                    "Dragon, Protect Villager, Memory, Horde Rush) from crashing the server with a",
                    "NullPointerException when ticked or saved before load(CompoundTag) runs (for example",
                    "when promoted from a DUMMY ProtoChunk block entity or placed without NBT).",
                    "Initializes missing controller UUIDs and curse lists, guards ChallengeData lookups and",
                    "mutations against null UUID keys, guards EliteControllerBlockEntity against null zones,",
                    "and upgrades ChallengeData's manager map to ConcurrentHashMap on older Vault builds where",
                    "parallel VirtualWorld ticks otherwise race on an unsynchronized HashMap.",
                    "On Vault 22.0.3-remastered.7297+ and 3.22.3.7297+, controller UUID/curse initialization and",
                    "EliteController null-zone mixins yield automatically to Vault's native fixes while",
                    "ChallengeData null-key guards remain active.",
                    "Integrated and dedicated server. Read live; no restart required (the ConcurrentHashMap",
                    "upgrade on older Vault builds takes effect when ChallengeData is created).",
                    "Independent of Compare Mode and the optimization master switch: this is a correctness fix.")
                    .define("fixVaultChallengeControllerNpe", true);
            fixDeadVaultLoginRescue = builder.comment(
                    "Rescues players logging in whose saved dimension is a dead, missing, deleting, or",
                    "finished Vault Hunters dimension (the_vault:vault_<uuid>) instead of dropping them",
                    "into the overworld at raw Vault coordinates. Moves them safely to their valid",
                    "non-vault respawn point or overworld spawn, dismounts rescued passengers, restores",
                    "Adventure mode (such as Rebirth, Paradox, or Herald vaults) to the server default",
                    "game mode (pre-vault mode is unavailable once the vault is gone), and sends a chat",
                    "notice. Integrated and dedicated server. Restart required. Disabled by Compare Mode",
                    "and the common optimization master switch. Yields automatically to MasuCraftFixes",
                    "and Vault Hunters builds with native DeadVaults rescue.")
                    .define("fixDeadVaultLoginRescue", true);
            preserveRefinedStorageCraftingTasks = builder.comment(
                    "With Refined Storage installed, preserves unread saved crafting tasks (tasksToRead)",
                    "and queued pending tasks (tasksToAdd) when CraftingManager.writeToNbt runs before",
                    "deserialization completes so in-progress autocrafting jobs are not wiped across restarts.",
                    "Integrated and dedicated server. Restart required. Disabled by Compare Mode and the",
                    "common optimization master switch. Yields automatically to MasuCraftFixes and RSChunkFix.")
                    .define("preserveRefinedStorageCraftingTasks", true);
            skipUnloadedRefinedStorageTicking = builder.comment(
                    "With Refined Storage installed, skips ticking RS networks, node graphs, and network",
                    "nodes in unloaded chunks so unloaded controllers never force-load chunks, guards",
                    "graph traversal against unloaded positions and unloaded foreign-network boundaries",
                    "without merging foreign networks or dropping blocks, and schedules debounced late-load",
                    "reconnects when chunks load.",
                    "Integrated and dedicated server. Restart required. Disabled by Compare Mode and the",
                    "common optimization master switch. Yields automatically to MasuCraftFixes, RSChunkFix,",
                    "and VaultIntegrations' RS chunk fix when active.")
                    .define("skipUnloadedRefinedStorageTicking", true);
            sortQuarkModuleRegistration = builder.comment(
                    "With Quark installed, sorts Quark's discovered modules deterministically by class",
                    "name in ModuleFinder.getFoundModules so servers and clients register Quark modules",
                    "in the same order across JVMs and operating systems.",
                    "Clients and dedicated servers. Restart required. Disabled by Compare Mode and the",
                    "common optimization master switch. Yields automatically to MasuCraftFixes.")
                    .define("sortQuarkModuleRegistration", true);
            deferTargetDummyDispenserRegistration = builder.comment(
                    "Fixes Target Dummy 1.18-1.5.2 writing the shared dispenser map during parallel setup.",
                    "Queues only its dispenser registration onto Forge's synchronous setup work.",
                    "Restart required. Independent of Compare Mode: this is a startup correctness fix.",
                    "Other Target Dummy versions are not modified.")
                    .define("deferTargetDummyDispenserRegistration", true);
            trimDecocraftModels = builder.comment(
                    "Trims Decocraft 3.0.4's parsed Blockbench models: block variants of the same",
                    "model file share one parse at registration, and the base64 images and file",
                    "paths Decocraft never reads again are cleared. Decocraft keeps one parsed copy",
                    "per block, so these took about 1 GB in Asgard. Models, textures and hit boxes",
                    "are unchanged. Restart required. Other Decocraft versions are not modified.")
                    .define("trimDecocraftModels", true);
            compactFerriteCorePropertyMaps = builder.comment(
                    "With FerriteCore 4.2.2's replacePropertyMap, drops the property-map object it",
                    "keeps for every block and fluid state (32 bytes each; 1.5 M states in large packs)",
                    "and answers property lookups from FerriteCore's shared FastMap directly.",
                    "getValues() builds FerriteCore's view on demand. Restart required.")
                    .define("compactFerriteCorePropertyMaps", true);
            compactBuildingGadgetsTemplates = builder.comment(
                    "Experimental: stores the block positions of supported BuildingGadgets templates in packed arrays.",
                    "Only dedicated servers with BuildingGadgets 3.13.2-build.21 and the exact supported layout.",
                    "Templates read exactly as before (same entries, order, block data and save format).",
                    "Default on (a paired server run showed lower memory use with no startup or autosave cost).",
                    "Restart required. Disabled by Compare Mode and the common optimization master switch.")
                    .define("compactBuildingGadgetsTemplates", true);
            compactWorldZonesMemberships = builder.comment(
                    "Dedicated-server Vault zone lookup compaction. Default on; restart required.",
                    "Stores reviewed singleton chunk memberships as primitive values; other sets stay original.",
                    "Saved zones, protection query order and network diffs are unchanged.",
                    "Only exact reviewed Vault classes are eligible. Disabled by Compare Mode and the common master.")
                    .define("compactWorldZonesMemberships", true);
            shareAe2ThingsDiskStrings = builder.comment(
                    "With AE2Things installed, shares equal text values (item ids, rarities and similar)",
                    "across the item data its DISK cells keep in memory after the cell data loads.",
                    "A large server holds about 1.5 million copies of a few thousand distinct values.",
                    "Values, key order and the saved data are unchanged. Restart required.",
                    "Disabled by Compare Mode and the common optimization master switch.")
                    .define("shareAe2ThingsDiskStrings", true);
            shortCircuitLootJsRegexFilters = builder.comment(
                    "With LootJS and KubeJS installed, a loot script filter written as a regular expression",
                    "(for example removeLoot(/.*botania.*/)) only asks whether any item matches, instead of",
                    "copying every matching item first. The answer, and every later loot result, is unchanged.",
                    "Only LootJS's own check on an exact KubeJS regex ingredient is touched; any other",
                    "ingredient or an unexpected class layout keeps the original path.",
                    "Restart required. Disabled by Compare Mode and the common optimization master switch.")
                    .define("shortCircuitLootJsRegexFilters", true);
            deferThermalConvertedFuels = builder.comment(
                    "Dedicated servers with Thermal Foundation: Thermal builds a list of every item that can burn",
                    "in a Stirling or Gourmand Dynamo at each tag update (a burn-time query for every registered",
                    "item, about 0.3 s on a Wolds-sized pack), but only Thermal's JEI plugin reads it. The list is",
                    "now built, by Thermal's own code, the first time something asks for it, and dropped by the next",
                    "refresh. The fuels the dynamos actually accept are not touched. An unexpected Thermal layout",
                    "keeps the original behavior. Restart required.",
                    "Disabled by Compare Mode and the common optimization master switch.")
                    .define("deferThermalConvertedFuels", true);
            releaseLevelPinningReferences = builder.comment(
                    "Stops references that keep a whole level in memory after leaving it: an item",
                    "entity stored on the shared empty item stack, Forge's static block-entity",
                    "model-data caches (cleared when the client clears its level), and Copycats+'s",
                    "static server supplier (which kept the whole integrated server).",
                    "Restart required.")
                    .define("releaseLevelPinningReferences", true);
            fixModMemoryLeaks = builder.comment(
                    "Plugs verified memory leaks in installed mods: Curios player-clone capability",
                    "revival (uses reviveCaps + invalidateCaps), Spark server-plugin reference",
                    "retention on disable, PneumaticCraft DroneEntity and ProgrammableController",
                    "EventBus leaks, SophisticatedCore multiplayer client ItemStackKey.CACHE growth,",
                    "Jade RayTracing target retention on world leave, and Vault Integrations Altar",
                    "Conduit AE2 Grid leaks on RS disconnect/invalidation and chunk unload.",
                    "Yields to AllTheLeaks where overlapping. Restart required.",
                    "Disabled by Compare Mode and the common optimization master switch.")
                    .define("fixModMemoryLeaks", true);
            restoreSmoothBootThreadPriorities = builder.comment(
                    "When Smooth Boot (Reloaded) is installed, raises the Bootstrap, Main, IO and",
                    "modloading-worker threads it lowers (priority 1 by default) back to normal",
                    "priority 5, so VH Accelerator's parallel work is not starved under CPU contention.",
                    "Smooth Boot's thread counts are kept and priorities are only raised, never lowered.",
                    "Restart required. Disabled by Compare Mode.")
                    .define("restoreSmoothBootThreadPriorities", true);
            suppressLightspeedCaches = builder.comment(
                    "Dedicated servers only, for verified Lightspeed builds (1.18.2-1.1.0 Forge version /",
                    "lightspeed-1.18.2-1.0.5.jar SHA-256) when VH Accelerator or ModernFix owns resource-pack",
                    "indexing. Sets GlobalCache.isEnabled to false during early bootstrap to disable",
                    "Lightspeed's GlobalCache.isEnabled-guarded common mixins (non-exhaustive scope,",
                    "including pack resource, folder/vanilla/delegating pack, state-definition, and",
                    "resource-location caches), reducing closed-datapack retention risk across reloads.",
                    "Woven fields and unguarded instance map allocations remain until the Lightspeed jar",
                    "is removed. Clients leave Lightspeed unchanged. Disabled by Compare Mode and the",
                    "common optimization master switch. Restart required.")
                    .define("suppressLightspeedCaches", true);
            builder.pop();
            builder.push("diagnostics");
            compareMode = builder
                    .comment(
                            "Disables every VH Accelerator optimization while retaining",
                            "instrumentation selected by the separate timers and debug settings",
                            "for an unmodified baseline.",
                            "The /vha compare command changes and saves this setting.",
                            "Restart after changing it before comparing client or server launch time.")
                    .define("compareMode", false);
            timers = builder
                    .comment(
                            "Shows login, transfer, post-login, and disconnect timing",
                            "messages in chat and writes their routine timing summaries to",
                            "the log. The launch-time line remains visible on the main menu.",
                            "The /vha timers command changes this setting.",
                            "Internal lifecycle timestamps required for safe optimizations",
                            "remain available when this display setting is disabled.")
                    .define("timers", false);
            debug = builder
                    .comment(
                            "Enables detailed launch, reload, model, connection, packet,",
                            "and disconnect diagnostics. This adds measurement and logging",
                            "overhead and is disabled by default for normal play.",
                            "Diagnostic-only mixins are selected during bootstrap, so restart",
                            "after changing this setting with the /vha debug command.")
                    .define("debug", false);
            jeiRecipeAudit = builder
                    .comment(
                            "Logs exact recipe IDs and cached-versus-live plan differences",
                            "when the persistent JEI index repairs a recipe during login.",
                            "This targeted audit is disabled by default and is controlled by",
                            "the /vha jei_audit command independently of general debug logging.")
                    .define("jeiRecipeAudit", false);
            startupJfr = builder
                    .comment(
                            "Dedicated servers only. Records the launch with Java Flight Recorder and",
                            "writes logs/vhaccelerator/startup-<runId>.jfr about 30 seconds after the",
                            "started event finishes, so a silent stretch can be traced to the code that",
                            "ran. Uses the JDK profile settings with low thresholds for waits and I/O.",
                            "Size and age are bounded; it fails soft if the JVM has no JFR.",
                            "Restart required.")
                    .define("startupJfr", false);
            vaultGenTimers = builder
                    .comment(
                            "Logs structured VHA_VAULTGEN_STATS timing breakdowns per Vault generation",
                            "burst (flushed after 2 seconds of quiet ticks and on server stop): lazy",
                            "template pool size, generator pool core size, loadPalette time/blocks,",
                            "cacheTemplates time, room prefetch counts, section slicing finish time,",
                            "ProtoChunk Pass 1/Pass 2 placement times, and BedrockFill times/skips.",
                            "Zero overhead when off. Read live; no restart required.")
                    .define("vaultGenTimers", false);
            fastCompatFirstUseCheck = builder
                    .comment(
                            "Fast-paths repeated CompatMixinGroups.recordFirstUse() calls in debug mode",
                            "with a lock-free volatile read before allocating diagnostic lambdas or",
                            "running compareAndSet, eliminating hot-loop debug overhead on millions of",
                            "Vault tile callbacks while preserving first-use logging. Read live; no restart required.")
                    .define("fastCompatFirstUseCheck", true);
            builder.pop();

            builder.push("optimizations");
            enableCommonOptimizations = builder
                    .comment("Master switch for optimizations that are safe on both client and dedicated server.")
                    .define("enableCommonOptimizations", true);
            optimizeVoxelShapeMerging = builder
                    .comment(
                            "Uses a flat-array coordinate merger for complex voxel shapes.",
                            "The output is equivalent to Minecraft's original merger and",
                            "can reduce block-registration time in decoration-heavy packs.",
                            "Clients and dedicated servers. Restart required.",
                            "Yields to Canary (which has an equivalent merger) and Lithium. Dedicated",
                            "servers respect Compare Mode and the common master switch; clients",
                            "respect their own client master switch.")
                    .define("optimizeVoxelShapeMerging", true);
            cacheLaunchVoxelShapes = builder
                    .comment(
                            "While mods load, shares equal voxel-shape boxes and reuses identical",
                            "shape joins, so decoration mods that build the same shapes for every",
                            "block and wood variant stop recomputing them. Shapes are immutable.",
                            "The cache is released when mod loading completes.",
                            "Clients and dedicated servers. Restart required.",
                            "Works beside Canary (its specialised boxes are shared the same way); yields",
                            "to Lithium. Dedicated servers respect Compare Mode and the common master",
                            "switch; clients respect their own client master switch.")
                    .define("cacheLaunchVoxelShapes", true);
            streamlineObjectHolderCleanup = builder
                    .comment(
                            "Refines redundant object-holder cleanup with early safety exits and",
                            "one override-owner snapshot per registry during the cleanup pass.",
                            "Requires the object-holder cleanup backport. Disable for its original",
                            "per-holder checks. Restart required; does not change removal eligibility.")
                    .define("streamlineObjectHolderCleanup", true);
            parallelReloadPreparation = builder
                    .comment(
                            "Uses an instrumented preparation barrier for resource reload listeners.",
                            "Minecraft 1.18.2 already overlaps listener preparation, so this mainly provides",
                            "visibility and a stable place for future reload scheduling improvements.",
                            "Disabled by default because it does not currently reduce server reload work.")
                    .define("parallelReloadPreparation", false);
            releaseMixinClassTrees = builder
                    .comment(
                            "Dedicated servers only: Mixin keeps a copy of every mixin's class tree",
                            "for the whole run (tens of MB in a large pack). Once the server has started, and again",
                            "five minutes later, the trees of mixins whose targets are all loaded are kept as",
                            "compressed class bytes instead and rebuilt if Mixin ever needs one again, so nothing",
                            "Mixin does changes. Needs exactly Mixin 0.8.5 with the reviewed field layout and no",
                            "hot-swap agent; otherwise nothing is touched. Default on after paired server and reload checks.",
                            "Disabled by Compare Mode and the common optimization master switch. Restart required.")
                    .define("releaseMixinClassTrees", true);
            skipRedundantRegistryValidation = builder
                    .comment(
                            "EXPERIMENTAL: emulates LaunchFaster's registry-validation skipping.",
                            "The original implementation skips two of every three global calls and can miss",
                            "validation for unrelated registries. It is implemented for parity but disabled",
                            "until profiling proves the work is material and a stage-aware replacement is ready.")
                    .define("skipRedundantRegistryValidation", false);
            skipRegistryDump = builder
                    .comment(
                            "Skips Forge registry dump calls.",
                            "Forge already avoids constructing dump tables unless REGISTRYDUMP debug logging",
                            "is enabled, so this normally changes nothing. Opt in only when that diagnostic",
                            "output is intentionally not needed.")
                    .define("skipRegistryDump", false);
            parallelBlockStateInit = builder
                    .comment(
                            "EXPERIMENTAL: initializes deferred BlockState caches concurrently.",
                            "Initializes deferred BlockState caches in parallel during block-registry bake.",
                            "Ignored when lazyBlockStateCache is enabled and disabled when ModernFix is present.")
                    .define("parallelBlockStateInit", false);
            lazyBlockStateCache = builder
                    .comment(
                            "EXPERIMENTAL: defers BlockState cache construction until selected accessors",
                            "need it. Disabled by default because modded blocks may read other cached fields.")
                    .define("lazyBlockStateCache", false);
            cacheResourceListing = builder
                    .comment("Caches repeated ResourceManager.listResources calls until the next reload.")
                    .define("cacheResourceListing", true);
            indexImmutableModResources = builder
                    .comment(
                            "Indexes immutable jar-backed mod resource packs as a lazy tree.",
                            "Repeated model, blockstate, texture, and existence queries",
                            "reuse the index. Folder packs, live generated packs, and failed",
                            "or suspicious scans always keep Forge's original path.")
                    .define("indexImmutableModResources", true);
            indexCraftTweakerRecipeRemovals = builder
                    .comment(
                            "CraftTweaker 9.1.213: indexes proven built-in output-removal cases.",
                            "Actions and removals stay sequential and in their original order.",
                            "Custom recipes, ingredients and ambiguous matching keep the original path.",
                            "Works on clients and dedicated servers. Restart required.")
                    .define("indexCraftTweakerRecipeRemovals", true);
            parallelKubeJsRecipeFilters = builder
                    .comment(
                            "KubeJS 1802.5.5-build.569: evaluates a recipe script's remove / forEachRecipe",
                            "filter across worker threads when it is built only from KubeJS's data-only",
                            "filters and ingredients, then applies the matches in the original order.",
                            "Script functions and custom predicates stay on the calling thread.",
                            "Clients and dedicated servers. Restart required.")
                    .define("parallelKubeJsRecipeFilters", true);
            indexKubeJsRecipeRemovals = builder
                    .comment(
                            "KubeJS 1802.5.5-build.569: answers a recipe script's remove / stage filter that",
                            "names one recipe id or one plain output item from a per-event lookup table",
                            "instead of scanning every recipe, then runs KubeJS's own filter on those",
                            "candidates in the original order. Regex, tag, mod, input, NBT and script",
                            "filters keep the normal scan. Clients and dedicated servers. Restart required.")
                    .define("indexKubeJsRecipeRemovals", true);
            asyncChunkDiskReads = builder
                    .comment(
                            "Reads chunk region data on the chunk IO thread before the server thread",
                            "deserializes it, instead of blocking the server thread on the disk read and",
                            "inflate for every loaded chunk (vanilla 1.19 made the same change).",
                            "Deserialization, POI updates, Forge's ChunkDataEvent.Load and every error",
                            "path still run on the server thread in the vanilla order.",
                            "Controls only off-thread scheduling; VHA's pending-write isolation and",
                            "aborted-write commit guard stay enabled on supported Forge 40.3.x layouts",
                            "regardless of this setting or Compare Mode.",
                            "Integrated and dedicated server. Restart required.")
                    .define("asyncChunkDiskReads", true);
            indexObjectHolderDispatch = builder
                    .comment(
                            "Forge applies object-holder lookups after every registry event by visiting every",
                            "holder in the pack (tens of thousands), nearly all of which belong to another",
                            "registry and return at once. This visits only the holders that can act for the",
                            "registry in question, in the same order, and leaves everything else to Forge.",
                            "Any holder or Forge layout it does not recognise keeps the original full pass.",
                            "Restart required. Disabled by Compare Mode and the common master switch.")
                    .define("indexObjectHolderDispatch", true);
            lazyBlockStatePropertyCodecs = builder
                    .comment(
                            "Dedicated servers. Vanilla builds a serialization codec for every block and fluid",
                            "(tens of thousands in a large pack, tens of megabytes of heap) though only block-state",
                            "(de)serialization reads it: chunk palettes, worldgen and datapack JSON. This builds",
                            "each one on first use instead, from the same code, so every encoded and decoded",
                            "value and error message is unchanged. The first save or load of a block type pays its",
                            "small build once. Applies only while no other mod's mixin has changed StateDefinition;",
                            "any other layout keeps the original eager codecs.",
                            "Restart required. Disabled by Compare Mode and the common master switch.")
                    .define("lazyBlockStatePropertyCodecs", true);
            presizeBlockStateIdMap = builder
                    .comment(
                            "Forge numbers every block state (about 1.5 million in a large Vault Hunters pack) in a",
                            "hash map and a list that start small and double repeatedly while it fills, re-hashing",
                            "every state each time. This sizes both once, before the first fill, from the number of",
                            "states, so every state gets the same id in the same order. It acts only on an empty",
                            "map of the exact reviewed layout, once per run; any other layout keeps Forge's fill.",
                            "Restart required. Disabled by Compare Mode and the common master switch.")
                    .define("presizeBlockStateIdMap", true);
            skipReturningPlayerSpawnSearch = builder
                    .comment(
                            "Skips the ServerPlayer constructor's world-spawn search (chunk loads and",
                            "collision probes around the shared spawn) when its result is discarded:",
                            "on login when saved player data exists, and on respawn when a valid",
                            "bed or anchor position was found. New players, players without a",
                            "respawn point, fake players and mod-constructed players keep the",
                            "vanilla search at its original point. Restart required.")
                    .define("skipReturningPlayerSpawnSearch", true);
            optimizeChunkLighting = builder
                    .comment(
                            "Eliminates chunk-border light-unload lag spikes (MC-162253) without",
                            "leaking light maps: backports Minecraft 1.20's O(27) packed SectionState",
                            "neighbor counter to LayerLightSectionStorage, batches queued light-block",
                            "eviction, skips redundant sky-source flood-fills when promoted/above-top",
                            "sections already hold full sky light, and publishes removed sections to",
                            "visibleSectionData immediately so unloaded DataLayers are freed. Runs on",
                            "both clients and dedicated servers; yields to Starlight, Phosphor, Radon,",
                            "and Alfheim (and leaves client forget-packet handling to ForgetMeChunk or",
                            "Debugify if installed). Restart required.")
                    .define("optimizeChunkLighting", true);
            fixVanillaAndForgeMemoryLeaks = builder
                    .comment(
                            "Fixes core Minecraft 1.18.2 and Forge memory leaks on both clients and servers:",
                            "clears EntityTickList.passive right after ticking finishes, isolates Forge FakePlayer",
                            "advancement trackers from PlayerList and detaches them on level unload/server stop,",
                            "clears destroyed LivingEntity Brain memories (MC-260605) and hurt-by entity refs,",
                            "clears client crosshairPickEntity/hitResult on clearLevel, and frees TextureUtil",
                            "off-heap ByteBuffers when resource reads throw (MC-226729). Yields automatically to",
                            "AllTheLeaks, MemoryLeakFix, and Put A Plug In It! where they overlap. Restart required.")
                    .define("fixVanillaAndForgeMemoryLeaks", true);
            optimizeWorldgen = builder
                    .comment(
                            "Backports four bit-exact worldgen speedups to 1.18.2: flat primitive-array",
                            "Climate.RTree biome search (preserves exact tie-breaking), per-column caching",
                            "of height-invariant Climate.Sampler channels inside NoiseChunk, memoized",
                            "HolderHolder/Marker DensityFunction wrapping in NoiseChunk, and lazy",
                            "identity-cached TerraBlender NamespacedSurfaceRule compilation (yields to",
                            "TerraBlenderFix if installed). Restart required.")
                    .define("optimizeWorldgen", true);
            hardenPacketAndNbtParsing = builder
                    .comment(
                            "Hardens 1.18.2 packet, SNBT, and chat-component parsing against crash and OOM",
                            "exploits on both clients and servers: adds Minecraft 1.20.2+'s 512-level nesting",
                            "depth limit to TagParser, blocks exponential TranslatableComponent placeholder",
                            "and recursive-visit bombs (MC-251042) with graceful literal fallback, and guards",
                            "FriendlyByteBuf collection, map, and primitive-array decoders against negative",
                            "lengths and forged multi-gigabyte pre-allocations. Yields to CrashExploitFixer",
                            "if installed. Restart required.")
                    .define("hardenPacketAndNbtParsing", true);
            indexCraftingRecipes = builder
                    .comment(
                            "Indexes vanilla crafting, smelting, blasting, smoking, campfire-cooking, and",
                            "stonecutting recipes by their most selective anchor item in RecipeManager so",
                            "getRecipeFor and getRecipesFor avoid scanning tens of thousands of recipes.",
                            "Preserves exact vanilla match order and tie-breaking, composes with FastWorkbench",
                            "and Polymorph, and automatically rebuilds on recipe or tag reloads. Custom recipe",
                            "subclasses and non-vanilla ingredients remain in an always-checked fallback list.",
                            "Yields to FastSuite if installed. Restart required.")
                    .define("indexCraftingRecipes", true);
            optimizeServerTick = builder
                    .comment(
                            "Applies a curated set of vanilla-parity server tick and allocation optimizations:",
                            "tracks only actively pathing mobs in ServerLevel.sendBlockUpdated (skipping idle",
                            "mob scans and collision diffs when no mobs are navigating), eliminates per-tick",
                            "EquipmentSlot.values() and hot Direction.values() array clones in LivingEntity,",
                            "Level, RedStoneWireBlock, and PistonBaseBlock, and reuses the empty Brain.Provider",
                            "while bypassing DFU Codec.parse on empty-memory mob spawns and loads. Yields",
                            "automatically to Canary, Radium, or Lithium if installed. Restart required.")
                    .define("optimizeServerTick", true);
            optimizeStructureAndChunkGen = builder
                    .comment(
                            "Accelerates Jigsaw structure generation and chunk noise filling with bit-exact",
                            "vanilla parity: replaces O(N^3) VoxelShape boolean carving in JigsawPlacement with",
                            "a flat-array BoxOctree (yields to Structure Layout Optimizer if installed), and",
                            "uses direct unlocked PalettedContainer writes with a single recalcBlockCounts()",
                            "per modified section in NoiseBasedChunkGenerator.doFill (yields to Noisium or",
                            "C2ME if installed). Restart required.")
                    .define("optimizeStructureAndChunkGen", true);
            optimizeEntityAndNetwork = builder
                    .comment(
                            "Applies bit-exact entity movement/tracking and pure-Java Krypton networking",
                            "fast paths: short-circuits zero-velocity Entity.collide before AABB/entity",
                            "collision lookups (yields to VMP/Lithium/Radium/Canary), skips passenger stream",
                            "allocations in ChunkMap$TrackedEntity.getEffectiveRange for non-vehicles (yields",
                            "to VMP), and uses lookup-table VarInt sizing, bit-packed VarInt writes, and",
                            "zero-allocation Varint21 framing codecs (yields to Krypton or Pluto). Restart required.")
                    .define("optimizeEntityAndNetwork", true);
            fixVanillaGameplayBugs = builder
                    .comment(
                            "Applies curated non-render Minecraft 1.18.2 gameplay and engine bug fixes:",
                            "re-syncs player abilities, potion effects, XP, health, and food after cross-dimension",
                            "ServerPlayer.teleportTo (MC-124177), wakes sleeping players switching to Spectator",
                            "(MC-119417), stops dying pufferfish from stinging players (MC-155509), clears dead",
                            "Mob.target references (MC-183990), attributes fishing-rod pulls to the caster",
                            "(MC-100991), and prevents off-thread disconnect deadlocks when disconnect() runs",
                            "outside the server thread. Yields automatically to Debugify (gameplay fixes),",
                            "MasuCraftFixes (disconnect deadlock protection), and Vault 22.0.3-remastered.7297+ /",
                            "3.22.3.7297+ (disconnect deadlock protection) if installed. Restart required.")
                    .define("fixVanillaGameplayBugs", true);
            guardTickingCrashExceptions = builder
                    .comment(
                            "OPT-IN emergency crash quarantine (Neruina-style, disabled by default):",
                            "catches non-fatal ticking exceptions on non-player entities and block entities,",
                            "logs the full stack trace and exact coordinates once, and suspends ticking on",
                            "only that broken entity/block-entity without deleting blocks or inventories.",
                            "Never swallows OutOfMemoryError, StackOverflowError, LinkageError, ThreadDeath,",
                            "or Player ticks. Yields to Neruina or ErrorManager if installed. Restart required.")
                    .define("guardTickingCrashExceptions", false);
            builder.pop();

            builder.push("backports");
            EnumMap<BackportFeature, ForgeConfigSpec.BooleanValue> options =
                    new EnumMap<>(BackportFeature.class);
            for (BackportFeature feature : BackportFeature.values()) {
                if (feature == BackportFeature.RESOURCE_PACK_INDEXING) {
                    options.put(feature, indexImmutableModResources);
                    continue;
                }
                if (feature == BackportFeature.EVENT_BUS_WRAPPER_CACHE_CONCURRENCY_FIX) {
                    options.put(feature, builder.comment(
                            "Repairs the reviewed EventBus 5.0.3 ASM wrapper cache before parallel mod construction.",
                            "Only wrapper creation takes a lock; event dispatch is unchanged.",
                            "Unknown or already-used layouts and denied Unsafe access keep original behavior.",
                            "Java 24+ may print its one-time Unsafe deprecation warning. Restart required.",
                            "Correctness fix: independent of Compare Mode and optimization masters.")
                            .define(feature.configKey(), feature.defaultEnabled()));
                    continue;
                }
                options.put(
                        feature,
                        builder.comment(
                                        feature.displayName() + ".",
                                        "Restart required. VH Accelerator only takes ownership",
                                        "when this option is enabled, the implementation is present,",
                                        "the physical side is compatible, Compare Mode is off, and",
                                        "VHA's compatibility and exact-option ownership checks select this implementation."
                                )
                                .define(
                                        feature.configKey(),
                                        feature.defaultEnabled()
                                )
                );
            }
            backports = Collections.unmodifiableMap(options);
            builder.pop();
        }
    }

    /**
     * Read during block registration; falls back to the default if the common
     * config is not loaded yet.
     */
    public static boolean decocraftModelTrimmingEnabled() {
        try {
            return !compareModeEnabled() && COMMON.trimDecocraftModels.get();
        } catch (IllegalStateException notLoaded) {
            return !compareModeEnabled();
        }
    }

    public static boolean buildingGadgetsTemplateCompactionEnabled() {
        try {
            return commonOptimizationsEnabled() && COMMON.compactBuildingGadgetsTemplates.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    /**
     * Read loaded values for each new distribution. Before Forge loads the spec, reuse the one
     * migrated bootstrap snapshot; existing distribution maps keep their original lifetime.
     */
    public static boolean optimizeVaultLootCdfEnabled() {
        if (compareModeEnabled()) return false;
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.enableCommonOptimizations.get() && COMMON.optimizeVaultLootCdf.get();
        }
        return BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultLootCdf", true);
    }

    /** Read live for each new distribution; before Forge loads the spec, the migrated bootstrap snapshot. */
    public static boolean lazyCompactVaultLootCdfEnabled() {
        if (compareModeEnabled()) return false;
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.enableCommonOptimizations.get() && COMMON.lazyCompactVaultLootCdf.get();
        }
        return BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                && BootstrapCommonConfig.bool("compatibility", "lazyCompactVaultLootCdf", true);
    }

    /** Read when the server has started and once more five minutes later. */
    public static boolean releaseMixinClassTreesEnabled() {
        if (!COMMON_SPEC.isLoaded()) return false;
        try {
            return COMMON.releaseMixinClassTrees.get() && commonOptimizationsEnabled();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    public static boolean commonOptimizationsEnabled() {
        return !compareModeEnabled()
                && COMMON.enableCommonOptimizations.get();
    }

    public static boolean fixModMemoryLeaksEnabled() {
        if (compareModeEnabled()) {
            return false;
        }
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.enableCommonOptimizations.get() && COMMON.fixModMemoryLeaks.get();
        }
        return BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                && BootstrapCommonConfig.bool("compatibility", "fixModMemoryLeaks", true);
    }

    /** Correctness fix; read live, independent of Compare Mode and the optimization master switch. */
    public static boolean fixVaultChallengeUnloadHangEnabled() {
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.fixVaultChallengeUnloadHang.get();
        }
        return BootstrapCommonConfig.bool("compatibility", "fixVaultChallengeUnloadHang", true);
    }

    /** Correctness fix; read live, independent of Compare Mode and the optimization master switch. */
    public static boolean fixVaultChallengeControllerNpeEnabled() {
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.fixVaultChallengeControllerNpe.get();
        }
        return BootstrapCommonConfig.bool("compatibility", "fixVaultChallengeControllerNpe", true);
    }

    public static boolean compareModeEnabled() {
        return BootstrapCompareMode.enabled();
    }

    public static void setCompareMode(boolean enabled) {
        COMMON.compareMode.set(enabled);
        COMMON.compareMode.save();
        BootstrapCompareMode.set(enabled);
        VHAccelerator.LOGGER.info(
                "Compare Mode {} and saved",
                enabled ? "enabled" : "disabled"
        );
    }

    public static boolean timersEnabled() {
        return COMMON.timers.get();
    }

    public static void setTimersEnabled(boolean enabled) {
        COMMON.timers.set(enabled);
        COMMON.timers.save();
    }

    public static boolean debugDiagnosticsEnabled() {
        return BootstrapDebugDiagnostics.enabled();
    }

    public static void setDebugDiagnosticsEnabled(boolean enabled) {
        COMMON.debug.set(enabled);
        COMMON.debug.save();
        BootstrapDebugDiagnostics.set(enabled);
    }

    public static boolean jeiRecipeAuditEnabled() {
        return COMMON.jeiRecipeAudit.get();
    }

    public static void setJeiRecipeAuditEnabled(boolean enabled) {
        COMMON.jeiRecipeAudit.set(enabled);
        COMMON.jeiRecipeAudit.save();
    }

    public static boolean startupJfrEnabled() {
        return COMMON.startupJfr.get();
    }

    public static boolean vaultGenTimersEnabled() {
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.vaultGenTimers.get();
        }
        return BootstrapCommonConfig.bool("diagnostics", "vaultGenTimers", false);
    }

    public static void setVaultGenTimersEnabled(boolean enabled) {
        COMMON.vaultGenTimers.set(enabled);
        COMMON.vaultGenTimers.save();
        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics.setEnabled(enabled);
    }

    public static boolean optimizeVaultBedrockEmptyEntitySkipEnabled() {
        if (compareModeEnabled()) {
            return false;
        }
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.enableCommonOptimizations.get()
                    && COMMON.optimizeVaultGeneration.get()
                    && COMMON.optimizeVaultBedrockEmptyEntitySkip.get();
        }
        return BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneration", true)
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultBedrockEmptyEntitySkip", true);
    }

    public static void setOptimizeVaultBedrockEmptyEntitySkipEnabled(boolean enabled) {
        COMMON.optimizeVaultBedrockEmptyEntitySkip.set(enabled);
        COMMON.optimizeVaultBedrockEmptyEntitySkip.save();
        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.ProtoSectionPlacer
                .setSkipEmptyBedrockEntityClear(optimizeVaultBedrockEmptyEntitySkipEnabled());
    }

    public static boolean optimizeVaultUniformBedrockFillEnabled() {
        if (compareModeEnabled()) {
            return false;
        }
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.enableCommonOptimizations.get()
                    && COMMON.optimizeVaultGeneration.get()
                    && COMMON.optimizeVaultUniformBedrockFill.get();
        }
        return BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneration", true)
                && BootstrapCommonConfig.bool("compatibility", "optimizeVaultUniformBedrockFill", true);
    }

    public static void setOptimizeVaultUniformBedrockFillEnabled(boolean enabled) {
        COMMON.optimizeVaultUniformBedrockFill.set(enabled);
        COMMON.optimizeVaultUniformBedrockFill.save();
        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.ProtoSectionPlacer
                .setUniformBedrockFill(optimizeVaultUniformBedrockFillEnabled());
    }

    public static boolean fastCompatFirstUseCheckEnabled() {
        if (COMMON_SPEC.isLoaded()) {
            return COMMON.fastCompatFirstUseCheck.get();
        }
        return BootstrapCommonConfig.bool("diagnostics", "fastCompatFirstUseCheck", true);
    }

    public static void setFastCompatFirstUseCheckEnabled(boolean enabled) {
        COMMON.fastCompatFirstUseCheck.set(enabled);
        COMMON.fastCompatFirstUseCheck.save();
        dev.hoyin1600p.vhaccelerator.compat.CompatMixinGroups.setFastFirstUseCheck(enabled);
    }

    public static boolean instrumentationEnabled() {
        return timersEnabled() || debugDiagnosticsEnabled();
    }
}
