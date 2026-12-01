package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import dev.hoyin1600p.vhaccelerator.leaks.CoreLeakFixes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes MC-260605 (fixed upstream in MC 1.19.4): when a {@link LivingEntity} is
 * destroyed ({@code KILLED} or {@code DISCARDED}), clears populated {@code Brain}
 * memories and hurt-by entity references so dead mobs retained by mods cannot
 * pin players, entities, or levels. Chunk-unload removals do not invoke
 * {@link Entity#remove(Entity.RemovalReason)}, so saved NBT state is unaffected.
 */
@Mixin(Entity.class)
public abstract class EntityBrainMemoryLeakMixin {
    @Inject(method = "remove", at = @At("TAIL"))
    private void vhaccelerator$clearBrainMemoriesOnDestroy(
            Entity.RemovalReason reason,
            CallbackInfo callback) {
        if (reason != null && reason.shouldDestroy() && (Object) this instanceof LivingEntity living) {
            CoreLeakFixes.clearLivingEntityDestroyedReferences(living);
        }
    }
}
