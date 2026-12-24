/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: src/main/java/org/embeddedt/modernfix/common/mixin/perf/kubejs/RecipeEventJSMixin.java
 * Upstream commit: ab9880159e750108dfca557c1018d0d8e57b2acc
 * Original copyright: Copyright (c) 2026 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; targets KubeJS 1802.5.5 RecipeEventJS, releases only
 * once post() has returned, and never fails a reload if the layout differs.
 */
package dev.hoyin1600p.vhaccelerator.mixin.compat.kubejs;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.latvian.mods.kubejs.recipe.RecipeJS;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops the datapack and per-recipe JSON trees once the recipes are built. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.recipe.RecipeEventJS", remap = false)
public abstract class RecipeEventJSReleaseJsonMixin {
    @Shadow
    @Final
    private List<RecipeJS> originalRecipes;

    @Inject(method = "post(Lnet/minecraft/world/item/crafting/RecipeManager;Ljava/util/Map;)V",
            at = @At("RETURN"), require = 0, remap = false)
    private void vhaccelerator$releaseRecipeJson(
            RecipeManager recipeManager,
            Map<?, ?> datapackRecipeMap,
            CallbackInfo callback
    ) {
        if (!VHAcceleratorConfig.commonOptimizationsEnabled()) {
            return;
        }
        try {
            datapackRecipeMap.clear();
        } catch (UnsupportedOperationException immutable) {
            // Another owner supplied a read-only map; leave it as it is.
        }
        vhaccelerator$release(originalRecipes);
        vhaccelerator$release(vhaccelerator$addedRecipes());
    }

    @Unique
    private Collection<?> vhaccelerator$addedRecipes() {
        try {
            Field field = ((Object) this).getClass().getDeclaredField("addedRecipes");
            field.setAccessible(true);
            return field.get(this) instanceof Collection<?> recipes ? recipes : null;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }

    @Unique
    private void vhaccelerator$release(Collection<?> recipes) {
        if (recipes == null) {
            return;
        }
        try {
            for (Object entry : recipes) {
                if (entry instanceof RecipeJS recipe) {
                    recipe.json = null;
                    recipe.originalJson = null;
                }
            }
        } catch (LinkageError differentLayout) {
            // Another KubeJS build without these fields keeps its JSON.
        }
    }
}
