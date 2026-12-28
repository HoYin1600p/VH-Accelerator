# VH Accelerator 1.5.1

**Critical** storage data-integrity hotfix for Minecraft 1.18.2 Forge (clients & dedicated servers) fixing chunk save `ConcurrentModificationException` errors and truncated `.mca` chunk corruption (GitHub Issue #5).

**Fixed**

- **Pending-write chunk NBT race (always on):** Deep-copies chunk tags returned from `IOWorker.pendingWrites` on the IO-worker mailbox thread before background serialization starts, preventing concurrent modification by `ChunkStorage.upgradeChunkTag` or loaded entities/block entities (including silent key loss with Canary). Zero NBT copy overhead on normal disk reads.
- **Truncated chunk commits on failed saves (always on):** Prevents failed `NbtIo.write` calls inside `RegionFileStorage.write` from overwriting valid `.mca` chunks with partial buffers while still closing zlib streams cleanly to free native deflater memory. Original exceptions propagate unchanged.
- **Direct cancellation parity:** `PrefetchedChunkRead` now rethrows direct `CancellationException` unchanged to match vanilla.

**Notes**

- Both fixes remain active even with `asyncChunkDiskReads=false` or Compare Mode enabled (because vanilla 1.18.2 shares the underlying race).
- Existing truncated `.mca` chunks cannot be reconstructed automatically and must be restored from a backup.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.5.0.jar` with `VH-Accelerator-1.5.1.jar`, and keep only one version in your `mods` folder.

[Read the full 1.5.1 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.1)