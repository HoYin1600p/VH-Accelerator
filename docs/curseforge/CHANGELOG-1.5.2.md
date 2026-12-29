# VH Accelerator 1.5.2

Normal compatibility and quality-of-life release for Minecraft 1.18.2 Forge (clients & dedicated servers) adding dedicated-server Lightspeed cache suppression, a quiet settings-screen overlap notice, typed bootstrap validation, and updated docs.

**Added**

- **Dedicated-server Lightspeed cache suppression (`compatibility.suppressLightspeedCaches = true`, `/vha server suppressLightspeedCaches`, restart required):** On dedicated servers with the verified Lightspeed `1.18.2-1.1.0` build (`lightspeed-1.18.2-1.0.5.jar` SHA-256), when VH Accelerator or ModernFix owns resource-pack indexing, Compare Mode is off, and common optimizations are enabled, sets `GlobalCache.isEnabled` to `false` during early bootstrap to disable Lightspeed's guarded common caches. In paired checks across two `/reload`s, `GlobalCache.CACHES` entries dropped from `17,628 -> 17,644` to `0 -> 0`; however, live `FilePackResources` instances still rose `4 -> 8` to `4 -> 12` suppressed across test runs vs `8 -> 24` unsuppressed, so closed packs are not fully released. Brings the OP-4 server setting catalog to `120` settings.
- **Quiet Lightspeed overlap notice card:** When Lightspeed is detected locally, the settings screen displays a compact, expandable Vault-themed notice at the top of the **General** and **Mod compatibility** tabs (no chat, toast, or title-screen popups).

**Changed**

- **Fail-closed bootstrap verification:** Tightened per-key boolean type validation in bootstrap config capture (with legacy common-config fallback when migration has not copied the file), separated Lightspeed presence checks from dedicated-server archive SHA-256 authorization, rejected nested archives and malformed `union:` suffixes in `CodeSource` origin checks, required a verified archive path before reflection, and sanitized failure reporting.
- **Documentation cleanup:** Updated installation, command, configuration, and CurseForge docs with current version examples, `120` server toggles, and qualified Lightspeed guidance.

**Notes**

- VH Accelerator leaves Lightspeed unchanged on clients. Removing the Lightspeed jar is still recommended on both clients and servers for full cleanup (client `.ser` caches, woven fields, and unguarded instance map allocations).

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.5.1.jar` with `VH-Accelerator-1.5.2.jar`, and keep only one version in your `mods` folder.

[Read the full 1.5.2 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.2)
