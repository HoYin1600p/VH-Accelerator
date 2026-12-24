package dev.hoyin1600p.vhaccelerator.mixin.client;

import com.mojang.datafixers.util.Pair;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.client.cache.persist.PersistentModelMaterialCache;
import dev.hoyin1600p.vhaccelerator.client.model.BakeryRetention;
import dev.hoyin1600p.vhaccelerator.client.model.MaterialMemoHolder;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockModel.class)
public abstract class BlockModelMixin implements MaterialMemoHolder {
    @Unique
    private volatile Collection<Material> vhaccelerator$cachedMaterials;

    @Override
    public void vhaccelerator$clearMaterialMemo() {
        vhaccelerator$cachedMaterials = null;
    }

    @Inject(method = "getMaterials", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$returnCachedMaterials(
            Function<ResourceLocation, UnbakedModel> modelGetter,
            Set<Pair<String, String>> missingTextureErrors,
            CallbackInfoReturnable<Collection<Material>> callback
    ) {
        // Only non-dynamic models are ever memoized, so a hit needs no scan.
        if (vhaccelerator$memoizationEnabled()) {
            Collection<Material> cached =
                    vhaccelerator$cachedMaterials;
            if (cached != null) {
                callback.setReturnValue(cached);
                return;
            }
        }
        if (vhaccelerator$requiresLiveMaterialLookup(modelGetter)) {
            return;
        }
        Collection<Material> persistent =
                PersistentModelMaterialCache.restore(
                        (BlockModel) (Object) this,
                        modelGetter
                );
        if (persistent != null) {
            if (vhaccelerator$memoizationEnabled()) {
                vhaccelerator$cachedMaterials = persistent;
            }
            callback.setReturnValue(persistent);
        }
    }

    @Inject(method = "getMaterials", at = @At("RETURN"))
    private void vhaccelerator$cacheMaterials(
            Function<ResourceLocation, UnbakedModel> modelGetter,
            Set<Pair<String, String>> missingTextureErrors,
            CallbackInfoReturnable<Collection<Material>> callback
    ) {
        if (!vhaccelerator$requiresLiveMaterialLookup(modelGetter)
                && callback.getReturnValue() != null) {
            if (vhaccelerator$memoizationEnabled()
                    && vhaccelerator$cachedMaterials == null) {
                vhaccelerator$cachedMaterials =
                        List.copyOf(callback.getReturnValue());
            }
            PersistentModelMaterialCache.record(
                    (BlockModel) (Object) this,
                    modelGetter,
                    callback.getReturnValue()
            );
        }
    }

    @Unique
    private boolean vhaccelerator$requiresLiveMaterialLookup(
            Function<ResourceLocation, UnbakedModel> modelGetter
    ) {
        return VHAcceleratorClientConfig.launchValue(
                VHAcceleratorClientConfig.VALUES.protectDynamicModels
        )
                && BakeryRetention.materialScanner(modelGetter)
                        .requiresSequentialBaking(
                                (UnbakedModel) (Object) this
                        );
    }

    @Unique
    private static boolean vhaccelerator$memoizationEnabled() {
        return !BakeryRetention.memoizingStopped()
                && VHAcceleratorClientConfig.optimizationsEnabled()
                && VHAcceleratorClientConfig.launchValue(
                        VHAcceleratorClientConfig.VALUES.memoizeModelMaterials
                );
    }
}
