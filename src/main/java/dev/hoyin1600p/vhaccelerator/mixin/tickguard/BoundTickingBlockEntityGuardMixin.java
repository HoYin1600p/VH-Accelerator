package dev.hoyin1600p.vhaccelerator.mixin.tickguard;

import dev.hoyin1600p.vhaccelerator.bugfix.TickCrashGuardSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Opt-in non-destructive ticking block-entity crash quarantine in
 * {@code LevelChunk$BoundTickingBlockEntity.tick}.
 */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BoundTickingBlockEntityGuardMixin<T extends BlockEntity> {
    @Unique
    private boolean vha$quarantined;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void vha$skipQuarantinedBlockEntity(CallbackInfo ci) {
        if (this.vha$quarantined) {
            TickCrashGuardSupport.recordSkippedTick();
            ci.cancel();
        }
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"
            )
    )
    private void vha$guardBlockEntityTick(
            BlockEntityTicker<T> ticker,
            Level level,
            BlockPos pos,
            BlockState state,
            T blockEntity
    ) {
        if (TickCrashGuardSupport.runGuardedBlockEntityTick(ticker, level, pos, state, blockEntity)) {
            this.vha$quarantined = true;
        }
    }
}
