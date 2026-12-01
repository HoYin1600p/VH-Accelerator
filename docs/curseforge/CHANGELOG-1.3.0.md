# VH Accelerator 1.3.0

Major engine, stability, memory-leak, and command update for Minecraft 1.18.2 Forge clients and dedicated servers. The same universal jar works on both sides, existing settings carry over, and every new optimization automatically steps aside if you run an overlapping standalone mod.

**Lighting, memory-leak & exploit fixes**

- **Zero-leak chunk-border lighting fix** (`optimizeChunkLighting`, client + server): fixes chunk-border light-unload lag spikes without leaking light maps (yields to Starlight, Phosphor, Radon, Alfheim, and ForgetMeChunk).
- **Core Minecraft/Forge & mod leak fixes** (`fixVanillaAndForgeMemoryLeaks`, `fixModMemoryLeaks`): plugs `EntityTickList`, `FakePlayer` advancements, mob `Brain` (`MC-260605`), client crosshair target, off-heap `TextureUtil` (`MC-226729`), Curios, Spark, PneumaticCraft, SophisticatedCore, Jade, and AE2Things allocation leaks.
- **Packet & NBT crash hardening** (`hardenPacketAndNbtParsing`): caps SNBT depth, neutralizes exponential `TranslatableComponent` chat bombs (`MC-251042`), and guards `FriendlyByteBuf` decoders against bad lengths.
- **Five curated vanilla 1.18.2 bug fixes** (`fixVanillaGameplayBugs`): cross-dimension teleport sync (`MC-124177`), spectator sleep wake (`MC-119417`), dead pufferfish sting (`MC-155509`), dead mob targets (`MC-183990`), and fishing-rod pull attribution (`MC-100991`).
- **Opt-in ticking crash quarantine** (`guardTickingCrashExceptions`, default **off**): manually opt-in emergency guard that logs and suspends crashing non-player entities/block entities without deleting blocks or inventories (yields to Neruina).

**Worldgen, server tick, recipe & network speedups**

- **Worldgen & structure/chunkgen** (`optimizeWorldgen`, `optimizeStructureAndChunkGen`): flat `Climate.RTree`, column climate caching, `NoiseChunk` memoization, lazy TerraBlender rules, Jigsaw `BoxOctree`, and direct `PalettedContainer` chunk fills.
- **Indexed crafting, smelting & stonecutting** (`indexCraftingRecipes`): item-indexed recipe lookup (99%+ candidate skips) preserving exact vanilla match order (yields to FastSuite).
- **Server tick, entity & networking** (`optimizeServerTick`, `optimizeEntityAndNetwork`, `fastIpPing`): active-only mob navigation updates, enum-clone elision, empty brain fast paths, zero-velocity collision short-circuit, non-vehicle tracking range fast path, pure-Java Krypton `VarInt`/`Varint21` codecs, and reverse-DNS-free Fast IP Ping with a scaling server pinger pool.

**Commands, updater & verification**

- **Full command toggles & guide:** Added OP-4 `/vha server <setting> [on|off|status]` (98 server settings), client `/vha client <setting> [on|off|status]` (85 client toggles), and a categorized [Commands reference](https://github.com/HoYin1600p/VH-Accelerator/blob/v1.3.0/docs/COMMANDS.md).
- **Hardened update notifier:** Shared `HttpClient`, bounded streaming reads, retry schedule, notice sanitizing, and client-thread chat reminders.
- **Paired client + dedicated-server A/B verified** across **Vault Hunters 3.22.1**, **VH3 Remastered 4.0.1.1**, and **Wold's Vaults 0.34.2** (`-19.5%` to `-41.6%` faster server cold boot, `-11.3%` to `-48.9%` faster client boot, `-15.7%` to `-34.4%` faster TCP join, zero crashes, zero mixin errors).

**Upgrade**

Stop Minecraft / your server, replace the older `VH-Accelerator-*.jar` with `VH-Accelerator-1.3.0.jar`, and keep only one version in your `mods` folder.

[Read the detailed changelog and version diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.0)
