package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import dev.hoyin1600p.vhaccelerator.storagefix.RegionFileWriteAbort;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Tracks opened chunk output streams and failed {@code NbtIo.write} calls in
 * {@code RegionFileStorage.write}, marking the matching stream close as
 * discarded for its exact {@code (RegionFile, ChunkPos)} so the region file
 * retains its previous valid chunk while still ending native zlib deflaters.
 */
@Mixin(RegionFileStorage.class)
public abstract class RegionFileStorageAbortMixin {
    @Redirect(
            method = "write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/storage/RegionFile;getChunkDataOutputStream("
                            + "Lnet/minecraft/world/level/ChunkPos;"
                            + ")Ljava/io/DataOutputStream;"
            ),
            require = 1
    )
    private DataOutputStream vhaccelerator$openTrackedStream(
            RegionFile region,
            ChunkPos pos,
            ChunkPos outerPos,
            CompoundTag tag
    ) throws IOException {
        return RegionFileWriteAbort.openTrackedStream(region, pos);
    }

    @Redirect(
            method = "write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/nbt/NbtIo;write("
                            + "Lnet/minecraft/nbt/CompoundTag;"
                            + "Ljava/io/DataOutput;"
                            + ")V"
            ),
            require = 1
    )
    private void vhaccelerator$trackFailedWrite(CompoundTag tag, DataOutput out) throws IOException {
        RegionFileWriteAbort.writeTrackingAbort(tag, out);
    }

    @Redirect(
            method = "write(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/io/DataOutputStream;close()V"
            ),
            require = 2
    )
    private void vhaccelerator$closeCheckingAbort(DataOutputStream out, ChunkPos pos, CompoundTag tag)
            throws IOException {
        RegionFileWriteAbort.closeCheckingAbort(out, pos);
    }
}
