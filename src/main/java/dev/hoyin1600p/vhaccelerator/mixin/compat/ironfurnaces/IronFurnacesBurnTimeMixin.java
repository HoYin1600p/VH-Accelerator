package dev.hoyin1600p.vhaccelerator.mixin.compat.ironfurnaces;

import dev.hoyin1600p.vhaccelerator.compat.ironfurnaces.IronFurnacesFuelMapCache;
import java.util.Map;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Stops every burn-time query from rebuilding the whole vanilla fuel map. */
@Pseudo
@Mixin(targets = "ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase", remap = false)
public abstract class IronFurnacesBurnTimeMixin {
    @Redirect(
            method = "getBurnTime(Lnet/minecraft/world/item/ItemStack;)I",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;m_58423_()Ljava/util/Map;"
            ),
            require = 0
    )
    private static Map<Item, Integer> vhaccelerator$useCachedFuelMap() {
        return IronFurnacesFuelMapCache.getFuelMap();
    }
}
