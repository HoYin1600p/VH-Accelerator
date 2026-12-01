package dev.hoyin1600p.vhaccelerator.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.SurfaceRules;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class WorldgenOptimizationSupportTest {
    @BeforeAll
    static void fakeBootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        java.lang.reflect.Field guard =
                net.minecraft.server.Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
    }
    @BeforeEach
    void resetMetrics() {
        WorldgenOptMetrics.resetForTest();
    }

    @Test
    void classifiesHeightInvariantAndHeightDependentDensityFunctionsAccurately() {
        DensityFunction constant = DensityFunctions.constant(1.5);
        DensityFunction yGrad = DensityFunctions.yClampedGradient(-64, 320, 1.0, -1.0);
        DensityFunction clampedConst = constant.clamp(-1.0, 1.0);
        DensityFunction clampedY = yGrad.clamp(-1.0, 1.0);
        DensityFunction absConst = constant.abs();
        DensityFunction absY = yGrad.abs();
        DensityFunction flatMarked = DensityFunctions.flatCache(constant);
        DensityFunction add2d = DensityFunctions.add(constant, absConst);
        DensityFunction add3d = DensityFunctions.add(constant, yGrad);
        DensityFunction mulConst = DensityFunctions.mul(constant, DensityFunctions.constant(3.0));
        DensityFunction range2d = DensityFunctions.rangeChoice(constant, 0.0, 2.0, absConst, mulConst);
        DensityFunction range3d = DensityFunctions.rangeChoice(constant, 0.0, 2.0, absConst, yGrad);
        DensityFunction custom = new DensityFunction.SimpleFunction() {
            @Override
            public double compute(FunctionContext ctx) {
                return ctx.blockY();
            }

            @Override
            public double minValue() {
                return -64.0;
            }

            @Override
            public double maxValue() {
                return 320.0;
            }

            @Override
            public Codec<? extends DensityFunction> codec() {
                return Codec.unit(this);
            }
        };

        assertTrue(HeightInvariance.isHeightInvariant(constant));
        assertTrue(HeightInvariance.isHeightInvariant(clampedConst));
        assertTrue(HeightInvariance.isHeightInvariant(absConst));
        assertTrue(HeightInvariance.isHeightInvariant(flatMarked));
        assertTrue(HeightInvariance.isHeightInvariant(add2d));
        assertTrue(HeightInvariance.isHeightInvariant(mulConst));
        assertTrue(HeightInvariance.isHeightInvariant(range2d));

        assertFalse(HeightInvariance.isHeightInvariant(yGrad));
        assertFalse(HeightInvariance.isHeightInvariant(clampedY));
        assertFalse(HeightInvariance.isHeightInvariant(absY));
        assertFalse(HeightInvariance.isHeightInvariant(add3d));
        assertFalse(HeightInvariance.isHeightInvariant(range3d));
        assertFalse(HeightInvariance.isHeightInvariant(custom));

        int mask = HeightInvariance.computeMask(
                constant, clampedConst, absConst, flatMarked, yGrad, constant
        );
        int expectedMask = HeightInvariance.BIT_TEMPERATURE
                | HeightInvariance.BIT_HUMIDITY
                | HeightInvariance.BIT_CONTINENTALNESS
                | HeightInvariance.BIT_EROSION
                | HeightInvariance.BIT_WEIRDNESS;
        assertEquals(expectedMask, mask);
        assertEquals(5, Integer.bitCount(mask));
    }

    @Test
    void memoizingDensityVisitorCachesByIdentityAndDrainsHitCount() {
        DensityFunction key = DensityFunctions.constant(2.0);
        DensityFunction mapped = DensityFunctions.constant(4.0);
        MemoizingDensityVisitor visitor = new MemoizingDensityVisitor(fn -> fn);

        assertNull(visitor.getMapped(key));
        visitor.putMapped(key, mapped);
        assertSame(mapped, visitor.getMapped(key));
        assertSame(mapped, visitor.getMapped(key));
        assertEquals(2, visitor.drainHits());
        assertEquals(0, visitor.drainHits());
    }

    @Test
    void lazyNamespacedSurfaceRuleCompilesOnlyEncounteredNamespacesAndFallsBackToBase() {
        AtomicInteger baseCompiles = new AtomicInteger();
        AtomicInteger bygCompiles = new AtomicInteger();
        AtomicInteger bopCompiles = new AtomicInteger();
        AtomicInteger baseApplies = new AtomicInteger();
        AtomicInteger bygApplies = new AtomicInteger();

        SurfaceRules.RuleSource baseSource = new StubRuleSource(ctx -> {
            baseCompiles.incrementAndGet();
            return (x, y, z) -> {
                baseApplies.incrementAndGet();
                return null;
            };
        });
        SurfaceRules.RuleSource bygSource = new StubRuleSource(ctx -> {
            bygCompiles.incrementAndGet();
            return (x, y, z) -> {
                bygApplies.incrementAndGet();
                return null;
            };
        });
        SurfaceRules.RuleSource bopSource = new StubRuleSource(ctx -> {
            bopCompiles.incrementAndGet();
            return (x, y, z) -> null;
        });

        ResourceKey<Registry<Biome>> biomeReg =
                ResourceKey.createRegistryKey(new ResourceLocation("minecraft", "worldgen/biome"));
        Holder<Biome> vanillaBiome = stubBiomeHolder(
                ResourceKey.create(biomeReg, new ResourceLocation("minecraft", "plains")));
        Holder<Biome> bygBiome = stubBiomeHolder(
                ResourceKey.create(biomeReg, new ResourceLocation("byg", "redwood_thicket")));

        AtomicReference<Holder<Biome>> currentBiome = new AtomicReference<>(vanillaBiome);
        LazyNamespacedSurfaceRule rule = new LazyNamespacedSurfaceRule(
                currentBiome::get,
                null,
                baseSource,
                Map.of("byg", bygSource, "biomesoplenty", bopSource)
        );

        // Vanilla biome blocks: neither byg nor biomesoplenty compiles.
        assertNull(rule.tryApply(0, 64, 0));
        assertNull(rule.tryApply(0, 63, 0));
        assertEquals(1, baseCompiles.get());
        assertEquals(2, baseApplies.get());
        assertEquals(0, bygCompiles.get());
        assertEquals(0, bopCompiles.get());

        // Switching to a BYG biome lazily compiles ONLY byg, never biomesoplenty.
        currentBiome.set(bygBiome);
        assertNull(rule.tryApply(1, 64, 1));
        assertNull(rule.tryApply(1, 63, 1));
        assertEquals(1, bygCompiles.get());
        assertEquals(2, bygApplies.get());
        assertEquals(0, bopCompiles.get());
        assertEquals(1L, WorldgenOptMetrics.terraBlenderRulesCreated());
        assertEquals(1L, WorldgenOptMetrics.terraBlenderNamespacesCompiled());
    }

    private record StubRuleSource(
            java.util.function.Function<SurfaceRules.Context, SurfaceRules.SurfaceRule> factory
    ) implements SurfaceRules.RuleSource {
        @Override
        public Codec<? extends SurfaceRules.RuleSource> codec() {
            return Codec.unit(this);
        }

        @Override
        public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {
            return factory.apply(context);
        }
    }

    private static Holder<Biome> stubBiomeHolder(ResourceKey<Biome> key) {
        return new Holder<>() {
            @Override public Biome value() { return null; }
            @Override public boolean isBound() { return true; }
            @Override public boolean is(ResourceLocation id) { return key.location().equals(id); }
            @Override public boolean is(ResourceKey<Biome> other) { return key.equals(other); }
            @Override public boolean is(Predicate<ResourceKey<Biome>> pred) { return pred.test(key); }
            @Override public boolean is(TagKey<Biome> tag) { return false; }
            @Override public Stream<TagKey<Biome>> tags() { return Stream.empty(); }
            @Override public Either<ResourceKey<Biome>, Biome> unwrap() { return Either.left(key); }
            @Override public Optional<ResourceKey<Biome>> unwrapKey() { return Optional.of(key); }
            @Override public Kind kind() { return Kind.REFERENCE; }
            @Override public boolean isValidInRegistry(Registry<Biome> reg) { return true; }
        };
    }
}
