package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickSupport;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates the per-entity per-tick {@code EquipmentSlot.values()} array clone in
 * {@link LivingEntity#collectEquipmentChanges()} (Lithium {@code alloc/enum_values}).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityEquipmentAllocMixin {
    @Redirect(
            method = "collectEquipmentChanges",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/EquipmentSlot;values()[Lnet/minecraft/world/entity/EquipmentSlot;"
            )
    )
    private EquipmentSlot[] vha$cachedEquipmentSlots() {
        ServerTickMetrics.recordEquipmentEnumCloneElided();
        return ServerTickSupport.EQUIPMENT_SLOTS;
    }
}
