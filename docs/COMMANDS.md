# VH Accelerator Commands Reference

Complete command guide for **VH Accelerator**, split into **Client** and **Server** branches and organized into the exact same subcategories as the in-game settings screen.

> **Tip — In-game Settings Screen:** You can also change every setting visually in the built-in Vault Hunters-styled settings screen (with click-to-expand explanations and an OP-4 **Server** tab) by binding **Open VH Accelerator settings** under *Options → Controls → VH Accelerator* or via Forge's **Mods → VH Accelerator → Config** button.

## Quick Syntax & Permissions

- **Inspect a setting:** Run the command with no argument or with `status` (e.g., `/vha client fastIpPing` or `/vha server optimizeChunkLighting status`).
- **Toggle a setting:** Append `on` or `off` (e.g., `/vha server guardTickingCrashExceptions on`). All changes are saved immediately to the matching `.toml` file.
- **Multiplayer dispatch:** `/vha client ...`, `/vha updates ...`, and `/vha reload_jei` always run locally on your client (no server permission needed). `/vha server ...`, `/vha recipes dump`, and `/vha dump blockshape` always run on the server and are never shadowed by the client.
- **Operator permissions:**
  - **Client commands:** Available to every player locally (`No OP required`).
  - **Server setting toggles (`/vha server ...`) & block-shape dumps (`/vha dump blockshape`):** Require **OP level 4** (or the dedicated-server console), matching the OP-4 Server Settings screen.
  - **Server status & diagnostic shorthands (`/vha`, `/vha compare`, `/vha timers`, `/vha debug`, `/vha jei_audit`, `/vha backports`, `/vha recipes dump`):** Require **OP level 2+** on a dedicated server (or console).

## Contents

