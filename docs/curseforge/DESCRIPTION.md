# VH Accelerator

**Spend less time waiting for a large Vault Hunters client or server to start,
and give your server back gigabytes of memory.**

VH Accelerator is a performance mod for Minecraft 1.18.2 Forge. On clients it
reduces launch and multiplayer-login work in large Vault Hunters Third Edition,
Remastered and Wolds Vaults packs. On dedicated servers it cuts startup time and
memory use. The same jar works on both, and each side works without the other.

**New in 1.5.4: Multipart selector predicate caching (client setting & command).**
1.5.4 adds a clean-room client-side cache for simple leaf multipart `Selector.getPredicate` rules (`optimizations.cacheMultipartSelectorPredicates`, default `true`, restart required, `/vha client cacheMultipartSelectorPredicates`, **Launch & loading** tab, bringing client toggles to 86) with a lazy single-slot fast path, identity-preserving `ConcurrentHashMap` overflow, and fail-closed ModernFix yielding (`mixin.perf.model_optimizations` and `mixin.perf.dynamic_resources`). Composite `AND`/`OR` and custom conditions/selectors bypass caching unchanged; server behavior is unchanged, and no unmeasured startup-time percentage is claimed. See the [1.5.4 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.4).

**Also in 1.5.3: Smaller download and cleaner diagnostic logs.**
1.5.3 removes the unused 4.03 MB (`40,383`-line) packaged `compatibility-inventory.json` resource (never read at runtime), shrinking the release jar by ~389 KB (11.6%) and omitting `"inventory"` from `VHA_COMPAT_DECISION` logs and startup reports (keeping `"contract"` as an object or `null`, with pure-ASM bytecode checks replacing inventory generation). No startup-time or memory-usage change is claimed from this cleanup. See the [1.5.3 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.3).

**Also in 1.5.2: Dedicated-server Lightspeed cache suppression, quiet settings-screen overlap notice, and hardened bootstrap checks.**
1.5.2 automatically suppresses Lightspeed's `GlobalCache.isEnabled`-guarded common caches on verified `1.18.2-1.1.0` dedicated-server builds (`compatibility.suppressLightspeedCaches = true`, `/vha server suppressLightspeedCaches`) when VH Accelerator or ModernFix owns resource-pack indexing, Compare Mode is off, and common optimizations are enabled. In paired server checks across two `/reload`s, `GlobalCache.CACHES` entries dropped from `17,628 -> 17,644` to `0 -> 0`, though live `FilePackResources` instances still rose `4 -> 8` to `4 -> 12` suppressed across test runs vs `8 -> 24` unsuppressed (closed packs are not fully released). Clients leave Lightspeed unchanged, and when Lightspeed is detected locally, the settings screen shows a quiet, expandable overlap card on the **General** and **Mod compatibility** tabs (no chat, toast, or title-screen popups). Removing Lightspeed is still recommended for full cleanup. See the [1.5.2 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.2).

