# VH Accelerator 1.3.1 (Critical Hotfix)

Critical server stability hotfix for Minecraft 1.18.2 Forge dedicated servers and singleplayer worlds running `1.3.0`. Everyone on `1.3.0` should update immediately.

**Fixed**

- **Server crash loop on Vault / world unload with Forge `FakePlayer` (`fixVanillaAndForgeMemoryLeaks`):** Fixed a `NullPointerException: packetListener` in `FakePlayerAdvancementsCleanup` triggered during `WorldEvent.Unload` / `VirtualWorlds.tickDeletions` whenever Forge's static `FakePlayerNetHandler.DUMMY_CONNECTION` pointed to a `FakePlayer` in an unloading Vault or dimension. VHA now installs a stateless non-null no-op `PacketListener` sentinel instead of passing `null` to `Connection.setListener(...)`, keeps `FakePlayerNetHandler.player` intact during unload, and guards dummy-connection cleanup defensively.
- **Vault Hunters challenge-room unload & reboot server freeze (`compatibility.fixVaultChallengeUnloadHang`, default `true`, live toggle):** Prevents Vault Hunters challenge rooms (Elite, Raid, Temple, Wild West, X-Mark, Dragon, Protect Villager, Memory, Horde Rush) from ticking against an unloaded, deleting, or closed `VirtualWorld` — which otherwise stalls `ServerChunkCache.getChunk` in `managedBlock` until watchdog kills the server (and can loop on reboot if orphaned managers remain in `the_vault_Challenges.dat`). Purges orphaned managers on boot, detaches active managers on live Vault teardown before `VirtualWorld.close()` (without affecting normal server stop or singleplayer save-and-quit), refuses attachment to inactive/deleting worlds, and guards `ChallengeManager` ticks. Toggleable live in the OP-4 **Server** settings tab and `/vha server fixVaultChallengeUnloadHang [on|off|status]`.
- **`Varint21` packet-framing compatibility (`optimizeEntityAndNetwork`):** Frame encoder/decoder mixins now automatically yield to packet-size mods (`packetfixer`, `xlpackets`, `connectivity`, `biggerpacketsplease`, `packetsizedoubler`, `randompatches`) so raised packet limits keep working.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.3.0.jar` with `VH-Accelerator-1.3.1.jar`, and keep only one version in your `mods` folder. If you set `fixVanillaAndForgeMemoryLeaks = false` as a temporary workaround on `1.3.0`, you can turn it back on after updating.

[Read the full 1.3.1 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.3.1)
