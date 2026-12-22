package dev.hoyin1600p.vhaccelerator.mixin.advancement;

import dev.hoyin1600p.vhaccelerator.advancement.InventoryTriggerIndex;
import java.util.Iterator;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Listener bookkeeping and candidate iteration for the inventory trigger index. */
@Mixin(SimpleCriterionTrigger.class)
public abstract class SimpleCriterionTriggerIndexMixin {
    @Inject(method = "addPlayerListener", at = @At("TAIL"), require = 0)
    private void vha$indexListenerAdded(
            PlayerAdvancements advancements,
            CriterionTrigger.Listener<?> listener,
            CallbackInfo ci
    ) {
        if (InventoryTriggerIndex.enabled() && (Object) this instanceof InventoryChangeTrigger) {
            InventoryTriggerIndex.listenerAdded(advancements);
        }
    }

    @Inject(method = "removePlayerListeners", at = @At("HEAD"), require = 0)
    private void vha$indexListenersCleared(PlayerAdvancements advancements, CallbackInfo ci) {
        if (InventoryTriggerIndex.enabled() && (Object) this instanceof InventoryChangeTrigger) {
            InventoryTriggerIndex.listenersCleared(advancements);
        }
    }

    @Redirect(
            method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;", remap = false),
            require = 0
    )
    private Iterator<?> vha$indexedListeners(Set<?> listeners, ServerPlayer player, Predicate<?> predicate) {
        if (InventoryTriggerIndex.enabled() && (Object) this instanceof InventoryChangeTrigger) {
            return InventoryTriggerIndex.iterator(player.getAdvancements(), listeners);
        }
        return listeners.iterator();
    }
}
