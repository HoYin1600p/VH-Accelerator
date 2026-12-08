package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCommonConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import iskallia.vault.core.Version;
import iskallia.vault.core.data.key.TemplateKey;
import iskallia.vault.core.data.key.TemplatePoolKey;
import iskallia.vault.core.vault.VaultRegistry;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import iskallia.vault.core.world.template.data.DirectTemplateEntry;
import iskallia.vault.core.world.template.data.IndirectTemplateEntry;
import iskallia.vault.core.world.template.data.TemplatePool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Zero-RNG-drift asynchronous prefetcher for small-pool jigsaw child {@link StructureTemplate}s.
 *
 * <p>Never touches {@code RandomSource}, never evaluates pool conditions or mutates vault state.
 * Inspects a loaded parent template's raw {@code Template.JIGSAWS} tiles, resolves each tile's
 * {@code "pool"} {@link TemplatePool} from {@link VaultRegistry#TEMPLATE_POOL}, walks its leaves
 * via {@link TemplatePool#iterate}, and submits unloaded {@link StructureTemplate}s onto
 * {@code StructureTemplate.LAZY_LOADING_EXECUTOR} only when the pool has at most
 * {@link #MAX_POOL_LEAVES} unique templates (avoiding speculative I/O on large pools).</p>
 */
public final class JigsawTemplatePrefetcher {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    static final int MAX_POOL_LEAVES = 8;
    static final int MAX_PREFETCH_PER_TEMPLATE = 24;
    private static final int MAX_INDIRECT_DEPTH = 2;

    private static final boolean ENABLED =
            !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                    && BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneration", true)
                    && BootstrapCommonConfig.bool("compatibility", "optimizeVaultJigsawPrefetch", true);

    private JigsawTemplatePrefetcher() {
    }

    public static boolean isEnabled() {
        return ENABLED;
    }

    /**
     * Called from {@code JigsawTemplate.computeChildren} HEAD (ensures {@code root} is loaded
     * first if needed, which {@code computeChildren} is about to do immediately anyway).
     */
    public static void prefetchChildrenForCompute(StructureTemplate root, Version version) {
        if (!ENABLED || root == null || version == null) {
            return;
        }
        if (!(root instanceof StructureTemplatePrefetchAccess access)) {
            return;
        }
        if (!access.vha$isInitializationStarted()) {
            root.initializeIfNot();
        }
        prefetchChildrenFromLoadedTemplate(root, version);
    }

    /**
     * Non-blocking child prefetcher safe to invoke from a {@code CompletableFuture.thenRun}
     * callback once {@code root} has finished loading.
     */
    public static void prefetchChildrenFromLoadedTemplate(StructureTemplate root, Version version) {
        if (!ENABLED || root == null || version == null) {
            return;
        }
        if (!(root instanceof StructureTemplatePrefetchAccess rootAccess)) {
            return;
        }
        List<PartialTile> jigsaws = rootAccess.vha$getLoadedJigsawTiles();
        if (jigsaws.isEmpty()) {
            return;
        }

        boolean recordTiming = VaultGenDiagnostics.isEnabled() || BootstrapDebugDiagnostics.enabled();
        long startNanos = recordTiming ? System.nanoTime() : 0L;
        int submitted = 0;
        int skippedLargePools = 0;

        try {
            Set<TemplatePool> visitedPoolsForTemplate = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<StructureTemplate> seenTemplates = Collections.newSetFromMap(new IdentityHashMap<>());

            for (int i = 0, n = jigsaws.size(); i < n && submitted < MAX_PREFETCH_PER_TEMPLATE; i++) {
                PartialTile tile = jigsaws.get(i);
                if (tile == null || tile.getEntity() == null) {
                    continue;
                }
                Optional<CompoundTag> tagOpt = tile.getEntity().asWhole();
                if (tagOpt.isEmpty()) {
                    continue;
                }
                CompoundTag tag = tagOpt.get();
                if (!tag.contains("pool", 8)) {
                    continue;
                }
                ResourceLocation poolId = ResourceLocation.tryParse(tag.getString("pool"));
                if (poolId == null) {
                    continue;
                }
                TemplatePoolKey poolKey = VaultRegistry.TEMPLATE_POOL.getKey(poolId);
                if (poolKey == null) {
                    continue;
                }
                TemplatePool pool = poolKey.get(version);
                if (pool == null || !visitedPoolsForTemplate.add(pool)) {
                    continue;
                }

                List<StructureTemplate> candidates = new ArrayList<>(MAX_POOL_LEAVES);
                Set<TemplatePool> walkVisited = Collections.newSetFromMap(new IdentityHashMap<>());
                if (!collectSmallPoolTemplates(pool, version, 0, walkVisited, candidates)) {
                    skippedLargePools++;
                    continue;
                }

                for (int j = 0, m = candidates.size(); j < m && submitted < MAX_PREFETCH_PER_TEMPLATE; j++) {
                    StructureTemplate child = candidates.get(j);
                    if (child instanceof StructureTemplatePrefetchAccess childAccess
                            && !childAccess.vha$isInitializationStarted()
                            && seenTemplates.add(child)) {
                        childAccess.vha$prefetchAsync();
                        submitted++;
                    }
                }
            }
        } catch (RuntimeException failure) {
            LOGGER.debug("Jigsaw child template prefetch skipped cleanly after runtime exception", failure);
        } finally {
            if (startNanos != 0L && (submitted > 0 || skippedLargePools > 0)) {
                VaultGenDiagnostics.recordJigsawPrefetch(submitted, skippedLargePools, System.nanoTime() - startNanos);
            }
        }
    }

    /**
     * Collects unique {@link StructureTemplate} leaves from {@code pool}. Returns {@code false}
     * immediately if the pool exceeds {@link #MAX_POOL_LEAVES} unique templates.
     */
    private static boolean collectSmallPoolTemplates(
            TemplatePool pool,
            Version version,
            int depth,
            Set<TemplatePool> visitedPools,
            List<StructureTemplate> out) {
        if (pool == null || depth > MAX_INDIRECT_DEPTH || !visitedPools.add(pool)) {
            return true;
        }
        boolean[] withinCap = new boolean[]{true};
        pool.iterate(entry -> {
            if (!withinCap[0]) {
                return false;
            }
            if (entry instanceof DirectTemplateEntry direct) {
                TemplateKey key = direct.getTemplate();
                if (key != null) {
                    Template template = key.get(version);
                    if (template instanceof StructureTemplate st && !containsIdentity(out, st)) {
                        if (out.size() >= MAX_POOL_LEAVES) {
                            withinCap[0] = false;
                            return false;
                        }
                        out.add(st);
                    }
                }
            } else if (entry instanceof IndirectTemplateEntry indirect) {
                if (depth >= MAX_INDIRECT_DEPTH) {
                    return true;
                }
                TemplatePoolKey refKey = indirect.getReference();
                if (refKey != null) {
                    TemplatePool refPool = refKey.get(version);
                    if (refPool != null && !collectSmallPoolTemplates(refPool, version, depth + 1, visitedPools, out)) {
                        withinCap[0] = false;
                        return false;
                    }
                }
            }
            return withinCap[0];
        });
        return withinCap[0];
    }

    private static boolean containsIdentity(List<StructureTemplate> list, StructureTemplate target) {
        for (int i = 0, n = list.size(); i < n; i++) {
            if (list.get(i) == target) {
                return true;
            }
        }
        return false;
    }
}
