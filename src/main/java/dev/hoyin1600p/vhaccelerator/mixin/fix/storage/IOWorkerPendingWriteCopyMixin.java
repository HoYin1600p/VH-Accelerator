package dev.hoyin1600p.vhaccelerator.mixin.fix.storage;

import com.mojang.datafixers.util.Either;
import dev.hoyin1600p.vhaccelerator.storagefix.PendingWriteIsolation;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Deep-copies chunk tags returned from {@code IOWorker.pendingWrites} inside
 * the mailbox thread before {@code tellStorePending()} can begin serializing
 * them. Always on regardless of {@code asyncChunkDiskReads} or Compare Mode,
 * because vanilla's blocking {@code IOWorker.load} shares the same race.
 */
@Mixin(IOWorker.class)
public abstract class IOWorkerPendingWriteCopyMixin {
    @Shadow
    @Final
    private Map<ChunkPos, ?> pendingWrites;

    @ModifyArgs(
            method = "loadAsync(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/storage/IOWorker;submitTask("
                            + "Ljava/util/function/Supplier;"
                            + ")Ljava/util/concurrent/CompletableFuture;"
            ),
            require = 1
    )
    @SuppressWarnings("unchecked")
    private void vhaccelerator$isolatePendingWrite(Args args, ChunkPos pos) {
        Supplier<Either<CompoundTag, Exception>> original = args.get(0);
        args.set(0, PendingWriteIsolation.wrap(this.pendingWrites, pos, original));
    }
}
