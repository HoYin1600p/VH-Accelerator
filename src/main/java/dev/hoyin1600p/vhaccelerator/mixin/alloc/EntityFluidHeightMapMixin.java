package dev.hoyin1600p.vhaccelerator.mixin.alloc;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keeps the per-call fluid map from allocating backing arrays until a fluid is found. */
@Mixin(Entity.class)
public abstract class EntityFluidHeightMapMixin {
    @Redirect(
            method = "updateFluidHeightAndDoFluidPushing(Lnet/minecraft/tags/TagKey;D)Z",
            at = @At(
                    value = "NEW",
                    target = "()Lit/unimi/dsi/fastutil/objects/Object2ObjectArrayMap;",
                    remap = false
            ),
            require = 0
    )
    private Object2ObjectArrayMap<Object, Object> vha$emptyFluidMap() {
        return VHAcceleratorConfig.commonOptimizationsEnabled()
                ? new Object2ObjectArrayMap<>(0)
                : new Object2ObjectArrayMap<>();
    }
}
