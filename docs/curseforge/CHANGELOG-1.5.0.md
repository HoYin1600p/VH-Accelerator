# VH Accelerator 1.5.0

Performance, memory, and stability update for Minecraft 1.18.2 Forge (clients & dedicated servers) adding Waves 0–5 startup, JEI, fuel, worldgen, and leak-cleanup optimizations, surgical mod-overlap coordination, native yield gates for Vault Hunters `22.0.3-remastered.7297+` / `3.22.3.7297+`, and challenge-room unload hardening.

**Added**

- **Surgical mod-overlap coordination:** Coordinates individual overlapping mixins and exact options alongside MemoryLeakFix, Saturn, Canary, Fastload, Ksyxis, Krypton/Pluto, FastSuite, FastBench, FastFurnace, and Polymorph without disabling unrelated optimizations.
- **Startup, JEI, fuel, reload & registry optimizations:** Adds cached Iron Furnaces burn-time lookups, volatile config exclusion before fingerprint quiet-waits, per-mob active navigation tracking, 64 KB buffered GZIP persistent caches with early prewarm and recovery latch, render-thread sliced JEI tooltip indexing (JEI 9 & 10), compacted JEI/fuel caches, VHAPI singleplayer sync skip, Patchouli sliced reload, KubeJS JSON release, FontSet/mipmap pool routing, and `PackSelectionScreen` no-op guard.
- **Memory, worldgen & leak fixes:** Adds `VaultDimensionLeakCleaner`, `TagKeyWeakInternerMixin` (`MC-248621`), `DrownedNavigationLeakMixin` (`MC-202246`), `HugeScreenshotNativeImageMixin`, `FakePlayerAdvancementsCleanup` LRU cap, `ModStaticLeakCleaner`, `SharedBlockPosTable` in Vault template loaders, eager `ClimateRTreeBuilder`, `LockFreeStructureManagerMixin`, `SkipEnclosedWaterTicksMixin`, `IndexedRecipeTable` single-tag reads, and `PlayerAdvancementsVisibilityMixin`.
- **Opt-in JVM-flagged features (default off):** Power-user Wave 3–5 options including `DfuIdleBlaster`, `BoundedNbtStringDedup`, `MixinTreeReleaseHook`, `CraftingLastRecipeMixin`, `AsyncLogWrapper`, `SpawnChunkBypassMixin`, and `ConnectionFlushConsolidationMixin` (documented in `docs/CONFIGURATION.md`).

**Changed & Fixed**

- **Vault `22.0.3-remastered.7297+` / `3.22.3.7297+` yield gates:** Off-thread disconnect, challenge controller null-field, and Elite controller null-zone patches step aside on builds with native Vault fixes while `ChallengeData` null-key and challenge-unload guards stay active.
- **Challenge-room unload & shutdown hardening:** Adds standalone `ChallengeDataServerStartGuardMixin`, `ChallengeAnimationUnloadGuardMixin`, `RaidAnimationUnloadGuardMixin`, shutdown-safe world checks, and `ServerStoppedEvent` listener detach without deleting saved rooms.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.4.0.jar` with `VH-Accelerator-1.5.0.jar`, and keep only one version in your `mods` folder. No config reset is needed.

[Read the full 1.5.0 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.0)
