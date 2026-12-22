package dev.hoyin1600p.vhaccelerator.mixin.advancement;

import dev.hoyin1600p.vhaccelerator.advancement.InventoryTriggerIndex;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Records the changed item so {@code SimpleCriterionTriggerIndexMixin} can narrow listeners. */
@Mixin(InventoryChangeTrigger.class)
public abstract class InventoryChangeTriggerIndexMixin {
    @Inject(
            method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("HEAD"),
            require = 0
    )
    private void vha$beginIndexedTrigger(
            ServerPlayer player,
            Inventory inventory,
            ItemStack changed,
            int full,
            int empty,
            int occupied,
            CallbackInfo ci
    ) {
        if (InventoryTriggerIndex.enabled()) {
            InventoryTriggerIndex.beginTrigger(changed.getItem());
        }
    }

    @Inject(
            method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("RETURN"),
            require = 0
    )
    private void vha$endIndexedTrigger(
            ServerPlayer player,
            Inventory inventory,
            ItemStack changed,
            int full,
            int empty,
            int occupied,
            CallbackInfo ci
    ) {
        if (InventoryTriggerIndex.enabled()) {
            InventoryTriggerIndex.endTrigger();
        }
    }
}
