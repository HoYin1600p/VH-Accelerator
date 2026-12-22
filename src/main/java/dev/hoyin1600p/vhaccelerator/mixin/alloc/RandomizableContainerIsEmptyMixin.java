package dev.hoyin1600p.vhaccelerator.mixin.alloc;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Checks container emptiness without allocating a stream. */
@Mixin(RandomizableContainerBlockEntity.class)
public abstract class RandomizableContainerIsEmptyMixin {
    @Shadow
    protected abstract NonNullList<ItemStack> getItems();

    /* Injected after vanilla has unpacked the loot table. */
    @Inject(
            method = "isEmpty()Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/RandomizableContainerBlockEntity;"
                            + "getItems()Lnet/minecraft/core/NonNullList;"
            ),
            cancellable = true,
            require = 0
    )
    private void vha$isEmptyWithoutStream(CallbackInfoReturnable<Boolean> callback) {
        if (!VHAcceleratorConfig.commonOptimizationsEnabled()) {
            return;
        }
        NonNullList<ItemStack> items = this.getItems();
        for (int slot = 0, size = items.size(); slot < size; slot++) {
            if (!items.get(slot).isEmpty()) {
                callback.setReturnValue(false);
                return;
            }
        }
        callback.setReturnValue(true);
    }
}
