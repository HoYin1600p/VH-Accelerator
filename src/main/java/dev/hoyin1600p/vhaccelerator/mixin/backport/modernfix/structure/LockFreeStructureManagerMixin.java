/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: src/main/java/org/embeddedt/modernfix/common/mixin/perf/dynamic_structure_manager/StructureManagerMixin.java
 * Upstream commit: 355755b17342ab576cb182c0abbcd699f628797e
 * Original copyright: Copyright (c) 2026 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; written for 1.18.2 from a description of the upstream change, not compared with its text.
 */
package dev.hoyin1600p.vhaccelerator.mixin.backport.modernfix.structure;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Loads structure templates outside the repository map's bin lock, so a slow
 * disk read cannot block lookups of other templates. Concurrent first lookups
 * of one template may both load it; only the first result is published.
 */
@Mixin(StructureManager.class)
public abstract class LockFreeStructureManagerMixin {
    @Redirect(
            method = "get(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;"
                            + "Ljava/util/function/Function;)Ljava/lang/Object;",
                    remap = false
            ),
            require = 0
    )
    private Object vha$loadOutsideMapLock(
            Map<Object, Object> repository,
            Object location,
            Function<Object, Object> loader
    ) {
        if (!VHAcceleratorConfig.commonOptimizationsEnabled()) {
            return repository.computeIfAbsent(location, loader);
        }
        Object cached = repository.get(location);
        if (cached != null) {
            return cached;
        }
        Object loaded = loader.apply(location);
        if (loaded == null) {
            return null;
        }
        Object published = repository.putIfAbsent(location, loaded);
        return published != null ? published : loaded;
    }
}
