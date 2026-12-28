# VH Accelerator 1.5.1

**Critical** storage data-integrity hotfix for Minecraft 1.18.2 Forge (clients & dedicated servers) fixing chunk save `ConcurrentModificationException` errors and truncated `.mca` chunk corruption (GitHub Issue #5).

**Fixed**

- **Pending-write chunk NBT & scan isolation (on supported Forge 40.3.x layouts):** Deep-copies chunk tags returned from `IOWorker.pendingWrites` on the IO-worker mailbox thread before background serialization starts, preventing concurrent modification by `ChunkStorage.upgradeChunkTag` or loaded entities/block entities (including silent key loss with Canary), and clones mutable arrays exposed through `IOWorker.scanChunk`. Zero NBT copy overhead on normal disk reads; falls back to an in-memory NBT round-trip if `copy()` fails (or non-blocking deferral until the queued write completes if both fail).
- **Truncated chunk commits on failed saves (on supported Forge 40.3.x layouts):** Prevents failed `NbtIo.write` calls inside `RegionFileStorage.write` from overwriting valid `.mca` chunks with partial buffers, scoped to the exact aborted `(RegionFile, ChunkPos)` pair, while still closing zlib streams cleanly to free native deflater memory. Original exceptions propagate unchanged.
- **Direct cancellation parity:** `PrefetchedChunkRead` now rethrows direct `CancellationException` unchanged to match vanilla.

**Notes**

- Both guards stay enabled independently of `asyncChunkDiskReads` and Compare Mode on supported Forge 40.3.x layouts (if `IOWorker` preflight fails, `asyncChunkDiskReads` prefetching is also skipped for that run).
- Existing truncated `.mca` chunks cannot be reconstructed automatically and must be restored from a backup.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.5.0.jar` with `VH-Accelerator-1.5.1.jar`, and keep only one version in your `mods` folder.

[Read the full 1.5.1 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.1)
