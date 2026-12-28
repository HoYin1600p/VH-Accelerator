package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import dev.hoyin1600p.vhaccelerator.storagefix.RegionFileWriteAbort;
import java.io.IOException;
import java.io.OutputStream;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Records the exact {@code RegionFile.ChunkBuffer} created inside
 * {@code RegionFile.getChunkDataOutputStream} for any active tracked write so
 * commit cancellation matches only that buffer instance.
 */
@Mixin(RegionFile.class)
public abstract class RegionFileDiscardWriteMixin {
    @Redirect(
            method = "getChunkDataOutputStream(Lnet/minecraft/world/level/ChunkPos;)Ljava/io/DataOutputStream;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/storage/RegionFileVersion;wrap("
                            + "Ljava/io/OutputStream;"
                            + ")Ljava/io/OutputStream;"
            ),
            require = 1
    )
    private OutputStream vhaccelerator$captureChunkBuffer(RegionFileVersion version, OutputStream rawBuffer)
            throws IOException {
        RegionFileWriteAbort.recordChunkBuffer(rawBuffer);
        return version.wrap(rawBuffer);
    }
}
