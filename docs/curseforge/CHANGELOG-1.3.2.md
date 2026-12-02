# VH Accelerator 1.3.2

Server and singleplayer stability update for Minecraft 1.18.2 Forge fixing Vault Hunters challenge controller `NullPointerException` server crashes with zero gameplay changes.

**Fixed**

- **Vault Hunters challenge controller null-UUID & null-field server crashes (`compatibility.fixVaultChallengeControllerNpe`, default `true`, live toggle):** Fixes the server crash where an uninitialized Vault challenge controller (for example, `XMarkControllerBlockEntity` promoted from a `DUMMY` `ProtoChunk` block entity without `load(CompoundTag)`) ticks with `uuid == null` and throws `NullPointerException` inside `ChallengeData.contains(null)` on Vault `3.22.0+` / `3.22.1` / `22.0.0-rem+`. Also prevents `saveAdditional` NPEs on `curses == null`, guards `EliteControllerBlockEntity.createManager()` on `zone == null`, guards `ChallengeData` lookups and mutations against `null` UUID keys, and upgrades `ChallengeData.managers` from `HashMap` to `ConcurrentHashMap` on Vault `3.21.x` / `20.0.3-rem` so parallel Vault ticks cannot race. Toggleable live via OP-4 **Server** settings and `/vha server fixVaultChallengeControllerNpe [on|off|status]`.
- **Fail-soft Vault challenge Mixin hardening:** Replaced hard `@Shadow` lookups for `ChallengeManager.unregisterZone` and `ChallengeControllerBlockEntity.curses` with cached reflective lookups so older or custom Vault jars step aside cleanly instead of crashing at startup.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.3.1.jar` with `VH-Accelerator-1.3.2.jar`, and keep only one version in your `mods` folder.

[Read the full 1.3.2 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.2)
