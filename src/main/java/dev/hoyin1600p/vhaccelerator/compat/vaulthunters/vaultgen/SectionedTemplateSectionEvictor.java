package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.core.world.data.entity.PartialEntity;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.template.PlacementSettings;
import iskallia.vault.core.world.template.StaticTemplate;
import iskallia.vault.core.world.template.StreamedTemplate;
import iskallia.vault.core.world.template.Template;
import iskallia.vault.core.world.template.configured.ConfiguredTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import net.minecraft.core.SectionPos;

/**
 * Evicts each placed 16x16x16 {@link StaticTemplate} from {@code SectionedTemplate}'s section map
 * as soon as it is claimed for placement, freeing cached room tile lists for GC while keeping an
 * equivalent {@link #rebuildSection} fallback (processor RNG is re-rolled) if a chunk ever
 * re-places.
 */
public final class SectionedTemplateSectionEvictor {
    private SectionedTemplateSectionEvictor() {
    }

    /**
     * Atomically removes {@code sectionPos} from {@code sections} when backed by a
     * {@link ConcurrentHashMap} and records its placement in {@code placedSections}. If the section
     * was already placed and evicted, reconstructs an equivalent section from {@code baseTemplate}.
     */
    public static StaticTemplate takeOrRebuild(
            Map<SectionPos, StaticTemplate> sections,
            Set<SectionPos> placedSections,
            Object evictionLock,
            ConfiguredTemplate baseTemplate,
            SectionPos sectionPos) {
        return claimOrRebuild(
                sections,
                placedSections,
                evictionLock,
                baseTemplate,
                SectionedTemplateSectionEvictor::rebuildSection,
                sectionPos);
    }

    /**
     * Non-evicting read for secondary {@code SectionedTemplate} callers (such as
     * {@code placeChunkOnCallingThread}): returns the cached section if still present, or rebuilds
     * an equivalent section if {@code place()} already evicted {@code sectionPos}.
     */
    public static StaticTemplate getOrRebuild(
            Map<SectionPos, StaticTemplate> sections,
            Set<SectionPos> placedSections,
            Object evictionLock,
            ConfiguredTemplate baseTemplate,
            SectionPos sectionPos) {
        return readOrRebuild(
                sections,
                placedSections,
                evictionLock,
                baseTemplate,
                SectionedTemplateSectionEvictor::rebuildSection,
                sectionPos);
    }

    /**
     * Single shared eviction &amp; rebuild engine (unit-testable without Vault on classpath; accepts
     * a non-capturing {@link BiFunction} to avoid per-call lambda allocations).
     */
    static <C, T> T claimOrRebuild(
            Map<SectionPos, T> sections,
            Set<SectionPos> placedSections,
            Object evictionLock,
            C context,
            BiFunction<C, SectionPos, T> rebuilder,
            SectionPos sectionPos) {
        if (!(sections instanceof ConcurrentHashMap<SectionPos, T> chm)) {
            return sections.get(sectionPos);
        }
        T section;
        boolean needsRebuild = false;
        synchronized (evictionLock) {
            section = chm.remove(sectionPos);
            if (section != null) {
                placedSections.add(sectionPos);
            } else if (placedSections.contains(sectionPos)) {
                needsRebuild = true;
            }
        }
        return needsRebuild ? rebuilder.apply(context, sectionPos) : section;
    }

    /**
     * Single shared non-evicting read &amp; rebuild engine for secondary readers (unit-testable
     * without Vault on classpath; non-capturing {@link BiFunction}).
     */
    static <C, T> T readOrRebuild(
            Map<SectionPos, T> sections,
            Set<SectionPos> placedSections,
            Object evictionLock,
            C context,
            BiFunction<C, SectionPos, T> rebuilder,
            SectionPos sectionPos) {
        if (!(sections instanceof ConcurrentHashMap<SectionPos, T> chm)) {
            return sections.get(sectionPos);
        }
        T section;
        boolean needsRebuild = false;
        synchronized (evictionLock) {
            section = chm.get(sectionPos);
            if (section == null && placedSections.contains(sectionPos)) {
                needsRebuild = true;
            }
        }
        return needsRebuild ? rebuilder.apply(context, sectionPos) : section;
    }

    static StaticTemplate rebuildSection(ConfiguredTemplate baseTemplate, SectionPos sectionPos) {
        if (baseTemplate == null) {
            return null;
        }
        Template parent = baseTemplate.getParent();
        PlacementSettings settings = baseTemplate.getSettings();
        if (!(parent instanceof StreamedTemplate streamed)) {
            return null;
        }
        List<PartialTile> tiles = streamed.getTileStream(Template.ALL_TILES, settings)
                .filter(tile -> SectionPos.of(tile.getPos()).equals(sectionPos))
                .collect(Collectors.toCollection(ArrayList::new));
        List<PartialEntity> entities = new ArrayList<>();
        parent.getEntities(Template.ALL_ENTITIES, settings).forEachRemaining(entity -> {
            if (SectionPos.of(entity.getBlockPos()).equals(sectionPos)) {
                entities.add(entity);
            }
        });
        if (tiles.isEmpty() && entities.isEmpty()) {
            return null;
        }
        return new StaticTemplate(tiles, entities);
    }
}
