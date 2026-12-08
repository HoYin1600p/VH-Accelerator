package dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsCraftingTaskPreserver;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Preserves unread and queued RS crafting tasks when CraftingManager saves to NBT. */
@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.autocrafting.CraftingManager", remap = false)
public abstract class RsCraftingTaskSaveMixin {
    @Inject(
            method = "writeToNbt(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void vhaccelerator$preservePendingTasks(CompoundTag tag, CallbackInfoReturnable<CompoundTag> cir) {
        RsCraftingTaskPreserver.appendPendingTasks(this, cir.getReturnValue());
    }
}