**Also in 1.5.1 (Critical): Fixes chunk save `ConcurrentModificationException`s, truncated `.mca` chunk corruption (Issue #5), and `IOWorker.scanChunk` array aliasing.**
1.5.1 adds two storage data-integrity guards on supported Forge 40.3.x layouts that remain enabled independently of `asyncChunkDiskReads` and Compare Mode: mailbox-thread deep-copy isolation for `IOWorker.pendingWrites` reads (with zero NBT copy cost on `loadAsync` disk misses, `NbtIo` round-trip fallback on non-fatal `copy()` failures, and non-blocking `finally` writer-release deferral if both fail or on fatal JVM errors, plus primitive-array cloning on both pending and disk-backed `scanChunk` scans) and exact `RegionFile$ChunkBuffer`-scoped commit cancellation when `NbtIo.write` fails inside `RegionFileStorage.write` (still closing zlib streams to free native deflaters). Existing truncated chunks require backup recovery. See the [1.5.1 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.1).

**Also in 1.5.0: Startup, JEI, memory, fuel, worldgen & leak optimizations, surgical mod-overlap coordination, Vault 7297+ yield gates, and challenge-room unload hardening.**
1.5.0 adds a broad suite of client and server optimizations (buffered persistent caches with early manifest prewarm and recovery latch, cached Iron Furnaces burn times, render-thread sliced JEI tooltip indexing, volatile config exclusion, `ActiveNavigationIndex`, `SharedBlockPosTable` in Vault template loaders, eager `ClimateRTreeBuilder`, `IndexedRecipeTable` single-tag reads, `VaultDimensionLeakCleaner`, vanilla/mod static leak fixes, and optional JVM-flagged Wave 3–5 power-user features documented in `docs/CONFIGURATION.md`), surgical per-mixin mod-overlap coordination alongside MemoryLeakFix/Saturn/Canary/Fastload/Krypton/FastSuite, native yield gates for Vault `22.0.3-remastered.7297+` / `3.22.3.7297+`, and hardened challenge-room unload/shutdown/animation/hatch guards. See the [1.5.0 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.0).

**Also in 1.4.0: Native Vault Hunters-styled settings UI (no Cloth Config), Vault Options integration with update badges, persistent preflight cache, Forge-version Vault detection, and render-thread-safe JEI indexing.**
1.4.0 replaces Cloth Config with a built-in settings screen that follows Vault Hunters' live light/dark `GuiStyle` theme, adds a native **VH Accelerator** button inside Vault Hunters' **Options > Vault > Optimization Mods** (`the_vault 3.22.2+`) with colored `(Update)` / `(Critical Update)` badges and a clickable title-bar CurseForge link, caches startup compatibility preflight across launches (~14 ms warm vs ~140–233 ms cold), switches Vault upstream fix detection from `.class` scans to Forge mod-version metadata, and automatically keeps JEI search indexing on the render thread whenever Vault Hunters is installed so Vault tooltips never run off-thread. See the [1.4.0 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.4.0).

**Also in 1.3.4–1.3.5: Vault generation speedups, Vault 3.22.2 / Remastered 4.0.2 legacy spawner upgrade, Altar Conduit AE2 leak fix, dead-vault login rescue, Refined Storage & Quark fixes, and off-thread disconnect protection.**
1.3.4 adds a modular Vault Hunters vault-generation optimization suite (`optimizeVaultGeneration` + 12 granular sub-switches: lazy/streaming NBT loading, parallel room & jigsaw prefetch, multi-thread `Vault-Gen` pool sizing, packed section slicing, immediate placed-section eviction, direct `PalettedContainer` placement, fast state transforms & tile mapping, plus live `vaultGenTimers`), plugs Vault Integrations' Altar Conduit AE2 `Grid` memory leak (under `fixModMemoryLeaks`), adds dead-vault login rescue (`fixDeadVaultLoginRescue` — safe respawn/overworld placement, rescued vault-mount cleanup, and Adventure-mode restoration to server default), preserves Refined Storage unread/queued autocrafting tasks across restarts (`preserveRefinedStorageCraftingTasks`), stops unloaded Refined Storage networks/nodes from force-loading chunks while safely guarding foreign boundaries and scheduling late-load reconnects (`skipUnloadedRefinedStorageTicking`), prevents off-thread disconnect watchdog deadlocks (under `fixVanillaGameplayBugs`), sorts Quark module registration deterministically across JVMs (`sortQuarkModuleRegistration`), and fixes Saturn startup compatibility. Every new fix yields automatically to overlapping mods (`MasuCraftFixes`, `RSChunkFix`, active `VaultIntegrations` `StorageFix`, `Saturn`, and Vault builds with native `DeadVaults` or section eviction). See the [1.3.4 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.4).

**Also in 1.3.0–1.3.2: Vault challenge crash/freeze fixes, lighting, worldgen, tick, recipe, network & leak fixes plus full `/vha` commands.**
1.3.2 adds `fixVaultChallengeControllerNpe` to stop Vault Hunters challenge controllers from crashing servers with `NullPointerException` on missing UUIDs/curses/zones and upgrades `ChallengeData`'s manager map for concurrent Vault ticks ([1.3.2 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.2)).
1.3.1 fixes a critical `1.3.0` server crash loop on Vault/dimension unload with Forge `FakePlayer`s and adds `fixVaultChallengeUnloadHang` to prevent Vault Hunters challenge rooms from deadlocking the server on Vault unload/reboot ([1.3.1 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.1)).
1.3.0 adds a zero-leak chunk-border lighting lag fix (server + client), core Minecraft/Forge and
mod memory-leak fixes (Curios, Spark, PneumaticCraft, SophisticatedCore, Jade, AE2Things), bit-exact
worldgen, Jigsaw `BoxOctree`, direct chunk-fill, indexed crafting/smelting, server-tick, entity,
pure-Java Krypton networking, and Fast IP Ping speedups, packet/NBT crash-exploit hardening, five
curated vanilla 1.18.2 gameplay bug fixes (including `MC-124177` cross-dimension teleport sync),
an opt-in ticking crash quarantine guard (off by default), a hardened update notifier, and full
OP-4 `/vha server` and `/vha client` command toggles. In paired local dedicated-server + TCP client
A/B tests across Vault Hunters `3.22.1`, VH3 Remastered `4.0.1.1`, and Wold's Vaults `0.34.2`,
1.3.0 cut server cold boot by 19.5%–41.6%, client boot by 11.3%–48.9%, and TCP join by
15.7%–34.4% with zero crashes and automatic yielding to overlapping mods (Canary, ForgetMeChunk,
MemoryLeakFix, Neruina, FastSuite, Krypton, Starlight, etc.). See the
[1.3.0 release notes](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.0)
for full details.

**Also included since 1.2.0:** dedicated-server startup and memory optimizations (24%–32% faster
startup and 23%–39% less heap on large Vault packs), startup race fixes, Vault 22.0.x compatibility
handoffs, Xaero title-screen update suppression, and the operator-only **Server** tab (OP level 4).

It builds on guarded deferred model loading, lower menu memory use, faster warm
launches and world joins, and targeted fixes for JEI and model compatibility. It
has been exercised with Remastered, Asgard and Wolds Vaults 0.34.1 and 0.34.3.

It does not remove recipes, models, or gameplay content. Independent work is
prepared in parallel, deterministic results are cached behind strict
fingerprints, and completed data is published back to the game on the correct
thread. Dynamic models and other unsafe work stay on their normal path.

## What it improves on servers

- Dedicated-server startup time, through indexed registry and recipe-removal
  work (KubeJS, CraftTweaker, LootJS), parallel resource indexing and
  on-demand setup of data the server may never need.
- Server memory: Vault loot tables, Building Gadgets templates and WorldZones
  memberships are stored compactly, equal AE2Things disk strings are shared,
  and finished Mixin class data is compressed.
- Startup stability: guards against races between mods loading in parallel
  (registry writes, Forge holders, the EventBus listener cache) and a reload
  race that could hang startup.
- A **Server** settings tab for operators (permission level 4), checked by the
  server on every request.

## What it improves on clients

- Client startup, including model, blockstate, texture-atlas, and resource
  preparation.
- Multiplayer login and server/world transfers, including JEI search and
  recipe preparation.
- Repeated launches and connections through validated caches.
- Faster repeated JEI recipe preparation without trusting stale category or
  incomplete recipe-list results.
- Automatic targeted repair when a cached JEI recipe no longer matches the
  live category or output identity.
- Post-login responsiveness by keeping unfinished background work away from
  the first playable world frame.
- Testing and troubleshooting through a compact main-menu launch timer and
  optional login, transfer, post-login, and disconnect measurements.
- Main-menu update notices with occasional clickable CurseForge reminders.
- Critical update notices are shown by default. Players can opt into all
  update notices through the client config or `/vha updates all`.
- An immediate opt-out for update checks through the client config or
  `/vha updates off`.
- No Xaero's Minimap or World Map update notice blocking the title screen
  (Vault Hunters packs can't update Xaero). On by default; Xaero's own config
  file is not changed.
- In-world JEI recovery when a synchronized recipe or ingredient is missing
  only from JEI's visible lists.
- Large-pack model loading through guarded CTM, generated-model,
  voxel-shape, Vault loot, and optional FerriteCore improvements.
- Deferred baking for eligible plain models and validated warm graph skipping;
  custom and dynamic models retain their guarded loading path.
- Reduced menu memory from compact JEI indexes and version-gated model caches.

The mod includes targeted compatibility for Vault Hunters, Wolds Vaults, JEI, JEITweaker,
CraftTweaker, JER, Powah, Thermal, Iron Furnaces, Industrial Foregoing, Xaero's
maps, Sophisticated Storage, Every Compat, and ModernFix. Optional integrations
activate only when the matching mod and supported class layout are present.

## Improvements since 1.0.0

- Expanded the universal jar to newer official and Remastered Vault versions,
  both supported JEI generations, and Wolds Vaults 0.32.2, 0.33.0 and 0.34.1.
- Hardened dynamic model and texture handling for Vault gear, Sophisticated
  Storage placeholders, Vault workstations, Curios, Comforts, and generated
  Every Compat content.
- Added `/vha reload_jei` so players can rebuild JEI from the currently
  synchronized recipes and tags without disconnecting.
- Corrected persistent JEI recipe caching so late recipe batches cannot hide
  normal crafting-table recipes, while keeping the warm-login speedup.
- Added live category and output checks that repair only affected cached JEI
  recipes, including transient Sophisticated Storage wood identities.
- Added an off-by-default JEI recipe audit command for troubleshooting cache
  repairs without enabling all debug profiling.
- Hardened early startup mixins against unusual class-loading order and added
  build checks that prevent the same startup failure class from returning.
- Reduced repeated CTM, model-registry, voxel-shape, asset-fingerprint, and
  recipe preparation work in large packs.
- Reduced speculative client data-migration warm-up, accelerated Vault's
  tiered-loot setup, and added safe learned table sizing when FerriteCore is
  installed.
- Reduced repeated Forge registry, resource-pack, language, ingredient,
  world-generation, server biome-lookup, Architectury event-dispatch, OSHI
  system-info, and allocation work through guarded ModernFix-derived backports.
- Hardened KubeJS and CraftTweaker parallel recipe handling and JEI hiding for
  custom script predicates, map-backed filters, and null-ID recipes.
- Automatically yields Vault event, loot-rarity, cascade-modifier, and empty
  `ItemStack` hooks when newer Vault 22.0.x builds ship those fixes themselves.
- Lowered normal-play diagnostic overhead by omitting diagnostic-only mixins
  when debug mode is disabled at startup.
- Corrected unsafe Target Dummy dispenser registration for the supported
  `1.18-1.5.2` build without affecting packs where that mod is absent.

## Compatibility

- **Minecraft:** 1.18.2
- **Mod loader:** Forge 40.3.11 or newer in the Forge 40.x line
- **Environment:** Clients and dedicated servers; pack-specific checks and limits in the 1.2.0 release notes
- **Vault Hunters:** Official `3.21.5.6882`, `3.21.6.6884`, `3.22.0.7210`, `3.22.1.7227`, `3.22.2.7276`, and `3.22.3.7286`;
  Remastered `20.0.3-remastered`, `.6872`, `.6883`, `22.0.0-remastered.7209`,
  `22.0.1-remastered.7226`, `22.0.1-remastered.7237`, `22.0.1-remastered.7271`, `22.0.2-remastered.7275`, and `22.0.3-remastered.7285`; Wold's Vaults 0.32.2 (`3.21.5.6573`), 0.33.0,
  0.34.1, 0.34.2 and 0.34.3 (`3.21.6.6884`);
  custom MVP `3.21.62`, Asgard `3.21.62`, and `3.21.77`
- **JEI:** 9.7.2.1001, 10.2.1.1006, and 10.2.1.1009

The Vault and JEI versions above are tested compatibility baselines, not hard
dependencies. One VH Accelerator jar contains guarded support for both JEI
generations and all listed Vault layouts. Where a newer Vault build already
includes one of VH Accelerator's fixes itself, VH Accelerator leaves that fix
to Vault on that build and keeps it for older ones.

VH Accelerator supports **clients and dedicated servers**. Dedicated-server
checks cover startup, heap, recipe reload equality and selected save/restart
paths in the tested packs; no general loaded-server TPS gain is claimed.
Clients can use it without installing it on the remote server, and servers
can use it without players installing it.

If you run Wolds Vaults, update Wolds to a release with its own Rampage fix;
VH Accelerator's old workaround for it was removed in 1.2.0.

## Installation

1. Stop Minecraft.
2. Disable or remove older VH Accelerator jars.
3. Remove or disable **LaunchFaster**, **Lightspeed**, and **VHClientOptimize**.
   On clients, Lightspeed duplicates resource/model caches and saves `.ser`
   files that can serve stale results (VH Accelerator leaves it unchanged on
   clients and shows a quiet expandable notice on the **General** and
   **Mod compatibility** settings tabs). On dedicated servers, when VH
   Accelerator or ModernFix owns resource-pack indexing, Compare Mode is off,
   and `optimizations.enableCommonOptimizations` is enabled, VH Accelerator
   suppresses guarded Lightspeed common caches on verified `1.18.2-1.1.0` builds
   (`compatibility.suppressLightspeedCaches = true`) to reduce closed-datapack
   retention across reloads; removing the jar is still recommended for full
   cleanup.
4. Put `VH-Accelerator-<version>.jar` (for example, `VH-Accelerator-1.5.4.jar`) in the instance's or server's `mods` folder.
5. Launch once to create the configuration and cold caches.
6. Use later launches and connections when judging warm-cache performance.

ModernFix is optional. If it is installed, VH Accelerator detects overlapping
features and selects one owner. Its guarded model pipeline can take ownership
of ModernFix dynamic resources when that option is enabled.

## Settings screen

Every VH Accelerator setting can be changed in game through the built-in Vault Hunters-themed
settings screen (no Cloth Config required). Open it from Forge's **Mods** list (**Config** button),
from Vault Hunters' **Options > Vault > Optimization Mods** tab (on `the_vault 3.22.2+`, with a
colored `(Update)` / `(Critical Update)` badge beside the button when an update is available), or by
binding **Open VH Accelerator settings** in Options > Controls (unbound by default). The screen
dynamically matches Vault Hunters' live light/dark `GuiStyle` theme, includes a clickable title-bar
update badge linking to CurseForge, and groups settings into tabs with live cross-tab search,
plain-English explanations, and a `(restart)` badge on the ones that need a restart.

Server operators with permission level 4 also get a **Server** tab that reads and changes the
connected server's settings. The server checks the player's permission and every value on each
request, and logs each change. Other players do not see server controls. Servers and clients
without the matching VHA version still connect normally; the tab then explains that server
settings are not available.

## Timers and commands

The compact main-menu launch timer remains visible by default. Routine chat
timers and detailed debug profiling are disabled by default.

| Command | Purpose |
| --- | --- |
| `/vha` | Show Compare Mode, timer, debug, JEI audit, and update-check status. |
| `/vha compare on` | Disable all optimizations while keeping selected measurement tools active. Restart before comparing times. |
| `/vha compare off` | Restore configured optimizations. Restart before measuring launch time. |
| `/vha timers on` | Show routine chat timers and timing logs. |
| `/vha timers off` | Hide routine chat timers and timing logs. |
| `/vha debug on` | Enable detailed diagnostic profiling. |
| `/vha debug off` | Stop new detailed diagnostic profiling. |
| `/vha jei_audit on` | Log each JEI recipe plan automatically repaired during the next login. |
| `/vha jei_audit off` | Stop targeted JEI recipe repair logging. |
| `/vha updates on` | Enable GitHub update checks and notices. |
| `/vha updates off` | Cancel update checks and hide update notices. |
| `/vha updates critical` | Show only critical updates. This is the default. |
| `/vha updates all` | Show both normal and critical updates. |
| `/vha reload_jei` | Rebuild JEI from the recipes and tags already synchronized to the client. |
| `/vha client <setting> [on\|off\|status]` | Inspect or toggle any of the 86 boolean client settings locally (plus `/vha client list`). |
| `/vha server <setting> [on\|off\|status]` | **OP level 4.** Inspect or toggle any of the 120 server/common settings (plus `/vha server list`). |

Each setting also accepts `status`, and `/vha compare`, `/vha timers`,
`/vha debug`, `/vha jei_audit`, or `/vha updates` reports that setting without
changing it. See the complete categorized
[Commands reference](https://github.com/HoYin1600p/VH-Accelerator/blob/master/docs/COMMANDS.md)
for every client and server command.

These are client commands in multiplayer and do not require the mod on the
remote server. Server operators can also run `/vha dump blockshape` to export
block-shape diagnostics. `/vha reload_jei` requires an active world or server connection
and may pause the client briefly while JEI rebuilds.

## First-run expectations

The first launch or first connection after a relevant mod, resource-pack,
configuration, registry, recipe, or server change may be slower because VH
Accelerator must validate or rebuild affected caches. Invalid cache data is
never trusted; the original loading path is used and the cache is replaced.

For a useful comparison, run at least three warm launches or connections and
compare the median. Login time also includes network delay and server tick
load.

## Credits and source

VH Accelerator was independently implemented by
[HoYin1600p](https://github.com/HoYin1600p). Early discovery was inspired by
LaunchFaster by [DogV2](https://github.com/DogV2) and
[VHClientOptimize](https://github.com/JustAHuman-xD/VHClientOptimize) by
JustAHuman.

Just Enough Threads, Lightspeed, ModernFix, DashLoader, newer Minecraft model
pipelines, BuildScape, Loading Profiler, FerriteCore, ImmediatelyFast, C2ME,
Krypton, Fastload, Ksyxis, Forge, Mixin, JEI, and compatibility-target projects
also informed research and testing. The
[complete credits](https://github.com/HoYin1600p/VH-Accelerator/blob/master/CREDITS.md)
explain each influence.

- [Source code and issue tracker](https://github.com/HoYin1600p/VH-Accelerator)
- [Full installation guide](https://github.com/HoYin1600p/VH-Accelerator/blob/master/docs/INSTALLATION.md)
- [Configuration reference](https://github.com/HoYin1600p/VH-Accelerator/blob/master/docs/CONFIGURATION.md)
- License: LGPL-3.0-or-later for post-1.0.13 development. Releases through
  1.0.13 retain their originally published MIT terms.

No third-party mod jar is bundled. ModernFix-derived backports retain their
required license, copyright, source, and commit references in the public
repository. Minecraft is a trademark of Microsoft. Vault Hunters belongs to
its respective authors. This independent project is not affiliated with
Mojang, Microsoft, Forge, Iskallia, JEI, or the credited projects.

The project icon is original AI-assisted branding and is not an in-game
screenshot or a modified official Vault Hunters logo.
