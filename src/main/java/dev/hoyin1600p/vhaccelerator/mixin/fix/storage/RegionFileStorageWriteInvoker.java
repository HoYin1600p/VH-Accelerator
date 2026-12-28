package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@code RegionFileStorage.write} so {@code IOWorkerPendingWriteCopyMixin}
 * can wrap {@code IOWorker.runStore} with a {@code finally} writer-release signal.
 */
@Mixin(RegionFileStorage.class)
public interface RegionFileStorageWriteInvoker {
    @Invoker("write")
    void vhaccelerator$write(ChunkPos pos, @Nullable CompoundTag tag) throws IOException;
}
