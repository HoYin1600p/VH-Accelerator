package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultSectionFastPlacer;
import iskallia.vault.core.world.template.tasks.BlocksToSectionTask;
import iskallia.vault.core.world.template.tasks.Pair;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Accelerates {@code BlocksToSectionTask.setBlocks} for Vault {@link ProtoChunk} generation via
 * direct {@code PalettedContainer} writes and cached heightmaps while leaving live
 * {@code LevelChunk} placement untouched.
 */
@Mixin(value = BlocksToSectionTask.class, remap = false)
public abstract class BlocksToSectionFastMixin<T extends ChunkAccess> {
    @Shadow
    @Final
    protected T chunk;

    @Inject(method = "setBlocks", at = @At("HEAD"), cancellable = true, remap = false)
    private void vhaccelerator$setProtoSectionBlocksFast(
            int sectionIdx,
            List<Pair<BlockPos, BlockState>> blocks,
            boolean skipHeightmaps,
            CallbackInfoReturnable<List<BlockPos>> cir) {
        if (this.chunk != null && this.chunk.getClass() == ProtoChunk.class) {
            cir.setReturnValue(
                    VaultSectionFastPlacer.setProtoSectionBlocks((ProtoChunk) this.chunk, sectionIdx, blocks, skipHeightmaps));
        }
    }
}
