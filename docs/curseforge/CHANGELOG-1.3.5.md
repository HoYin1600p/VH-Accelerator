# VH Accelerator 1.3.5

Critical compatibility hotfix for Minecraft 1.18.2 Forge (clients & dedicated servers) fixing legacy vault spawners turning into `the_vault:error_block` on **Vault Hunters 3.22.2** (`3.22.2.7276`) and **Vault Hunters Remastered 4.0.2** (`22.0.2-remastered.7275`), while remaining fully backward-compatible with older Vault Hunters builds.

**Fixed**

- **Vault Hunters `3.22.2` / `Remastered 4.0.2` legacy spawner upgrade (`optimizeVaultTemplateLoading`, `optimizeVaultStreamingNbtLoad`):** Vault builds from `7271+` removed `ispawner` and added `LegacySpawnerTiles.upgrade(PartialTile)` to migrate legacy `ispawner:spawner` template entries to `the_vault:vault_spawner`. VHA `1.3.5` invokes `LegacySpawnerTiles.upgrade` in both the fast and streaming template loaders (with a zero-overhead palette pre-filter and fail-closed fallback), preventing missing `ispawner:spawner` error blocks inside vaults while keeping full compatibility with pre-`7271` Vault builds (`3.21.5`–`3.22.1`, Remastered `20.0.3`–`22.0.1`, Wold's, and `3.21.77`).
- **Expanded template-loader bytecode preflight:** `VaultGenLayouts` now fingerprints `StructureTemplate.loadPalette`, `LegacySpawnerTiles.upgrade`, `PartialTile.fromPaletteNBT`, and `PartialTile.deserializeNBT` so any future layout drift fails closed safely to stock template loading.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.3.4.jar` with `VH-Accelerator-1.3.5.jar`, and keep only one version in your `mods` folder. On multiplayer servers running Vault Hunters `3.22.2` or Remastered `4.0.2`, make sure the server jar is updated.

[Read the full 1.3.5 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.5)
