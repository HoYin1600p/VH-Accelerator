package dev.hoyin1600p.vhaccelerator.mixin.recipe;

import dev.hoyin1600p.vhaccelerator.backport.modernfix.recipe.IngredientReloadTracker;
import dev.hoyin1600p.vhaccelerator.recipe.IndexedRecipeTable;
import dev.hoyin1600p.vhaccelerator.recipe.RecipeIndexEpoch;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Accelerates {@link RecipeManager#getRecipeFor} and {@link RecipeManager#getRecipesFor}
 * for vanilla crafting, cooking, and stonecutting {@link RecipeType}s using an immutable
 * item-indexed lookup table while preserving exact vanilla match order and tie-breaking.
 *
 * <p>Priority 1100 ensures Polymorph's {@code MixinRecipeManager} (priority 1000) runs
 * first on {@code getRecipeFor} for {@code BlockEntity} containers and then benefits
 * from our indexed {@code getRecipesFor} lookup.
 */
@Mixin(value = RecipeManager.class, priority = 1100)
public abstract class RecipeManagerIndexMixin {
    @Shadow
    private Map<RecipeType<?>, Map<ResourceLocation, Recipe<?>>> recipes;

    @Unique
    private final ConcurrentHashMap<RecipeType<?>, IndexedRecipeTable> vha$indexedTables =
            new ConcurrentHashMap<>();

    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("TAIL"))
    private void vha$invalidateOnApply(CallbackInfo ci) {
        this.vha$indexedTables.clear();
        IndexedRecipeTable.invalidateManager((RecipeManager) (Object) this);
    }

    @Inject(method = "replaceRecipes", at = @At("TAIL"))
    private void vha$invalidateOnReplace(Iterable<Recipe<?>> newRecipes, CallbackInfo ci) {
        this.vha$indexedTables.clear();
        IndexedRecipeTable.invalidateManager((RecipeManager) (Object) this);
    }

    @Inject(method = "getRecipeFor", at = @At("HEAD"), cancellable = true)
    private <C extends Container, T extends Recipe<C>> void vha$indexedGetRecipeFor(
            RecipeType<T> type,
            C container,
            Level level,
            CallbackInfoReturnable<Optional<T>> cir
    ) {
        if (container == null || level == null || !IndexedRecipeTable.isSupportedType(type)) {
            return;
        }
        IndexedRecipeTable table = this.vha$resolveTable(type);
        if (table == null) {
            return;
        }
        cir.setReturnValue(table.findFirst(type, container, level));
    }

    @Inject(method = "getRecipesFor", at = @At("HEAD"), cancellable = true)
    private <C extends Container, T extends Recipe<C>> void vha$indexedGetRecipesFor(
            RecipeType<T> type,
            C container,
            Level level,
            CallbackInfoReturnable<List<T>> cir
    ) {
        if (container == null || level == null || !IndexedRecipeTable.isSupportedType(type)) {
            return;
        }
        IndexedRecipeTable table = this.vha$resolveTable(type);
        if (table == null) {
            return;
        }
        cir.setReturnValue(table.findAll(type, container, level));
    }

    @Unique
    private IndexedRecipeTable vha$resolveTable(RecipeType<?> type) {
        if (IngredientReloadTracker.active()) {
            return null;
        }
        Map<RecipeType<?>, Map<ResourceLocation, Recipe<?>>> allRecipes = this.recipes;
        if (allRecipes == null) {
            return null;
        }
        Map<ResourceLocation, Recipe<?>> typeMap = allRecipes.get(type);
        if (typeMap == null) {
            return null;
        }
        long epoch = IndexedRecipeTable.epochFor((RecipeManager) (Object) this);
        IndexedRecipeTable existing = this.vha$indexedTables.get(type);
        if (existing != null && existing.isValidFor(typeMap, epoch)) {
            return existing;
        }
        IndexedRecipeTable rebuilt = IndexedRecipeTable.build(type, typeMap, epoch);
        this.vha$indexedTables.put(type, rebuilt);
        return rebuilt;
    }
}
