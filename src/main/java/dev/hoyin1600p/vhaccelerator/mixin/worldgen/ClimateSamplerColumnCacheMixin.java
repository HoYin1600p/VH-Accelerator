package dev.hoyin1600p.vhaccelerator.mixin.worldgen;

import dev.hoyin1600p.vhaccelerator.worldgen.ColumnCacheableSampler;
import dev.hoyin1600p.vhaccelerator.worldgen.HeightInvariance;
import dev.hoyin1600p.vhaccelerator.worldgen.MutableFunctionContext;
import dev.hoyin1600p.vhaccelerator.worldgen.WorldgenOptMetrics;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches height-invariant (2D) {@link Climate.Sampler} channels per
 * {@code (quartX, quartZ)} column on chunk-local samplers created by
 * {@code NoiseChunk.cachedClimateSampler}, and reuses a single mutable
 * {@link DensityFunction.FunctionContext} instead of allocating per quart-Y.
 */
@Mixin(Climate.Sampler.class)
public final class ClimateSamplerColumnCacheMixin implements ColumnCacheableSampler {
    @Shadow
    @Final
    private DensityFunction temperature;

    @Shadow
    @Final
    private DensityFunction humidity;

    @Shadow
    @Final
    private DensityFunction continentalness;

    @Shadow
    @Final
    private DensityFunction erosion;

    @Shadow
    @Final
    private DensityFunction depth;

    @Shadow
    @Final
    private DensityFunction weirdness;

    @Unique
    private boolean vha$columnCacheEnabled;

    @Unique
    private Thread vha$ownerThread;

    @Unique
    private int vha$invariantMask;

    @Unique
    private boolean vha$hasCachedColumn;

    @Unique
    private int vha$cachedQuartX;

    @Unique
    private int vha$cachedQuartZ;

    @Unique
    private float vha$cachedTemp;

    @Unique
    private float vha$cachedHumid;

    @Unique
    private float vha$cachedCont;

    @Unique
    private float vha$cachedEros;

    @Unique
    private float vha$cachedDepth;

    @Unique
    private float vha$cachedWeird;

    @Unique
    private MutableFunctionContext vha$reusableContext;

    @Override
    public void vha$enableColumnCache() {
        int mask = HeightInvariance.computeMask(
                this.temperature,
                this.humidity,
                this.continentalness,
                this.erosion,
                this.depth,
                this.weirdness
        );
        if (mask == 0) {
            return;
        }
        this.vha$invariantMask = mask;
        this.vha$ownerThread = Thread.currentThread();
        this.vha$reusableContext = new MutableFunctionContext();
        this.vha$columnCacheEnabled = true;
        WorldgenOptMetrics.recordColumnSamplerEnabled(mask);
    }

    @Inject(
            method = "sample(III)Lnet/minecraft/world/level/biome/Climate$TargetPoint;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void vha$sampleWithColumnCache(
            int quartX,
            int quartY,
            int quartZ,
            CallbackInfoReturnable<Climate.TargetPoint> cir
    ) {
        if (!this.vha$columnCacheEnabled || Thread.currentThread() != this.vha$ownerThread) {
            return;
        }
        MutableFunctionContext ctx = this.vha$reusableContext;
        ctx.set(QuartPos.toBlock(quartX), QuartPos.toBlock(quartY), QuartPos.toBlock(quartZ));
        int mask = this.vha$invariantMask;

        if (this.vha$hasCachedColumn
                && quartX == this.vha$cachedQuartX
                && quartZ == this.vha$cachedQuartZ) {
            float t = (mask & HeightInvariance.BIT_TEMPERATURE) != 0
                    ? this.vha$cachedTemp : (float) this.temperature.compute(ctx);
            float h = (mask & HeightInvariance.BIT_HUMIDITY) != 0
                    ? this.vha$cachedHumid : (float) this.humidity.compute(ctx);
            float c = (mask & HeightInvariance.BIT_CONTINENTALNESS) != 0
                    ? this.vha$cachedCont : (float) this.continentalness.compute(ctx);
            float e = (mask & HeightInvariance.BIT_EROSION) != 0
                    ? this.vha$cachedEros : (float) this.erosion.compute(ctx);
            float d = (mask & HeightInvariance.BIT_DEPTH) != 0
                    ? this.vha$cachedDepth : (float) this.depth.compute(ctx);
            float w = (mask & HeightInvariance.BIT_WEIRDNESS) != 0
                    ? this.vha$cachedWeird : (float) this.weirdness.compute(ctx);
            cir.setReturnValue(Climate.target(t, h, c, e, d, w));
            return;
        }

        float t = (float) this.temperature.compute(ctx);
        float h = (float) this.humidity.compute(ctx);
        float c = (float) this.continentalness.compute(ctx);
        float e = (float) this.erosion.compute(ctx);
        float d = (float) this.depth.compute(ctx);
        float w = (float) this.weirdness.compute(ctx);

        this.vha$cachedQuartX = quartX;
        this.vha$cachedQuartZ = quartZ;
        this.vha$cachedTemp = t;
        this.vha$cachedHumid = h;
        this.vha$cachedCont = c;
        this.vha$cachedEros = e;
        this.vha$cachedDepth = d;
        this.vha$cachedWeird = w;
        this.vha$hasCachedColumn = true;
        cir.setReturnValue(Climate.target(t, h, c, e, d, w));
    }
}
