package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultSectionFastPlacer;
import iskallia.vault.core.vault.Vault;
import iskallia.vault.core.world.generator.BedrockFill;
import iskallia.vault.core.world.template.tasks.Pair;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Accelerates both Vault Hunters {@link BedrockFill} variants using precomputed 16x16 room-column
 * masks and direct {@link ProtoChunk} section writes. Both hooks are optional ({@code require = 0})
 * so whichever method exists on the installed Vault build applies cleanly.
 */
@Mixin(value = BedrockFill.class, remap = false)
public abstract class BedrockFillFastMixin {
    @Inject(method = "blocksToFill", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void vhaccelerator$blocksToFillFast(
            BlockPos offset,
            Vault vault,
            CallbackInfoReturnable<List<Pair<BlockPos, BlockState>>> cir) {
        cir.setReturnValue(VaultSectionFastPlacer.blocksToFill(offset, vault));
    }

    @Inject(method = "fillSection", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void vhaccelerator$fillSectionFast(
            ProtoChunk chunk,
            int sectionIndex,
            BlockPos sectionOrigin,
            Vault vault,
            CallbackInfo ci) {
        if (VaultSectionFastPlacer.fillBedrockSectionDirect(chunk, sectionIndex, sectionOrigin, vault)) {
            ci.cancel();
        }
    }
}
