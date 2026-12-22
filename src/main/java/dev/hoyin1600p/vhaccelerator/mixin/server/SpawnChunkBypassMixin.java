/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Clean-room implementation of the idea behind Ksyxis (MIT, https://github.com/VidTu/Ksyxis).
 */
package dev.hoyin1600p.vhaccelerator.mixin.server;

import dev.hoyin1600p.vhaccelerator.compat.optin.SpawnChunkBypassSupport;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraftforge.common.world.ForgeChunkManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Priority above the startup profiler's so its HEAD checkpoint still runs before this cancels.
@Mixin(value = MinecraftServer.class, priority = 1100)
public abstract class SpawnChunkBypassMixin {
    @Unique private static final Logger vhaccelerator$LOGGER = LogManager.getLogger("VH Accelerator");

    @Shadow
    private void updateMobSpawningFlags() {
        throw new AssertionError();
    }

    @Inject(
            method = "prepareLevels(Lnet/minecraft/server/level/progress/ChunkProgressListener;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void vhaccelerator$skipSpawnChunks(ChunkProgressListener listener, CallbackInfo callback) {
        if (!SpawnChunkBypassSupport.shouldSkip()) {
            return;
        }
        MinecraftServer server = (MinecraftServer) (Object) this;
        listener.updateSpawnPos(new ChunkPos(server.overworld().getSharedSpawnPos()));
        // Vanilla restores forced chunks in this method too; cancelling must not drop them.
        for (ServerLevel level : server.getAllLevels()) {
            ForcedChunksSavedData forced = level.getDataStorage().get(ForcedChunksSavedData::load, "chunks");
            if (forced != null) {
                for (long packed : forced.getChunks()) {
                    level.getChunkSource().updateChunkForced(new ChunkPos(packed), true);
                }
                ForgeChunkManager.reinstatePersistentChunks(level, forced);
            }
        }
        listener.stop();
        updateMobSpawningFlags();
        vhaccelerator$LOGGER.info("Spawn chunks are not being loaded (vhaccelerator.skipSpawnChunks): farms and "
                + "machines that rely on always-loaded spawn chunks will not run until a player is nearby");
        callback.cancel();
    }
}
