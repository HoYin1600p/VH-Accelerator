package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import dev.hoyin1600p.vhaccelerator.storagefix.RegionFileWriteAbort;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels {@code RegionFile.ChunkBuffer.close()} only for the exact chunk
 * buffer instance whose enclosing {@code RegionFileStorage.write} aborted.
 */
@Mixin(targets = "net.minecraft.world.level.chunk.storage.RegionFile$ChunkBuffer")
public abstract class RegionFileChunkBufferAbortMixin {
    @Inject(method = "close()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void vhaccelerator$discardAbortedBuffer(CallbackInfo ci) {
        if (RegionFileWriteAbort.shouldDiscardBuffer(this)) {
            ci.cancel();
        }
    }
}
