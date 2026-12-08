package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.SectionedTemplateSectionEvictor;
import iskallia.vault.core.world.template.StaticTemplate;
import iskallia.vault.core.world.template.configured.ConfiguredTemplate;
import iskallia.vault.core.world.template.configured.SectionedTemplate;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Evicts each placed 16x16x16 section from {@link SectionedTemplate}'s map as soon as
 * {@code place(ServerLevelAccessor, ChunkPos)} claims it, freeing per-section tile lists for GC
 * instead of retaining them until the room is evicted from {@code GridGenerator.cache}.
 *
 * <p>Automatically skipped by {@code VaultGenLayouts} on custom Vault builds (such as Paradise
 * 3.21.77) that already ship native {@code placedSections} eviction.</p>
 */
@Mixin(value = SectionedTemplate.class, remap = false)
public abstract class SectionedTemplatePlaceEvictionMixin {
    @Shadow
    @Final
    private ConfiguredTemplate baseTemplate;

    @Unique
    private final Set<SectionPos> vhaccelerator$placedSections = new HashSet<>();

    @Unique
    private final Object vhaccelerator$evictionLock = new Object();

    @SuppressWarnings("unchecked")
    @Redirect(
            method = "place",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;",
                    remap = false
            ),
            remap = false
    )
    private Object vhaccelerator$takeOrRebuildSection(Map<?, ?> sections, Object key) {
        if (!(key instanceof SectionPos sectionPos)) {
            return sections.get(key);
        }
        return SectionedTemplateSectionEvictor.takeOrRebuild(
                (Map<SectionPos, StaticTemplate>) sections,
                this.vhaccelerator$placedSections,
                this.vhaccelerator$evictionLock,
                this.baseTemplate,
                sectionPos);
    }

    @SuppressWarnings("unchecked")
    @Redirect(
            method = "placeChunkOnCallingThread",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;",
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private Object vhaccelerator$getOrRebuildSection(Map<?, ?> sections, Object key) {
        if (!(key instanceof SectionPos sectionPos)) {
            return sections.get(key);
        }
        return SectionedTemplateSectionEvictor.getOrRebuild(
                (Map<SectionPos, StaticTemplate>) sections,
                this.vhaccelerator$placedSections,
                this.vhaccelerator$evictionLock,
                this.baseTemplate,
                sectionPos);
    }
}
