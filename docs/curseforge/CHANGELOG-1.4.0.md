# VH Accelerator 1.4.0

Critical update for Minecraft 1.18.2 Forge (clients & dedicated servers) adding a native Vault Hunters-styled settings UI (no Cloth Config required), Vault Options integration with update badges, a persistent compatibility preflight cache, Forge-version Vault detection, and render-thread-safe JEI search indexing with Vault Hunters.

**Fixed**

- **Render-thread-safe JEI search indexing with Vault Hunters:** Vault Hunters tooltips (gear rolls, compare overlays, shift/alt tooltips, and `ItemTooltipEvent` hooks) require the client render thread. Whenever `the_vault` is installed, VHA now automatically keeps off-thread JEI search indexing and parallel JEI prefix population disabled regardless of older config files, while keeping all other JEI caches, validation, and sorting speedups active.
- **Forge mod-version Vault detection:** Replaced `.class` bytecode scans for Vault upstream fix detection with Forge mod-metadata version checks across both `1.18.2-22.0.x-remastered.<build>` and `1.18.2-3.22.x.<build>` tracks (plus older builds and `bblib`-backed forks).

**Added**

- **Native Vault Hunters-styled settings screen (Cloth Config removed):** Built-in settings screen that follows Vault Hunters' live light/dark `GuiStyle` theme with live search, per-row reset, Forge **Mods > Config** access, a native button inside **Options > Vault > Optimization Mods** (`the_vault 3.22.2+`) with a colored `(Update)` / `(Critical Update)` indicator, and a clickable update badge in the title bar linking to CurseForge.
- **Persistent compatibility preflight cache:** Caches verified startup compatibility checks by mod-JAR fingerprint, reducing warm client preflight from ~140–233 ms down to ~13–14 ms.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.3.5.jar` with `VH-Accelerator-1.4.0.jar`, and keep only one version in your `mods` folder. Cloth Config is no longer required.

[Read the full 1.4.0 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.4.0)
