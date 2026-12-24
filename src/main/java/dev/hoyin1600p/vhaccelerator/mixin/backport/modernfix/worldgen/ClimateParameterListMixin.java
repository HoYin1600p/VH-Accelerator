/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: src/main/java/org/embeddedt/modernfix/world/gen/ClimateRTreeBuilder.java
 * Upstream commit: c3fa11c28623bd77d609e6dd84d36a9098d23818
 * Original copyright: Copyright (c) 2026 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; replaced the deferred build (upstream 4e3ec789) with an eager fast build for 1.18.2.
 */
package dev.hoyin1600p.vhaccelerator.mixin.backport.modernfix.worldgen;

import com.mojang.datafixers.util.Pair;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.worldgen.ClimateRTreeBuilder;
import java.util.List;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Builds the climate R-tree with the faster builder, at construction as vanilla does. */
@Mixin(value = Climate.ParameterList.class, priority = 500)
public abstract class ClimateParameterListMixin<T> {
    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Climate$RTree;"
                            + "create(Ljava/util/List;)Lnet/minecraft/world/level/biome/Climate$RTree;"
            )
    )
    private Climate.RTree<T> vha$buildClimateTree(
            List<Pair<Climate.ParameterPoint, T>> nodes
    ) {
        return ClimateRTreeBuilder.create(nodes);
    }
}
