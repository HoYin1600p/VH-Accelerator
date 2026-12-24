/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: src/main/java/org/embeddedt/modernfix/common/mixin/perf/cache_blockstate_cache_arrays/AbstractBlockStateCacheMixin.java
 * Upstream commit: b26ab375b56d9ec34bb1aa51a8b3cc2f78b2b939
 * Original copyright: Copyright (c) 2023 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; retargeted to Minecraft 1.18.2 and filled the arrays
 * lazily so the mixin emits no static initializer.
 */
package dev.hoyin1600p.vhaccelerator.mixin.backport.modernfix.blockstate;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.SupportType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Each block state's cache init clones these enum arrays; they are only read. */
@Mixin(targets = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache")
public abstract class AbstractBlockStateCacheMixin {
    @Unique
    private static volatile SupportType[] vhaccelerator$supportTypes;
    @Unique
    private static volatile Direction.Axis[] vhaccelerator$axes;

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/SupportType;values()"
                            + "[Lnet/minecraft/world/level/block/SupportType;",
                    remap = false
            ),
            require = 0
    )
    private SupportType[] vhaccelerator$cachedSupportTypes() {
        SupportType[] values = vhaccelerator$supportTypes;
        if (values == null) {
            vhaccelerator$supportTypes = values = SupportType.values();
        }
        return values;
    }

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/Direction$Axis;values()"
                            + "[Lnet/minecraft/core/Direction$Axis;",
                    remap = false
            ),
            require = 0
    )
    private Direction.Axis[] vhaccelerator$cachedAxes() {
        Direction.Axis[] values = vhaccelerator$axes;
        if (values == null) {
            vhaccelerator$axes = values = Direction.Axis.values();
        }
        return values;
    }
}
