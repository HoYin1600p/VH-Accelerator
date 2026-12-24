/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: common/src/main/java/org/embeddedt/modernfix/common/mixin/perf/model_optimizations/MultiVariantMixin.java
 * Upstream commit: 3ad4e2478e6965e902d1a77e2483d770d0a363d3
 * Original copyright: Copyright (c) 2025 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; retargeted to Minecraft 1.18.2, where parents are
 * resolved by MultiVariant.getMaterials.
 */
package dev.hoyin1600p.vhaccelerator.mixin.backport.modernfix.model;

import com.mojang.datafixers.util.Pair;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.MultiVariant;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiVariant.class)
public abstract class MultiVariantMixin {
    @Inject(method = "getMaterials", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$collectMaterialsWithoutStreams(
            Function<ResourceLocation, UnbakedModel> modelGetter,
            Set<Pair<String, String>> missingTextures,
            CallbackInfoReturnable<Collection<Material>> callback
    ) {
        if (!VHAcceleratorClientConfig.optimizationsEnabled()) {
            return;
        }
        List<Variant> variants = ((MultiVariant) (Object) this).getVariants();
        if (variants.size() == 1) {
            // Copied: vanilla hands every caller its own set.
            callback.setReturnValue(new ObjectOpenHashSet<>(modelGetter
                    .apply(variants.get(0).getModelLocation())
                    .getMaterials(modelGetter, missingTextures)));
            return;
        }
        Set<ResourceLocation> visited = new ObjectOpenHashSet<>(variants.size());
        Set<Material> materials = new ObjectOpenHashSet<>();
        for (Variant variant : variants) {
            ResourceLocation location = variant.getModelLocation();
            if (visited.add(location)) {
                materials.addAll(modelGetter.apply(location)
                        .getMaterials(modelGetter, missingTextures));
            }
        }
        callback.setReturnValue(materials);
    }
}
