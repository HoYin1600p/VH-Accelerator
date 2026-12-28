package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import dev.hoyin1600p.vhaccelerator.storagefix.RegionFileWriteAbort;
import java.nio.ByteBuffer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips committing a {@code RegionFile.ChunkBuffer} when its enclosing
 * {@code RegionFileStorage.write} aborted during serialization for this exact
 * {@code (RegionFile, ChunkPos)} pair.
 */
@Mixin(RegionFile.class)
public abstract class RegionFileDiscardWriteMixin {
    @Inject(
            method = "write(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 1
    )
    private void vhaccelerator$discardAbortedCommit(ChunkPos pos, ByteBuffer data, CallbackInfo ci) {
        if (RegionFileWriteAbort.isDiscardingWrite((RegionFile) (Object) this, pos)) {
            ci.cancel();
        }
    }
}
