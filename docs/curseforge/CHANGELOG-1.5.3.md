# VH Accelerator 1.5.3

Normal maintenance release for Minecraft 1.18.2 Forge (clients & dedicated servers) making the mod download smaller and cleaning up diagnostic logs.

**Changed**

- **Smaller jar (~389 KB, 11.6% smaller):** Removed an unused 4.03 MB (`40,383`-line) packaged `compatibility-inventory.json` file that was never read at runtime. No startup-time or memory-usage change is claimed from this cleanup.
- **Cleaner diagnostic records:** `VHA_COMPAT_DECISION` logs and startup report JSON (schema version 1) omit `"inventory"`, keep `"contract"` present (object or `null`), and point `runtimeSettingEvidence.dependencies` at runtime configuration guards instead of static inventory accessors.
- **Replaced with bytecode integrity checks:** Compatibility group targets and helper-class closure are now checked directly with a pure-ASM test (`CompatGroupBytecodeIntegrityTest`), plus a build guard ensuring the removed resource and class stay out of the release jar.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.5.2.jar` with `VH-Accelerator-1.5.3.jar`, and keep only one version in your `mods` folder. No config changes are required.

[Read the full 1.5.3 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.3)
