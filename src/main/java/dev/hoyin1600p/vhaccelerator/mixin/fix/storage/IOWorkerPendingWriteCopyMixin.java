package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import com.mojang.datafixers.util.Either;
import dev.hoyin1600p.vhaccelerator.storagefix.PendingWriteIsolation;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Isolates chunk tags read from {@code IOWorker.pendingWrites} inside the
 * mailbox thread before {@code tellStorePending()} can begin serializing them,
 * signals writer release in {@code runStore}'s {@code finally} boundary while
 * completing {@code PendingStore.result} exceptionally on {@link Error}, and
 * clones mutable primitive arrays exposed through {@code IOWorker.scanChunk}.
 * Uses {@code @Redirect} (never {@code @ModifyArgs}) so Mixin 0.8.5 on Forge
 * 1.18.2 emits no synthetic {@code Args$N} references.
 */
@Mixin(IOWorker.class)
public abstract class IOWorkerPendingWriteCopyMixin {
    @Shadow
    @Final
    private Map<ChunkPos, ?> pendingWrites;

    @Shadow
    private <T> CompletableFuture<T> submitTask(Supplier<Either<T, Exception>> task) {
        throw new AssertionError();
    }

    @Redirect(
            method = "loadAsync(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/storage/IOWorker;submitTask("
                            + "Ljava/util/function/Supplier;"
                            + ")Ljava/util/concurrent/CompletableFuture;"
            ),
            require = 1
    )
    private CompletableFuture<CompoundTag> vhaccelerator$isolatePendingWrite(
            IOWorker self,
            Supplier<Either<CompoundTag, Exception>> task,
            ChunkPos pos
    ) {
        return PendingWriteIsolation.submitIsolatedLoad(
                self,
                this.pendingWrites,
                pos,
                task,
                this::submitTask
        );
    }

    @Redirect(
            method = "runStore(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/storage/IOWorker$PendingStore;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/storage/RegionFileStorage;write("
                            + "Lnet/minecraft/world/level/ChunkPos;"
                            + "Lnet/minecraft/nbt/CompoundTag;"
                            + ")V"
            ),
            require = 1
    )
    private void vhaccelerator$writeWithReleaseSignal(
            RegionFileStorage storage,
            ChunkPos pos,
            @Nullable CompoundTag tag,
            ChunkPos outerPos,
            IOWorker.PendingStore pendingStore
    ) throws IOException {
        PendingWriteIsolation.runStoreWithRelease(
                (IOWorker) (Object) this,
                outerPos,
                pendingStore.result,
                () -> ((RegionFileStorageWriteInvoker) (Object) storage).vhaccelerator$write(pos, tag)
        );
    }

    @Inject(
            method = "close()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/thread/ProcessorMailbox;close()V",
                    shift = At.Shift.AFTER
            ),
            require = 1
    )
    private void vhaccelerator$releaseDeferredWaitersOnClose(CallbackInfo ci) {
        PendingWriteIsolation.releaseAllForWorker((IOWorker) (Object) this);
    }

    @ModifyVariable(
            method = "scanChunk(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/StreamTagVisitor;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"),
            argsOnly = true,
            require = 1
    )
    private StreamTagVisitor vhaccelerator$isolateScanVisitor(StreamTagVisitor visitor) {
        return PendingWriteIsolation.isolateScanVisitor(visitor);
    }
}
