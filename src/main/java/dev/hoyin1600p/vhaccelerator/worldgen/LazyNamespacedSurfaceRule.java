package dev.hoyin1600p.vhaccelerator.worldgen;

import dev.hoyin1600p.vhaccelerator.mixin.worldgen.SurfaceRulesContextBiomeAccessor;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Drop-in replacement for TerraBlender's {@code NamespacedSurfaceRuleSource.NamespacedRule}.
 * <ul>
 *   <li>Compiles each namespace's {@link SurfaceRules.RuleSource} lazily on first
 *       actual biome encounter in the chunk instead of eagerly compiling every
 *       registered mod's rule tree on every chunk.</li>
 *   <li>Caches the last {@code (Holder<Biome>, SurfaceRule)} pair by reference
 *       identity ({@code ==}) so consecutive blocks in a column avoid allocating
 *       {@code Holder.is} predicate lambdas, unwrapping {@code Optional}, and
 *       hashing the namespace string twice per block.</li>
 *   <li>Preserves 100% exact semantics across Voronoi chunk-edge biome borders.</li>
 * </ul>
 */
public final class LazyNamespacedSurfaceRule implements SurfaceRules.SurfaceRule {
    private static final SurfaceRules.SurfaceRule NO_NAMESPACE_RULE = (x, y, z) -> null;

    private final SurfaceRules.Context context;
    private final Supplier<Holder<Biome>> overrideBiomeSupplier;
    private final SurfaceRules.RuleSource baseSource;
    private final Map<String, SurfaceRules.RuleSource> sources;
    private final Map<String, SurfaceRules.SurfaceRule> compiledRules;

    private SurfaceRules.SurfaceRule baseRule;
    private Holder<Biome> lastBiome;
    private SurfaceRules.SurfaceRule lastNamespaceRule;

    public LazyNamespacedSurfaceRule(
            SurfaceRules.Context context,
            SurfaceRules.RuleSource baseSource,
            Map<String, SurfaceRules.RuleSource> sources
    ) {
        this(null, context, baseSource, sources);
    }

    LazyNamespacedSurfaceRule(
            Supplier<Holder<Biome>> overrideBiomeSupplier,
            SurfaceRules.Context context,
            SurfaceRules.RuleSource baseSource,
            Map<String, SurfaceRules.RuleSource> sources
    ) {
        this.overrideBiomeSupplier = overrideBiomeSupplier;
        this.context = context;
        this.baseSource = baseSource;
        this.sources = sources;
        this.compiledRules = new HashMap<>(4);
        WorldgenOptMetrics.recordTerraBlenderRuleCreated(sources != null ? sources.size() : 0);
    }

    @Nullable
    @Override
    public BlockState tryApply(int x, int y, int z) {
        Supplier<Holder<Biome>> biomeSupplier = this.overrideBiomeSupplier != null
                ? this.overrideBiomeSupplier
                : ((SurfaceRulesContextBiomeAccessor) (Object) this.context).vha$biome();
        Holder<Biome> biome = biomeSupplier.get();

        SurfaceRules.SurfaceRule nsRule;
        if (biome == this.lastBiome) {
            nsRule = this.lastNamespaceRule;
        } else {
            nsRule = resolveNamespaceRule(biome);
            this.lastBiome = biome;
            this.lastNamespaceRule = nsRule;
        }

        BlockState state = null;
        if (nsRule != null && nsRule != NO_NAMESPACE_RULE) {
            state = nsRule.tryApply(x, y, z);
        }
        if (state == null) {
            SurfaceRules.SurfaceRule base = this.baseRule;
            if (base == null) {
                base = this.baseSource.apply(this.context);
                this.baseRule = base;
            }
            state = base.tryApply(x, y, z);
        }
        return state;
    }

    private SurfaceRules.SurfaceRule resolveNamespaceRule(Holder<Biome> biome) {
        if (biome == null || this.sources == null || this.sources.isEmpty()) {
            return NO_NAMESPACE_RULE;
        }
        Optional<ResourceKey<Biome>> keyOpt = biome.unwrapKey();
        if (keyOpt.isEmpty()) {
            return NO_NAMESPACE_RULE;
        }
        String namespace = keyOpt.get().location().getNamespace();
        SurfaceRules.SurfaceRule compiled = this.compiledRules.get(namespace);
        if (compiled != null) {
            return compiled;
        }
        SurfaceRules.RuleSource source = this.sources.get(namespace);
        if (source == null) {
            this.compiledRules.put(namespace, NO_NAMESPACE_RULE);
            return NO_NAMESPACE_RULE;
        }
        SurfaceRules.SurfaceRule built = source.apply(this.context);
        SurfaceRules.SurfaceRule stored = built != null ? built : NO_NAMESPACE_RULE;
        this.compiledRules.put(namespace, stored);
        WorldgenOptMetrics.recordTerraBlenderNamespaceCompiled();
        return stored;
    }
}
