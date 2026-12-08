# VH Accelerator 1.3.4

Performance and stability release for Minecraft 1.18.2 Forge (clients & dedicated servers) adding the Vault Hunters vault-generation optimization suite, Vault Integrations Altar Conduit AE2 leak fix, dead-vault login rescue, Refined Storage unloaded-chunk and autocrafting preservation fixes, off-thread disconnect deadlock protection, and Quark deterministic module ordering.

**Added**

- **Vault Hunters Vault-Generation Optimization Suite (`compatibility.optimizeVaultGeneration` + 12 sub-switches):** Speeds up Vault portal generation with lazy/streaming NBT template loading, parallel room and jigsaw child prefetch, multi-threaded `Vault-Gen` worker sizing, packed-long section slicing, immediate placed-section memory eviction, direct `PalettedContainer` section/bedrock placement, fast state transforms and tile mapping, and optional live `diagnostics.vaultGenTimers` summaries.
- **Vault Integrations Altar Conduit AE2 `Grid` leak fix (under `compatibility.fixModMemoryLeaks`):** Stops Altar Conduits from leaking AE2 `Grid` nodes on Refined Storage disconnect and chunk unload.
- **Dead-Vault Login Rescue (`compatibility.fixDeadVaultLoginRescue`):** Safely returns players logging into ended, deleted, or missing Vault dimensions to their valid non-vault bed/anchor or overworld spawn, cleans up rescued vault mounts, restores Adventure mode to the server default game mode, and sends a chat notice. Yields to **MasuCraftFixes** and Vault builds with native `DeadVaults` rescue.
- **Refined Storage fixes (`preserveRefinedStorageCraftingTasks`, `skipUnloadedRefinedStorageTicking`):** Preserves unread and queued autocrafting tasks across restarts/unloaded saves, prevents unloaded RS networks/nodes from force-loading chunks, guards foreign unloaded-network boundaries without merging or dropping blocks, and schedules debounced late-load reconnects. Yields automatically to **MasuCraftFixes**, **RSChunkFix**, and active **VaultIntegrations** `StorageFix`.
- **Off-thread disconnect deadlock fix (under `optimizations.fixVanillaGameplayBugs`):** Prevents server watchdog deadlocks when `disconnect()` runs off the main server thread (for example, from Vault worker threads). Yields to **MasuCraftFixes**.
- **Quark deterministic module ordering (`compatibility.sortQuarkModuleRegistration`):** Sorts Quark modules alphabetically before registration for consistent client/server registries across JVMs. Yields to **MasuCraftFixes**.

**Fixed & Hardened**

- **Saturn & Vault `22.0.1+` compatibility:** Yields `TextureUtilBufferLeakMixin` to **Saturn**, marks `SmeltingJeiRecipesMixin` optional for newer Vault builds, isolates Vault compatibility preflight groups, and expands `/vha server` to `119` settings.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.3.2.jar` with `VH-Accelerator-1.3.4.jar`, and keep only one version in your `mods` folder.

[Read the full 1.3.4 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.4)
