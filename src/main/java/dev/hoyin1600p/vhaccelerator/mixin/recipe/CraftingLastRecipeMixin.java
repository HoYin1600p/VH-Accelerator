package dev.hoyin1600p.vhaccelerator.mixin.recipe;

import dev.hoyin1600p.vhaccelerator.backport.modernfix.recipe.IngredientReloadTracker;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.hoyin1600p.vhaccelerator.recipe.IndexedRecipeTable;
import dev.hoyin1600p.vhaccelerator.recipe.LastRecipeCacheSupport;
import java.util.Optional;
import net.minecraft.world.Container;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tries the last matching recipe first for crafting grids and furnaces. Priority 1050 runs
 * after Polymorph (1000) and before the indexed lookup (1100).
 */
@Mixin(value = RecipeManager.class, priority = 1050)
public abstract class CraftingLastRecipeMixin {
    @Inject(method = "getRecipeFor", at = @At("HEAD"), cancellable = true, require = 0)
    private <C extends Container, T extends Recipe<C>> void vha$lastRecipeFirst(
            RecipeType<T> type,
            C container,
            Level level,
            CallbackInfoReturnable<Optional<T>> cir
    ) {
        if (level == null
                || !LastRecipeCacheSupport.isCacheable(container)
                || LastRecipeCacheSupport.isScanning(container)
                || !VHAcceleratorConfig.COMMON_SPEC.isLoaded()
                || !VHAcceleratorConfig.commonOptimizationsEnabled()
                || IngredientReloadTracker.active()) {
            return;
        }
        RecipeManager manager = (RecipeManager) (Object) this;
        T cached = LastRecipeCacheSupport.findMatching(manager, type, container, level);
        cir.setReturnValue(cached != null
                ? Optional.of(cached)
                : LastRecipeCacheSupport.scanAndRemember(manager, type, container, level));
    }

    @Inject(
            method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("TAIL"),
            require = 0
    )
    private void vha$dropCachedOnApply(CallbackInfo ci) {
        IndexedRecipeTable.invalidateManager(this);
    }

    @Inject(method = "replaceRecipes", at = @At("TAIL"), require = 0)
    private void vha$dropCachedOnReplace(Iterable<Recipe<?>> newRecipes, CallbackInfo ci) {
        IndexedRecipeTable.invalidateManager(this);
    }
}