- [1. Client Commands](#1-client-commands)
  - [General](#client-general)
  - [Launch & loading](#client-launch)
  - [Joining worlds](#client-join)
  - [Vault Hunters](#client-vault)
  - [Mod compatibility](#client-compat)
  - [Memory](#client-memory)
  - [Diagnostics](#client-diagnostics)
- [2. Server Commands](#2-server-commands)
  - [General](#server-general)
  - [Launch & loading](#server-launch)
  - [Vault Hunters](#server-vault)
  - [Mod compatibility](#server-compat)
  - [Memory](#server-memory)
  - [Server & engine](#server-server)
  - [Backports](#server-backports)
  - [Diagnostics](#server-diagnostics)

---

## 1. Client Commands

Client commands run locally on your Minecraft client (no server permissions required) and save to `config/vhaccelerator-client.toml` (or local `config/vhaccelerator-common.toml` for local diagnostic shorthands). There are **86** boolean toggles available under `/vha client <setting> [on|off|status]`.

### Client Overview & Utility Commands

| Command | What it does | Timing |
| --- | --- | --- |
| `/vha` | Reports current Compare Mode, timers, debug, JEI audit, active backports, and update-check status together. | Read-only |
| `/vha client` / `/vha client list` | Lists how many client toggles are ON/OFF and calls out any non-default overrides. | Read-only |
| `/vha updates [on\|off\|status]` | Enables, disables, or checks GitHub update notifications (independent of Forge's global setting). | Immediate |
| `/vha updates critical` | Shows only updates marked critical (default). | Immediate |
| `/vha updates all` | Shows both normal and critical update notices. | Immediate |
| `/vha reload_jei` | Forces an in-world JEI recovery reload from live synchronized recipes and tags, bypassing VHA's JEI caches. | Immediate (in world) |
| `/vha backports` | Lists every ModernFix backport and whether VH Accelerator or another mod owns it for this launch. | Read-only |

<a id="client-general"></a>
### Client — General

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client enableClientOptimizations [on\|off\|status]` | Client optimizations | `ON` | Restart client | Main switch for the client-side speed-ups. |
| `/vha client checkForUpdates [on\|off\|status]` | Check for updates | `ON` | Immediate | Looks online for new VH Accelerator versions and tells you. |

**Non-boolean settings in this tab:**

- **`Which updates to show`** (`updates.updateTypes`, default `CRITICAL`): Controlled via `/vha updates critical` or `/vha updates all` — Choose between critical updates only or every update.

<a id="client-launch"></a>
### Client — Launch & loading

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client overlapModelPreparation [on\|off\|status]` | Overlap model preparation | `ON` | Restart client | Prepares model and block lists at the same time during launch. |
| `/vha client parallelModelLoading [on\|off\|status]` | Load models in parallel | `ON` | Restart client | Reads ordinary model files on several threads at launch. |
| `/vha client parallelBlockStateLoading [on\|off\|status]` | Load block files in parallel | `ON` | Restart client | Reads block definition files on several threads at launch. |
| `/vha client parallelAtlasStitching [on\|off\|status]` | Build texture sheets in parallel | `OFF` | Restart client | Experimental. Builds texture sheets on several threads at launch. |
| `/vha client serializeAtlasStitchEvents [on\|off\|status]` | Safer parallel texture sheets | `ON` | Restart client | Keeps mod texture hooks one at a time if sheets build in parallel. |
| `/vha client parallelModelBaking [on\|off\|status]` | Bake models in parallel | `ON` | Restart client | Builds block and item models on background threads at launch. |
| `/vha client asyncCrashReportPreload [on\|off\|status]` | Warm up crash reporting later | `ON` | Restart client | Moves a small startup chore to a background thread. |
| `/vha client persistentModelJsonCache [on\|off\|status]` | Remember model files on disk | `ON` | Restart client | Saves the list of model files so later launches start faster. |
| `/vha client prewarmPersistentPlainModels [on\|off\|status]` | Read remembered models early | `ON` | Restart client | Starts reading saved models before the game needs them. |
| `/vha client separateModelPrewarmIo [on\|off\|status]` | Split model reading steps | `ON` | Restart client | Lets disk reading and model checking overlap during launch. |
| `/vha client optimizeMaterialCacheSession [on\|off\|status]` | Lighter texture-list restore | `ON` | Restart client | Avoids extra copying when restoring saved texture lists. |
| `/vha client isolateBackgroundNetworkWork [on\|off\|status]` | Separate online checks | `ON` | Restart client | Runs optional online checks away from the loading threads. |
| `/vha client persistentBlockStateJsonCache [on\|off\|status]` | Remember block files on disk | `ON` | Restart client | Saves the block definition files so later launches start faster. |
| `/vha client preSizeModelCaches [on\|off\|status]` | Reserve model table space | `ON` | Restart client | Sizes the model tables up front to avoid repeated resizing. |
| `/vha client stageModelCacheSizing [on\|off\|status]` | Fine-tune model table sizes | `ON` | Restart client | Sets table sizes again once the real model count is known. |
| `/vha client promoteCachedTopLevelModels [on\|off\|status]` | Skip repeated model lookups | `ON` | Restart client | Avoids looking up the same loaded model twice at launch. |
| `/vha client asyncUserApiService [on\|off\|status]` | Background account check | `ON` | Restart client | Sets up the online account service without holding up startup. |
| `/vha client memoizeModelMaterials [on\|off\|status]` | Remember model texture lists | `ON` | Restart client | Stops the game working out each model's textures repeatedly. |
| `/vha client persistentModelMaterialCache [on\|off\|status]` | Save texture lists to disk | `ON` | Restart client | Saves which textures each model uses for later launches. |
| `/vha client deduplicateModelMaterialCollection [on\|off\|status]` | Skip repeated texture lookups | `ON` | Restart client | Collects textures once for identical models. |
| `/vha client cacheBlockStateModelLocations [on\|off\|status]` | Reuse block model names | `ON` | Restart client | Builds each block state's model name once, not twice. |
| `/vha client cacheMultipartSelectorPredicates [on\|off\|status]` | Cache multipart block rules | `ON` | Restart client | Reuses simple multipart state rules during model setup and baking. |
| `/vha client lazyBakeEventModels [on\|off\|status]` | Lazy models for mod hooks | `ON` | Restart client | Stops some mods forcing every model to be built at launch. |
| `/vha client parallelBlockStateModelLocations [on\|off\|status]` | Prepare model names in parallel | `ON` | Restart client | Works out block model names on several threads at launch. |
| `/vha client parallelBlockModelCache [on\|off\|status]` | Build block model lookup faster | `ON` | Restart client | Fills the block-to-model table on several threads. |
| `/vha client deferItemModelBaking [on\|off\|status]` | Delay item models until used | `ON` | Restart client | Builds inventory item models the first time you see them. |
| `/vha client deferBlockStateModelBaking [on\|off\|status]` | Delay block models until used | `ON` | Restart client | Builds plain block models the first time they are needed. |
| `/vha client skipBlockStateGraphLoading [on\|off\|status]` | Skip unchanged block files | `ON` | Restart client | Later launches skip re-reading plain block files. |
| `/vha client protectDynamicModels [on\|off\|status]` | Protect special models | `ON` | Restart client | Keeps special or changing models on the safe one-thread path. |
| `/vha client indexModelBakeRegistries [on\|off\|status]` | Faster model hook lookups | `ON` | Restart client | Speeds up how mods look up models during launch. |

<a id="client-join"></a>
### Client — Joining worlds

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client prefetchJoinRecipeFingerprint [on\|off\|status]` | Start recipe check early | `ON` | Immediate | Begins checking the saved recipe list as soon as you join. |
| `/vha client fastIpPing [on\|off\|status]` | Faster IP ping & server list | `ON` | Restart client | Skips reverse DNS for IP servers and unblocks server pings. |
| `/vha client suspendIntegratedServerDuringJoin [on\|off\|status]` | Pause world while joining | `ON` | Immediate | Holds your singleplayer world still until you have fully joined. |
| `/vha client parallelJeiIngredientSorting [on\|off\|status]` | Faster JEI item sorting | `ON` | Immediate | Sorts JEI's item list on several threads when you join. |
| `/vha client asyncJeiSearchIndex [on\|off\|status]` | Build JEI search in background | `ON` | Immediate | Builds JEI's search list on a worker thread. |
| `/vha client parallelJeiSearchPrefixes [on\|off\|status]` | JEI search tables in parallel | `ON` | Immediate | Fills JEI's search tables on several threads. |
| `/vha client optimizeJeiIngredientFilterConstruction [on\|off\|status]` | Faster JEI startup | `ON` | Immediate | Skips repeated bookkeeping while JEI builds its item filter. |
| `/vha client persistentVanillaIngredientCache [on\|off\|status]` | Remember JEI item list | `ON` | Immediate | Saves JEI's list of vanilla items between launches. |
| `/vha client parallelVanillaRecipeValidation [on\|off\|status]` | Check JEI recipes in parallel | `ON` | Immediate | Checks JEI's vanilla recipe lists on several threads. |
| `/vha client persistentVanillaRecipeValidationCache [on\|off\|status]` | Remember checked JEI recipes | `OFF` | Immediate | Saves which JEI recipes passed the check. Often not faster. |
| `/vha client persistentJeiRecipeIndexCache [on\|off\|status]` | Remember JEI recipe index | `ON` | Immediate | Saves JEI's recipe-to-ingredient index between launches. |

<a id="client-vault"></a>
### Client — Vault Hunters

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client indexVaultSmeltingJeiRecipes [on\|off\|status]` | Faster tool-smelting in JEI | `ON` | Immediate | Speeds up the Vault tool-smelting page in JEI. |
| `/vha client indexVaultCascadeModifiers [on\|off\|status]` | Faster cascade modifiers | `ON` | Immediate | Keeps long cake vaults from slowing down with each cake. |
| `/vha client cacheVaultModifierViews [on\|off\|status]` | Reuse vault modifier list | `ON` | Immediate | Reuses the vault modifier list instead of rebuilding it. |
| `/vha client indexVaultModifierTicks [on\|off\|status]` | Faster modifier updates | `ON` | Immediate | Updates only new or timed modifiers each tick. |
| `/vha client snapshotVaultEventListeners [on\|off\|status]` | Faster vault events | `ON` | Immediate | Stops copying every event listener list on every event. |
| `/vha client filterVaultCascadeByState [on\|off\|status]` | Skip non-matching blocks | `ON` | Immediate | Cascade modifiers skip blocks they would ignore anyway. |
| `/vha client filterVaultCascadeChunk [on\|off\|status]` | Skip non-matching (Vault 21.6+) | `ON` | Immediate | The same skip for Vault Hunters 21.6 and newer. |
| `/vha client repairEmptyBookPiles [on\|off\|status]` | Fix empty book piles | `ON` | Immediate | Stops magenta "Missing: book_pile" blocks in library rooms. |
| `/vha client stagedVaultGroupLoading [on\|off\|status]` | Spread out vault group setup | `ON` | Immediate | Builds Vault block and mob groups in small slices. |
| `/vha client lazyVaultLootCdf [on\|off\|status]` | Work out loot odds on demand | `ON` | Immediate | Builds each loot table's odds only when first needed. |
| `/vha client deferVaultAtlasUploads [on\|off\|status]` | Spread out Vault texture upload | `ON` | Restart client | Uploads Vault's menu textures during the loading screen fade. |
| `/vha client cacheVaultTooltips [on\|off\|status]` | Cache Vault tooltips | `ON` | Immediate | Remembers Vault item tooltip lookups so hovering is quicker. |
| `/vha client optimizeVaultAtlasValidation [on\|off\|status]` | Skip Vault texture checks | `ON` | Immediate | Skips a warning-only texture check unless debug is on. |

**Non-boolean settings in this tab:**

- **`Group setup time per tick`** (`compatibility.vaultGroupTickBudgetMillis`, default `4 (range 1–25)`): Numeric slider/value — edit in the in-game settings screen or `config/vhaccelerator-client.toml`. Most time spent per tick on spread-out vault group setup.

<a id="client-compat"></a>
### Client — Mod compatibility

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client takeOverBuildScapeModelLoading [on\|off\|status]` | Load BuildScape models itself | `ON` | Restart client | VH Accelerator loads BuildScape's models with the rest. |
| `/vha client preSizeFerriteCoreQuadCache [on\|off\|status]` | Pre-size FerriteCore table | `ON` | Restart client | Remembers FerriteCore's table size for faster later launches. |
| `/vha client parallelCraftTweakerRecipeRemoval [on\|off\|status]` | Faster CraftTweaker removals | `ON` | Immediate | Finds recipes to remove on several threads. |
| `/vha client indexCreateBlockCuttingRecipes [on\|off\|status]` | Faster Create block cutting | `ON` | Immediate | Speeds up Create's block-cutting page in JEI. |
| `/vha client prefetchCtmTextureMetadata [on\|off\|status]` | Read CTM texture data early | `ON` | Immediate | Reads Connected Textures data on several threads. |
| `/vha client indexKubeJsPackFiles [on\|off\|status]` | Faster KubeJS file checks | `ON` | Immediate | Answers KubeJS file checks from one listing. |
| `/vha client lazyGeckoLibResources [on\|off\|status]` | Load GeckoLib files on demand | `ON` | Immediate | Loads animation and model files when first drawn. |
| `/vha client persistentEveryCompatPack [on\|off\|status]` | Remember Every Compat pack | `ON` | Restart client | Saves Every Compat's generated textures between launches. |
| `/vha client memoizeCtmModelBakeTraversal [on\|off\|status]` | Faster CTM model setup | `ON` | Restart client | Reuses CTM's model results while models are built. |
| `/vha client disableEveryCompatDebugResourceDump [on\|off\|status]` | Skip Every Compat debug copy | `ON` | Restart client | Stops Every Compat writing a big debug copy each launch. |
| `/vha client cacheDecocraftBbModels [on\|off\|status]` | Reuse Decocraft model files | `ON` | Restart client | Parses each Decocraft model file once, not per variant. |
| `/vha client indexPowahWikiRecipes [on\|off\|status]` | Faster Powah wiki | `ON` | Immediate | Indexes recipes once for Powah's in-game wiki. |
| `/vha client parallelJeiTweakerMatching [on\|off\|status]` | Faster JEITweaker hiding | `ON` | Immediate | Matches JEITweaker hidden items on several threads. |
| `/vha client cacheJerCompatibility [on\|off\|status]` | Preload Just Enough Resources | `ON` | Immediate | Loads JER loot data in the menus and reuses it. |
| `/vha client parallelCraftTweakerTagBinding [on\|off\|status]` | Faster CraftTweaker tags | `ON` | Immediate | Decodes CraftTweaker's synced tags on several threads. |
| `/vha client compactCraftTweakerClientReplayLogging [on\|off\|status]` | Shorter CraftTweaker log | `ON` | Immediate | Shrinks repeated CraftTweaker messages in the log. |
| `/vha client parallelThermalRecipeRefresh [on\|off\|status]` | Faster Thermal recipe refresh | `ON` | Immediate | Refreshes Thermal's machine recipes on several threads. |
| `/vha client cacheIronFurnacesJeiRecipes [on\|off\|status]` | Reuse Iron Furnaces JEI lists | `ON` | Immediate | Builds Iron Furnaces' fuel and smoking lists once per session. |
| `/vha client persistentIronFurnacesFuelCache [on\|off\|status]` | Remember Iron Furnaces fuel | `ON` | Immediate | Saves Iron Furnaces fuel results between launches. |
| `/vha client precompileIronFurnacesJeiRecipes [on\|off\|status]` | Pre-build Iron Furnaces list | `ON` | Immediate | Builds Iron Furnaces' smoking list during the main menu. |
| `/vha client optimizeIndustrialForegoingStoneWorkJeiRecipes [on\|off\|status]` | Faster Industrial Foregoing JEI | `ON` | Immediate | Builds Industrial Foregoing stonework recipes more quickly. |
| `/vha client deferXaeroOnlineChecks [on\|off\|status]` | Delay Xaero online checks | `ON` | Restart client | Runs Xaero's update and Patreon checks after the menu appears. |
| `/vha client suppressXaeroUpdateScreen [on\|off\|status]` | Hide Xaero update screen | `ON` | Restart client | Stops Xaero's update notice taking over the title screen. |
| `/vha client boundFarsightChunkRetention [on\|off\|status]` | Limit Farsight chunk memory | `ON` | Immediate | Drops far chunks the server unloaded that Farsight keeps. |

**Non-boolean settings in this tab:**

- **`JEITweaker parallel threshold`** (`compatibility.jeiTweakerParallelThreshold`, default `256 (range 32–100000)`): Numeric slider/value — edit in the in-game settings screen or `config/vhaccelerator-client.toml`. Smallest item count that uses the parallel JEITweaker match.
- **`Menu pre-build time per frame`** (`compatibility.ironFurnacesPrecompileFrameBudgetMillis`, default `3 (range 1–8)`): Numeric slider/value — edit in the in-game settings screen or `config/vhaccelerator-client.toml`. Most time the menu spends on the Iron Furnaces pre-build.

<a id="client-memory"></a>
### Client — Memory

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client releaseCacheMemoryAfterUse [on\|off\|status]` | Free cache memory after launch | `ON` | Restart client | Drops launch cache copies from memory once they are used. |
| `/vha client releaseBakeryLoadMaps [on\|off\|status]` | Free model loading memory | `ON` | Restart client | Releases model loading tables once models are applied. |
| `/vha client compactModelFaceLists [on\|off\|status]` | Shrink model face lists | `ON` | Restart client | Stores simple model data in exact-size lists. |
| `/vha client deduplicateModelLocationPaths [on\|off\|status]` | Share model name text | `ON` | Restart client | Keeps one copy of each block or item name in memory. |

<a id="client-diagnostics"></a>
### Client — Diagnostics

Local diagnostic shorthands (run on your client in multiplayer, or in singleplayer):

| Command | What it does | Timing |
| --- | --- | --- |
| `/vha compare [on\|off\|status]` | Disables all VH Accelerator optimizations while keeping selected measurement tools for A/B testing. | Restart client |
| `/vha timers [on\|off\|status]` | Toggles routine chat timing lines and timing logs (the main-menu launch timer stays visible). | Immediate |
| `/vha debug [on\|off\|status]` | Toggles detailed diagnostic profiling and diagnostic-only mixins. | Restart to load/unload mixins |
| `/vha jei_audit [on\|off\|status]` | Logs repaired JEI recipe plans and cached-versus-live differences on the next login. | Immediate / next login |

| Command | Setting Name | Default | Timing | What it does |
| --- | --- | :---: | --- | --- |
| `/vha client recordBlockStateMaterialManifest [on\|off\|status]` | Record block texture manifest | `OFF` | Restart client | Experimental. Saves research data only. No speed or memory gain. |
| `/vha client profileClientLaunchPhases [on\|off\|status]` | Time launch phases | `ON` | Restart client | Times loading phases. Does nothing unless Debug logging is on. |

---

## 2. Server Commands

Server commands run on the dedicated server (console or in-game with operator permissions) and also work in singleplayer when cheats are enabled. Every `/vha server ...` toggle requires **OP level 4**, writes atomically to `config/vhaccelerator-common.toml` through the same service as the OP-4 **Server** settings tab, and records an audit line in the server log. There are **120** toggles available under `/vha server <setting> [on|off|status]`.

### Server Overview & Administrative Commands

| Command | Permission | What it does | Timing |
| --- | :---: | --- | --- |
| `/vha` | OP 2+ | Prints server Compare Mode, timers, debug, JEI audit, and active backport ownership summary. | Read-only |
| `/vha server` / `/vha server list` | **OP 4** | Lists how many server settings are ON/OFF and calls out any non-default overrides. | Read-only |
| `/vha backports` | OP 2+ | Lists every ModernFix backport and which mod owns it on this server launch. | Read-only |
| `/vha recipes dump` | OP 2+ | Writes a differential recipe snapshot JSON to `logs/vhaccelerator/` on the server thread for CraftTweaker/KubeJS parity checks. | Immediate |
| `/vha dump blockshape` | **OP 4** | Exports ordered block-registry shape metadata (`logs/vhaccelerator/blockshape-*.json.gz`) for offline diagnostics. | Immediate |

<a id="server-general"></a>
### Server — General

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server enableCommonOptimizations [on\|off\|status]` | **OP 4** | Shared optimizations | `ON` | Restart server | Main switch for speed-ups shared by singleplayer and servers. |

<a id="server-launch"></a>
### Server — Launch & loading

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server optimizeVoxelShapeMerging [on\|off\|status]` | **OP 4** | Faster block hit-box setup | `ON` | Restart server | Speeds up building block hit boxes while mods load. |
| `/vha server cacheLaunchVoxelShapes [on\|off\|status]` | **OP 4** | Reuse block shapes at launch | `ON` | Restart server | Shares identical block shapes while mods load. |
| `/vha server cacheResourceListing [on\|off\|status]` | **OP 4** | Remember resource lists | `ON` | Immediate | Reuses repeated resource searches until the next reload. |

<a id="server-vault"></a>
### Server — Vault Hunters

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server fixBuddingCrystalChunkLoad [on\|off\|status]` | **OP 4** | Fix budding crystal freezes | `ON` | Immediate | Prevents server freezes when budding crystal chunks load. |
| `/vha server fixVaultChallengeUnloadHang [on\|off\|status]` | **OP 4** | Fix challenge unload freezes | `ON` | Immediate | Stops challenge rooms from freezing the server on Vault unload. |
| `/vha server fixVaultChallengeControllerNpe [on\|off\|status]` | **OP 4** | Fix challenge controller crashes | `ON` | Immediate | Stops uninitialized challenge controllers from crashing the server. |
| `/vha server fixDeadVaultLoginRescue [on\|off\|status]` | **OP 4** | Rescue dead-vault logins | `ON` | Restart server | Returns players logging into ended Vaults to a safe spawn point. |
| `/vha server optimizeVaultLootCdf [on\|off\|status]` | **OP 4** | Faster Vault loot tables | `ON` | Immediate | Speeds up how Vault Hunters builds its loot odds. |
| `/vha server lazyCompactVaultLootCdf [on\|off\|status]` | **OP 4** | Compact loot odds (servers) | `ON` | Immediate | Saves about 130 MB of server memory. |
| `/vha server optimizeVaultGeneration [on\|off\|status]` | **OP 4** | Faster Vault generation | `ON` | Restart server | Master switch for all Vault room loading and chunk placement speedups. |
| `/vha server optimizeVaultTemplateLoading [on\|off\|status]` | **OP 4** | Vault: Parallel room loading | `ON` | Restart server | Speeds up first-vault cold-start `.nbt` room loading. |
| `/vha server optimizeVaultStreamingNbtLoad [on\|off\|status]` | **OP 4** | Vault: Streaming .nbt loader | `ON` | Restart server | Decodes room `.nbt` files directly into compact block arrays. |
| `/vha server optimizeVaultRoomCachePrefetch [on\|off\|status]` | **OP 4** | Vault: Parallel room prefetch | `ON` | Restart server | Prefetches room `.nbt` files in parallel during Vault init. |
| `/vha server optimizeVaultJigsawPrefetch [on\|off\|status]` | **OP 4** | Vault: Jigsaw child prefetch | `ON` | Restart server | Prefetches small-pool jigsaw child pieces in parallel. |
| `/vha server optimizeVaultGeneratorPool [on\|off\|status]` | **OP 4** | Vault: Multi-thread Vault-Gen | `ON` | Restart server | Lets `Vault-Gen` use multiple workers instead of 1 thread. |
| `/vha server optimizeVaultBedrockEmptyEntitySkip [on\|off\|status]` | **OP 4** | Vault: Skip empty bedrock clear | `ON` | Immediate | Skips no-op block-entity clearing during bedrock fill. |
| `/vha server optimizeVaultUniformBedrockFill [on\|off\|status]` | **OP 4** | Vault: Uniform bedrock fill | `ON` | Immediate | Fills solid bedrock sections in O(1) with a single-value palette. |
| `/vha server optimizeVaultSectionSlicing [on\|off\|status]` | **OP 4** | Vault: Fast section slicing | `ON` | Restart server | Cuts allocations when splitting Vault rooms into 16x16x16 sections. |
| `/vha server optimizeVaultSectionEviction [on\|off\|status]` | **OP 4** | Vault: Free placed sections | `ON` | Restart server | Frees each 16x16x16 Vault section as soon as it is placed. |
| `/vha server optimizeVaultSectionPlacement [on\|off\|status]` | **OP 4** | Vault: Direct section fill | `ON` | Restart server | Speeds up ProtoChunk section writes and Vault bedrock filling. |
| `/vha server optimizeVaultPartialBlockState [on\|off\|status]` | **OP 4** | Vault: Fast state transforms | `ON` | Restart server | Skips redundant property and rotation work on plain blocks. |
| `/vha server optimizeVaultTileMapper [on\|off\|status]` | **OP 4** | Vault: Fast tile mapper | `ON` | Restart server | Cuts per-tile allocations in `TransformTileProcessor` and `TileMapper`. |

<a id="server-compat"></a>
### Server — Mod compatibility

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server deferTargetDummyDispenserRegistration [on\|off\|status]` | **OP 4** | Fix Target Dummy startup | `ON` | Restart server | Fixes a startup crash risk in Target Dummy 1.5.2. |
| `/vha server restoreSmoothBootThreadPriorities [on\|off\|status]` | **OP 4** | Undo Smooth Boot slowdown | `ON` | Restart server | Keeps Smooth Boot from starving loading work. |
| `/vha server suppressLightspeedCaches [on\|off\|status]` | **OP 4** | Suppress Lightspeed on servers | `ON` | Restart server | Disables guarded Lightspeed caches on dedicated servers. |
| `/vha server parallelKubeJsRecipeFilters [on\|off\|status]` | **OP 4** | Faster KubeJS recipe filters | `ON` | Restart server | Matches KubeJS recipe filters on several threads. |
| `/vha server indexKubeJsRecipeRemovals [on\|off\|status]` | **OP 4** | Indexed KubeJS recipe removals | `ON` | Restart server | Looks up KubeJS removals by recipe id or output item. |
| `/vha server shortCircuitLootJsRegexFilters [on\|off\|status]` | **OP 4** | Faster LootJS regex filters | `ON` | Restart server | Stops LootJS regex loot filters from listing every matching item. |
| `/vha server deferThermalConvertedFuels [on\|off\|status]` | **OP 4** | Defer Thermal fuel lists | `ON` | Restart server | Builds Thermal's JEI-only fuel lists on first use, not each reload. |
| `/vha server preserveRefinedStorageCraftingTasks [on\|off\|status]` | **OP 4** | Keep RS crafting tasks on save | `ON` | Restart server | Preserves unread Refined Storage crafting tasks across restarts. |
| `/vha server skipUnloadedRefinedStorageTicking [on\|off\|status]` | **OP 4** | Skip unloaded RS chunk ticking | `ON` | Restart server | Stops Refined Storage from force-loading or ticking unloaded chunks. |
| `/vha server sortQuarkModuleRegistration [on\|off\|status]` | **OP 4** | Sort Quark module registration | `ON` | Restart server | Orders Quark modules alphabetically for consistent registries. |

<a id="server-memory"></a>
### Server — Memory

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server trimDecocraftModels [on\|off\|status]` | **OP 4** | Trim Decocraft model memory | `ON` | Restart server | Cuts the memory Decocraft's models use. |
| `/vha server compactFerriteCorePropertyMaps [on\|off\|status]` | **OP 4** | Slim FerriteCore block data | `ON` | Restart server | Saves memory per block state when FerriteCore is present. |
| `/vha server compactBuildingGadgetsTemplates [on\|off\|status]` | **OP 4** | Compact BuildingGadgets data | `ON` | Restart server | Memory saving for dedicated-server templates. |
| `/vha server shareAe2ThingsDiskStrings [on\|off\|status]` | **OP 4** | Share AE2Things disk text | `ON` | Restart server | Saves server memory when AE2Things DISK cells hold many items. |
| `/vha server compactWorldZonesMemberships [on\|off\|status]` | **OP 4** | Compact Vault zone lookup | `ON` | Restart server | Saves memory in Vault zone lookups on servers. Default on. |
| `/vha server releaseLevelPinningReferences [on\|off\|status]` | **OP 4** | Free worlds after leaving | `ON` | Restart server | Stops leftovers from holding a world in memory after you leave. |
| `/vha server fixModMemoryLeaks [on\|off\|status]` | **OP 4** | Fix mod memory leaks | `ON` | Restart server | Plugs memory leaks in Curios, Spark, PneumaticCraft, Vault Integrations, Jade, etc. |
| `/vha server fixVanillaAndForgeMemoryLeaks [on\|off\|status]` | **OP 4** | Fix core game & Forge leaks | `ON` | Restart server | Plugs five core Minecraft and Forge memory leaks. |
| `/vha server releaseMixinClassTrees [on\|off\|status]` | **OP 4** | Release Mixin class trees | `ON` | Restart server | Servers only: frees memory held by finished mixins. |

<a id="server-server"></a>
### Server — Server & engine

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server streamlineObjectHolderCleanup [on\|off\|status]` | **OP 4** | Streamlined holder cleanup | `ON` | Restart server | Tidies up after mod loading a little faster. |
| `/vha server parallelReloadPreparation [on\|off\|status]` | **OP 4** | Timed reload preparation | `OFF` | Immediate | Adds measuring to resource reloads. No speed-up today. |
| `/vha server skipRedundantRegistryValidation [on\|off\|status]` | **OP 4** | Skip some registry checks | `OFF` | Restart server | Experimental. Skips some startup checks and may miss problems. |
| `/vha server skipRegistryDump [on\|off\|status]` | **OP 4** | Skip registry dump | `OFF` | Restart server | Skips Forge's registry dump, which normally does nothing. |
| `/vha server parallelBlockStateInit [on\|off\|status]` | **OP 4** | Prepare block data in parallel | `OFF` | Restart server | Experimental. Prepares block state data on several threads. |
| `/vha server lazyBlockStateCache [on\|off\|status]` | **OP 4** | Lazy block data | `OFF` | Restart server | Experimental. Delays block data setup and may break modded blocks. |
| `/vha server indexImmutableModResources [on\|off\|status]` | **OP 4** | Index mod resource files | `ON` | Restart server | Keeps a quick index of the files inside mod jars. |
| `/vha server indexCraftTweakerRecipeRemovals [on\|off\|status]` | **OP 4** | Indexed recipe removals | `ON` | Restart server | Indexes supported CraftTweaker output removals. |
| `/vha server asyncChunkDiskReads [on\|off\|status]` | **OP 4** | Read chunks off the main thread | `ON` | Restart server | Reads chunks off-thread. Storage guards stay active on supported layouts. |
| `/vha server indexObjectHolderDispatch [on\|off\|status]` | **OP 4** | Faster registry hand-off to mods | `ON` | Restart server | Speeds up the step that tells mods their registries are ready. |
| `/vha server lazyBlockStatePropertyCodecs [on\|off\|status]` | **OP 4** | Lazy block save codecs | `ON` | Restart server | Dedicated servers: builds each block's save format when first needed. |
| `/vha server presizeBlockStateIdMap [on\|off\|status]` | **OP 4** | Pre-size the block id table | `ON` | Restart server | Shortens startup by sizing the block-state id table once. |
| `/vha server skipReturningPlayerSpawnSearch [on\|off\|status]` | **OP 4** | Skip unneeded spawn search | `ON` | Restart server | Skips a world-spawn search whose result is thrown away. |
| `/vha server optimizeChunkLighting [on\|off\|status]` | **OP 4** | Zero-leak chunk light unload fix | `ON` | Restart server | Fixes chunk-border lighting lag spikes without leaking light maps. |
| `/vha server optimizeWorldgen [on\|off\|status]` | **OP 4** | Faster worldgen & biomes | `ON` | Restart server | Speeds up biome lookup, climate sampling, and TerraBlender rules. |
| `/vha server hardenPacketAndNbtParsing [on\|off\|status]` | **OP 4** | Packet & NBT crash hardening | `ON` | Restart server | Blocks SNBT depth, translation bombs, and packet OOM bugs. |
| `/vha server indexCraftingRecipes [on\|off\|status]` | **OP 4** | Indexed crafting & smelting | `ON` | Restart server | Indexes crafting, smelting, and stonecutting recipes by item. |
| `/vha server optimizeServerTick [on\|off\|status]` | **OP 4** | Curated server tick speed-ups | `ON` | Restart server | Skips idle mob nav checks, enum clones, and empty brain parsing. |
| `/vha server optimizeStructureAndChunkGen [on\|off\|status]` | **OP 4** | Faster structures & chunk fill | `ON` | Restart server | Uses a BoxOctree for Jigsaw structures and fast chunk-fill writes. |
| `/vha server optimizeEntityAndNetwork [on\|off\|status]` | **OP 4** | Entity & network fast paths | `ON` | Restart server | Skips idle collisions, passenger streams, and packet VarInt allocs. |
| `/vha server fixVanillaGameplayBugs [on\|off\|status]` | **OP 4** | Fix vanilla gameplay bugs | `ON` | Restart server | Fixes cross-dim sync, dead targets, disconnect deadlock & 3 bugs. |
| `/vha server guardTickingCrashExceptions [on\|off\|status]` | **OP 4** | Quarantine ticking crashes | `OFF` | Restart server | Opt-in. Suspends crashing entities/blocks without deleting them. |

<a id="server-backports"></a>
### Server — Backports

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server forgeHandshakeBatching [on\|off\|status]` | **OP 4** | Batch Forge handshake | `ON` | Restart server | Speeds up the mod list exchange when you join a server. |
| `/vha server attributeSupplierDeduplication [on\|off\|status]` | **OP 4** | Share mob attribute data | `ON` | Restart server | Uses less memory by sharing identical mob attribute data. |
| `/vha server attachCapabilitiesDispatch [on\|off\|status]` | **OP 4** | Faster capability attach | `ON` | Restart server | Speeds up how Forge hands out capabilities to objects. |
| `/vha server compactModFileScanData [on\|off\|status]` | **OP 4** | Compact mod scan data | `ON` | Restart server | Uses less memory for the scan data Forge keeps about mods. |
| `/vha server forgeTagConcurrencyFixes [on\|off\|status]` | **OP 4** | Fix tag loading clashes | `ON` | Restart server | Fixes rare crashes when mods load tags at the same time. |
| `/vha server serverEventLoopFix [on\|off\|status]` | **OP 4** | Server idle wait fix | `ON` | Restart server | Stops the server main thread wasting time while it waits. |
| `/vha server overrideModernFixDynamicResources [on\|off\|status]` | **OP 4** | Use VHA instead of MF dynamic | `ON` | Restart server | Client only. Replaces ModernFix's dynamic resources with VHA's. |
| `/vha server responsiveModWorkQueue [on\|off\|status]` | **OP 4** | Quicker mod loading queue | `ON` | Restart server | Client only. Stops small waits while mods load. |
| `/vha server modernFixIntegratedWatchdogCorrection [on\|off\|status]` | **OP 4** | Fix singleplayer watchdog | `ON` | Restart server | Client only. Fixes false "server not responding" shutdowns. |
| `/vha server stateDefinitionConstruction [on\|off\|status]` | **OP 4** | Safer block state setup | `ON` | Restart server | Makes block state setup more forgiving and faster. |
| `/vha server compactPaletteValidation [on\|off\|status]` | **OP 4** | Safe compact block storage | `ON` | Restart server | Guards a memory-saving block storage trick against bad data. |
| `/vha server modernFixJeiSearchSnapshot [on\|off\|status]` | **OP 4** | Fix JEI search crash | `ON` | Restart server | Client only. Stops a JEI search glitch with ModernFix. |
| `/vha server modernFixNightConfigWatcherCorrection [on\|off\|status]` | **OP 4** | Fix config file watcher | `ON` | Restart server | Keeps ModernFix's config-reload delay from misbehaving. |
| `/vha server backgroundWorkerLimit [on\|off\|status]` | **OP 4** | Limit background workers | `ON` | Restart server | Client only; active only with `-Dvhaccelerator.limitBackgroundWorkers=true`. Caps threads to `max(1, processors - 3)`. |
| `/vha server compactEntityModels [on\|off\|status]` | **OP 4** | Compact mob models | `ON` | Restart server | Client only. Uses less memory for mob and entity models. |
| `/vha server worldgenMaterialRuleIteration [on\|off\|status]` | **OP 4** | Faster terrain material rules | `ON` | Restart server | Speeds up terrain generation with fewer short-lived objects. |
| `/vha server worldgenSurfaceRuleIteration [on\|off\|status]` | **OP 4** | Faster surface rules | `ON` | Restart server | Speeds up surface layer generation in new terrain. |
| `/vha server worldgenNoiseFunctionCache [on\|off\|status]` | **OP 4** | Faster terrain noise lookup | `ON` | Restart server | Speeds up a lookup used when generating terrain. |
| `/vha server worldgenBiomeSupplierReuse [on\|off\|status]` | **OP 4** | Reuse biome lookups | `ON` | Restart server | Avoids repeating biome lookups during terrain generation. |
| `/vha server worldgenDirectYConditions [on\|off\|status]` | **OP 4** | Faster height checks | `ON` | Restart server | Speeds up height checks used in terrain generation. |
| `/vha server worldgenDeferredClimateTree [on\|off\|status]` | **OP 4** | Fast climate data setup | `ON` | Restart server | Builds biome climate lookup trees eagerly with lower allocation. |
| `/vha server earlyStructureLocationRejection [on\|off\|status]` | **OP 4** | Faster structure finding | `ON` | Restart server | Rejects impossible structure spots earlier. |
| `/vha server compactObjectHolderThrowables [on\|off\|status]` | **OP 4** | Free registry debug data | `ON` | Restart server | Releases leftover debugging data from mod loading. |
| `/vha server removeRedundantObjectHolderCallbacks [on\|off\|status]` | **OP 4** | Redundant holder cleanup | `ON` | Restart server | Removes unneeded Forge callbacks after mods load. |
| `/vha server fasterLootLoading [on\|off\|status]` | **OP 4** | Faster loot table loading | `ON` | Restart server | Speeds up reading loot tables on load or reload. |
| `/vha server dynamicClientLanguages [on\|off\|status]` | **OP 4** | Compact language storage | `ON` | Restart server | Client only. Stores text translations in less memory. |
| `/vha server disableTelemetry [on\|off\|status]` | **OP 4** | Block Minecraft telemetry | `ON` | Restart server | Client only. Stops Minecraft sending usage telemetry. |
| `/vha server fasterIngredientTagLookups [on\|off\|status]` | **OP 4** | Faster ingredient tag lookups | `ON` | Restart server | Speeds up recipe ingredient tag checks. |
| `/vha server fasterIngredientExpansionCache [on\|off\|status]` | **OP 4** | Remember ingredient lists | `ON` | Restart server | Keeps expanded ingredient lists around, but can free them. |
| `/vha server ingredientItemValueDeduplication [on\|off\|status]` | **OP 4** | Share ingredient item data | `ON` | Restart server | Uses less memory by sharing identical ingredient data. |
| `/vha server mappedRegistryGrowth [on\|off\|status]` | **OP 4** | Faster registry growth | `ON` | Restart server | Speeds up registering many blocks and items. |
| `/vha server forgeRegistryLambdaElision [on\|off\|status]` | **OP 4** | Lighter registry lookups | `ON` | Restart server | Cuts temporary objects created by Forge registry lookups. |
| `/vha server forgeRegistryRegistrationAcceleration [on\|off\|status]` | **OP 4** | Faster Forge registration | `ON` | Restart server | Speeds up Forge registering items and blocks at startup. |
| `/vha server deduplicateResourceLocationNamespaces [on\|off\|status]` | **OP 4** | Share mod ID text | `ON` | Restart server | Keeps one copy of each mod ID text in memory. |
| `/vha server blockPropertyNameDeduplication [on\|off\|status]` | **OP 4** | Share block property names | `ON` | Restart server | Keeps one copy of each block property name. |
| `/vha server deduplicateWallShapes [on\|off\|status]` | **OP 4** | Share wall block shapes | `ON` | Restart server | Uses less memory for wall block shape data. |
| `/vha server potentialSpawnCopyOnWrite [on\|off\|status]` | **OP 4** | Lighter mob spawn lists | `ON` | Restart server | Cuts copying of mob spawn lists while the world runs. |
| `/vha server reduceTickingChunkAllocations [on\|off\|status]` | **OP 4** | Lighter chunk ticking | `ON` | Restart server | Cuts temporary objects made while chunks tick. |
| `/vha server resourceKeyInterning [on\|off\|status]` | **OP 4** | Lighter resource keys | `ON` | Restart server | Creates fewer duplicate resource keys. |
| `/vha server fasterIngredientEmptinessCheck [on\|off\|status]` | **OP 4** | Faster empty ingredient check | `ON` | Restart server | Checks whether an ingredient is empty without extra work. |
| `/vha server debugLevelSourceStateView [on\|off\|status]` | **OP 4** | Debug world block list | `ON` | Restart server | Avoids an extra copy when making a debug world. |
| `/vha server fastRegistryFreezeCheck [on\|off\|status]` | **OP 4** | Faster registry freeze check | `ON` | Restart server | Speeds up Forge's final registry check at startup. |
| `/vha server strongholdRingEarlyRejection [on\|off\|status]` | **OP 4** | Faster stronghold finding | `ON` | Restart server | Rejects impossible stronghold spots earlier. |
| `/vha server reloadBarrierRaceFix [on\|off\|status]` | **OP 4** | Server startup hang fix | `ON` | Restart server | Stops a rare hang while a server loads its data. |
| `/vha server registryWriteConcurrencyFix [on\|off\|status]` | **OP 4** | Mod registry crash fix | `ON` | Restart server | Stops a rare crash when mods add registries at the same time. |
| `/vha server eventBusWrapperCacheConcurrencyFix [on\|off\|status]` | **OP 4** | EventBus startup crash fix | `ON` | Restart server | Prevents a rare crash while mods register event listeners. |
| `/vha server fasterBiomeLookups [on\|off\|status]` | **OP 4** | Faster server biome lookups | `ON` | Restart server | Reads biomes straight from loaded chunks on the server. |
| `/vha server cacheArchitecturyEventInvokers [on\|off\|status]` | **OP 4** | Faster Architectury events | `ON` | Restart server | Caches Architectury event handles across listener calls. |
| `/vha server shareOshiSystemInfo [on\|off\|status]` | **OP 4** | Shared system info probe | `ON` | Restart server | Reuses one OSHI probe across startup and crash reports. |

<a id="server-diagnostics"></a>
### Server — Diagnostics

All server diagnostics toggles are available under OP-4 `/vha server <setting> [on|off|status]` below. On the server console or with OP 2+, legacy shorthands `/vha compare`, `/vha timers`, `/vha debug`, and `/vha jei_audit` (plus `/vha recipes dump` and OP-4 `/vha dump blockshape`) are also available.

| Command | Permission | Setting Name | Default | Timing | What it does |
| --- | :---: | --- | :---: | --- | --- |
| `/vha server compareMode [on\|off\|status]` | **OP 4** | Compare mode | `OFF` | Restart server | Turns off all VH Accelerator speed-ups for a fair comparison. |
| `/vha server timers [on\|off\|status]` | **OP 4** | Show timing messages | `OFF` | Immediate | Shows login and server-switch timings in chat and the log. |
| `/vha server debug [on\|off\|status]` | **OP 4** | Debug logging | `OFF` | Restart server | Writes detailed loading and connection diagnostics to the log. |
| `/vha server jeiRecipeAudit [on\|off\|status]` | **OP 4** | JEI recipe audit log | `OFF` | Immediate | Logs recipe IDs when the saved JEI index repairs a recipe. |
| `/vha server startupJfr [on\|off\|status]` | **OP 4** | Startup flight recording | `OFF` | Restart server | Dedicated servers: saves a Java Flight Recorder file of the launch. |
| `/vha server vaultGenTimers [on\|off\|status]` | **OP 4** | Vault gen timing logs | `OFF` | Immediate | Logs Vault generation timing breakdowns after each portal open. |
| `/vha server fastCompatFirstUseCheck [on\|off\|status]` | **OP 4** | Fast debug callback checks | `ON` | Immediate | Avoids repeated diagnostic lambda work on hot mixins in debug mode. |
