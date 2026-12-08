package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import iskallia.vault.core.world.data.tile.PartialBlockProperties;
import java.util.LinkedHashMap;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fast-paths property-less {@link PartialBlockProperties} in {@code apply}, {@code empty}, and
 * {@code copy} to avoid state-definition lookups, iterator allocations, and backing-table churn on
 * plain blocks.
 */
@Mixin(value = PartialBlockProperties.class, remap = false)
public abstract class PartialBlockPropertiesFastMixin {
    @Shadow
    @Final
    private LinkedHashMap<String, String> properties;

    @Inject(method = "apply", at = @At("HEAD"), cancellable = true, remap = false)
    private void vhaccelerator$applyEmptyFastPath(BlockState state, CallbackInfoReturnable<BlockState> cir) {
        if (state != null && this.properties.isEmpty()) {
            cir.setReturnValue(state);
        }
    }

    @Inject(method = "empty", at = @At("HEAD"), cancellable = true, remap = false)
    private static void vhaccelerator$emptyZeroCapFastPath(CallbackInfoReturnable<PartialBlockProperties> cir) {
        cir.setReturnValue(PartialBlockProperties.of(new LinkedHashMap<>(0)));
    }

    @Inject(
            method = "copy()Liskallia/vault/core/world/data/tile/PartialBlockProperties;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false)
    private void vhaccelerator$copyEmptyFastPath(CallbackInfoReturnable<PartialBlockProperties> cir) {
        if (this.properties.isEmpty()) {
            cir.setReturnValue(PartialBlockProperties.of(new LinkedHashMap<>(0)));
        }
    }
}
