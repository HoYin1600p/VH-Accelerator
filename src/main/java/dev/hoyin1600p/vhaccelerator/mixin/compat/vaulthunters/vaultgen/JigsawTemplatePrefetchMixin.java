package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.JigsawTemplatePrefetcher;
import iskallia.vault.core.Version;
import iskallia.vault.core.random.RandomSource;
import iskallia.vault.core.world.template.JigsawTemplate;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import iskallia.vault.core.world.template.context.TemplatePoolContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Triggers zero-RNG-drift asynchronous prefetching of small-pool jigsaw child templates right
 * before {@link JigsawTemplate#computeChildren} sequentially resolves each jigsaw piece.
 */
@Mixin(value = JigsawTemplate.class, remap = false)
public abstract class JigsawTemplatePrefetchMixin {
    @Shadow
    private Template root;

    @Inject(method = "computeChildren", at = @At("HEAD"), remap = false)
    private void vha$prefetchJigsawChildren(
            Version version,
            int depth,
            RandomSource random,
            TemplatePoolContext context,
            CallbackInfoReturnable<JigsawTemplate> cir) {
        if (depth >= 0 && this.root instanceof StructureTemplate structureTemplate) {
            JigsawTemplatePrefetcher.prefetchChildrenForCompute(structureTemplate, version);
        }
    }
}
