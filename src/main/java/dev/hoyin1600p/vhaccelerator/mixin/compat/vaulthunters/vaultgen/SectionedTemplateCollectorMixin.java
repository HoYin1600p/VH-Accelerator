package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.SectionedTemplateFastCollector;
import iskallia.vault.core.world.template.configured.SectionedTemplate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collector;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces {@code SectionedTemplate.createParallelTileCollector()} with
 * {@link SectionedTemplateFastCollector#create()} to eliminate per-tile {@link SectionPos}
 * allocation, synchronized map contention, and oversized per-section buffer churn during parallel
 * room slicing.
 */
@Mixin(value = SectionedTemplate.class, remap = false)
public abstract class SectionedTemplateCollectorMixin {
    @Inject(method = "createParallelTileCollector", at = @At("HEAD"), cancellable = true, remap = false)
    private static <T> void vhaccelerator$createFastParallelTileCollector(
            CallbackInfoReturnable<Collector<T, ?, Map<SectionPos, List<T>>>> cir) {
        cir.setReturnValue(SectionedTemplateFastCollector.<T>create());
    }
}
