# VH Accelerator 1.5.4

Normal release for Minecraft 1.18.2 Forge (clients & dedicated servers) adding a clean-room client-side cache for simple multipart blockstate rules. Server behavior is unchanged, and no unmeasured startup-time percentages are claimed.

**Added**

- **Multipart selector predicate cache (`cacheMultipartSelectorPredicates`, default `true`, restart required):** Reuses simple leaf multipart blockstate rules (`TRUE`, `FALSE`, and exact `KeyValueCondition`) during model setup and baking, using a lazy single-slot fast path with an identity-preserving `ConcurrentHashMap` overflow. VHA leaves composite `AND`/`OR` rules and custom conditions and selectors uncached.
- **Settings & command:** Added under **Launch & loading** and `/vha client cacheMultipartSelectorPredicates [on|off|status]` (86 boolean client toggles total). Inactive in Compare Mode and when client optimizations are disabled.
- **ModernFix & Lightspeed compatibility:** Yields to ModernFix unless both `mixin.perf.model_optimizations` and `mixin.perf.dynamic_resources` are explicitly present and disabled. If Lightspeed is still installed, a pre-populated Lightspeed `HEAD` hit may answer before VHA's `RETURN` hook, and Lightspeed still allocates its own map.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.5.3.jar` with `VH-Accelerator-1.5.4.jar`, and keep only one version in your `mods` folder. No manual config changes are required.

[Read the full 1.5.4 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.4)
