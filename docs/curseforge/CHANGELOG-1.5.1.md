# VH Accelerator 1.5.1

**Critical** storage data-integrity hotfix for Minecraft 1.18.2 Forge (clients & dedicated servers) fixing chunk save `ConcurrentModificationException` errors and truncated `.mca` chunk corruption (GitHub Issue #5).

**Fixed**

- **Pending-write chunk NBT & scan isolation (on supported Forge 40.3.x layouts):** Deep-copies chunk tags returned from `IOWorker.pendingWrites` on the IO-worker mailbox thread before background serialization starts, preventing concurrent modification by `ChunkStorage.upgradeChunkTag` or loaded entities/block entities (including silent key loss with Canary), and clones mutable arrays exposed through `IOWorker.scanChunk` (on both pending and disk scans). Zero NBT copy overhead on `loadAsync` disk misses; falls back to an in-memory NBT round-trip on non-fatal `copy()` failures (fatal JVM errors skip that allocating fallback and defer directly), or waits non-blockingly for `IOWorker.runStore`'s `finally` writer-release signal if both fail (releasing even on `Error` and completing `PendingStore.result` exceptionally so flushes cannot hang).
- **Truncated chunk commits on failed saves (on supported Forge 40.3.x layouts):** Cancels `RegionFile$ChunkBuffer.close()` only for the exact aborted buffer instance (via a per-thread open-write stack) when `NbtIo.write` fails inside `RegionFileStorage.write`, while still closing zlib streams cleanly to free native deflater memory. Original exceptions propagate unchanged.
- **Direct cancellation parity:** Preserves direct `CancellationException` and upstream failures through `submitIsolatedLoad` and `PrefetchedChunkRead` to match vanilla.

**Notes**

- Both guards stay enabled independently of `asyncChunkDiskReads` and Compare Mode on supported Forge 40.3.x layouts (if `IOWorker` preflight fails, `asyncChunkDiskReads` prefetching is also skipped for that run).
- Existing truncated `.mca` chunks cannot be reconstructed automatically and must be restored from a backup.

**Upgrade**

Stop Minecraft / your server, replace `VH-Accelerator-1.5.0.jar` with `VH-Accelerator-1.5.1.jar`, and keep only one version in your `mods` folder.

[Read the full 1.5.1 release notes and diff on GitHub](https://github.com/HoYin1600p/VH-Accelerator/releases/tag/v1.5.1)
