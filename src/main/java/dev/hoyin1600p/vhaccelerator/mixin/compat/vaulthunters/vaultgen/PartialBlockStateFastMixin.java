package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import iskallia.vault.core.world.data.BlockRegistry;
import iskallia.vault.core.world.data.tile.PartialBlock;
import iskallia.vault.core.world.data.tile.PartialBlockProperties;
import iskallia.vault.core.world.data.tile.PartialBlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Short-circuits identity {@link Rotation#NONE}/{@link Mirror#NONE} transforms and
 * rotation/mirror-invariant default block states in {@link PartialBlockState} without allocating
 * {@code Optional}s or lambdas via {@code mapAndSet}.
 */
@Mixin(value = PartialBlockState.class, remap = false)
public abstract class PartialBlockStateFastMixin {
    @Shadow
    private PartialBlock block;

    @Shadow
    private PartialBlockProperties properties;

    @Inject(method = "rotate", at = @At("HEAD"), cancellable = true, remap = false)
    private void vhaccelerator$rotateFastPath(Rotation rotation, CallbackInfo ci) {
        if (this.block == null || this.properties == null) {
            return;
        }
        if (rotation == Rotation.NONE) {
            ci.cancel();
            return;
        }
        if (this.properties.getProperties().isEmpty()) {
            Block b = BlockRegistry.getBlockByIDOrNull(this.block.getRegistryIndex());
            if (b != null) {
                BlockState def = b.defaultBlockState();
                BlockState transformed = def.rotate(rotation);
                if (transformed != def) {
                    PartialBlock.of(transformed.getBlock()).fillInto(this.block);
                    PartialBlockProperties.of(transformed).fillInto(this.properties);
                }
            }
            ci.cancel();
        }
    }

    @Inject(method = "mirror", at = @At("HEAD"), cancellable = true, remap = false)
    private void vhaccelerator$mirrorFastPath(Mirror mirror, CallbackInfo ci) {
        if (this.block == null || this.properties == null) {
            return;
        }
        if (mirror == Mirror.NONE) {
            ci.cancel();
            return;
        }
        if (this.properties.getProperties().isEmpty()) {
            Block b = BlockRegistry.getBlockByIDOrNull(this.block.getRegistryIndex());
            if (b != null) {
                BlockState def = b.defaultBlockState();
                BlockState transformed = def.mirror(mirror);
                if (transformed != def) {
                    PartialBlock.of(transformed.getBlock()).fillInto(this.block);
                    PartialBlockProperties.of(transformed).fillInto(this.properties);
                }
            }
            ci.cancel();
        }
    }
}
