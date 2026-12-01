package dev.hoyin1600p.vhaccelerator.mixin.recipe;

import dev.hoyin1600p.vhaccelerator.recipe.RecipeIndexEpoch;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bumps {@link RecipeIndexEpoch} whenever Forge invalidates cached {@link Ingredient}
 * tag expansions so indexed recipe tables never retain stale tag mappings.
 */
@Mixin(Ingredient.class)
public abstract class IngredientInvalidationMixin {
    @Inject(method = "invalidateAll", at = @At("TAIL"), remap = false)
    private static void vha$bumpRecipeIndexEpoch(CallbackInfo ci) {
        RecipeIndexEpoch.invalidate();
    }
}
