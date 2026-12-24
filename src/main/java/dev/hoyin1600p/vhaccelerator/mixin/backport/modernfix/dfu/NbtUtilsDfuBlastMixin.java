/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: common/src/main/java/org/embeddedt/modernfix/common/mixin/perf/dynamic_dfu/DataFixTypesMixin.java
 * Upstream commit: 7688fc2b16504c35928cf5758421325bcbd21f88
 * Original copyright: Copyright (c) 2025 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; reports DFU use from NbtUtils.update on 1.18.2 to opt-in DfuIdleBlaster.
 */
package dev.hoyin1600p.vhaccelerator.mixin.backport.modernfix.dfu;

import com.mojang.datafixers.DataFixer;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.dfu.DfuIdleBlaster;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.datafix.DataFixTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NbtUtils.class)
public abstract class NbtUtilsDfuBlastMixin {
    @Inject(
            method = "update(Lcom/mojang/datafixers/DataFixer;Lnet/minecraft/util/datafix/DataFixTypes;Lnet/minecraft/nbt/CompoundTag;II)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("HEAD"),
            require = 0
    )
    private static void vhaccelerator$markDfuUse(
            DataFixer fixer,
            DataFixTypes types,
            CompoundTag tag,
            int oldVersion,
            int newVersion,
            CallbackInfoReturnable<CompoundTag> callback
    ) {
        DfuIdleBlaster.markUse(fixer);
    }
}
