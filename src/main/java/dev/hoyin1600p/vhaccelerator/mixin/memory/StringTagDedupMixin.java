package dev.hoyin1600p.vhaccelerator.mixin.memory;

import dev.hoyin1600p.vhaccelerator.memory.BoundedNbtStringDedup;
import net.minecraft.nbt.StringTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Opt-in bounded clean-room deduplication for short NBT string tags (default off). */
@Mixin(StringTag.class)
public abstract class StringTagDedupMixin {
    @ModifyVariable(method = "valueOf", at = @At("HEAD"), argsOnly = true, require = 0)
    private static String vhaccelerator$dedupShortString(String value) {
        return BoundedNbtStringDedup.dedup(value);
    }
}
