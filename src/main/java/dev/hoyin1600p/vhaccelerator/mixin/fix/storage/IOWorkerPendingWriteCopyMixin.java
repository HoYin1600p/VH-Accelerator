package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import com.mojang.datafixers.util.Either;
import dev.hoyin1600p.vhaccelerator.storagefix.PendingWriteIsolation;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Isolates chunk tags read from {@code IOWorker.pendingWrites} inside the
 * mailbox thread before {@code tellStorePending()} can begin serializing them,
 * and clones mutable primitive arrays exposed through {@code IOWorker.scanChunk}.
 * Uses {@code @Redirect} (never {@code @ModifyArgs}) so Mixin 0.8.5 on Forge
 * 1.18.2 emits no synthetic {@code Args$N} class references.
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
                this.pendingWrites,
                pos,
                task,
                this::submitTask
        );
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
