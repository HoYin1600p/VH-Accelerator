package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import com.google.common.collect.Interner;
import dev.hoyin1600p.vhaccelerator.leaks.TagKeyInternerSupport;
import net.minecraft.tags.TagKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Replaces {@code TagKey}'s strong interner with a weak one (MC-248621). */
@Mixin(TagKey.class)
public abstract class TagKeyWeakInternerMixin {
    @Redirect(
            method = "<clinit>",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/google/common/collect/Interners;newStrongInterner()Lcom/google/common/collect/Interner;",
                    remap = false
            ),
            require = 0
    )
    private static Interner<Object> vhaccelerator$useWeakTagKeyInterner() {
        return TagKeyInternerSupport.newWeakInterner();
    }
}
