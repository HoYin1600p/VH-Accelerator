package dev.hoyin1600p.vhaccelerator.mixin.worldgen;

import dev.hoyin1600p.vhaccelerator.worldgen.ColumnCacheableSampler;
import dev.hoyin1600p.vhaccelerator.worldgen.MemoizingDensityVisitor;
import dev.hoyin1600p.vhaccelerator.worldgen.WorldgenOptMetrics;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Memoizes shared {@code HolderHolder} and {@code Marker} subtrees across all
 * {@code mapAll(this::wrap)} calls made by a {@link NoiseChunk}, and activates
 * the per-column 2D cache on the chunk-local {@link Climate.Sampler} returned
 * by {@code cachedClimateSampler}.
 */
@Mixin(NoiseChunk.class)
public abstract class NoiseChunkWorldgenMixin {
    @Shadow
    protected abstract DensityFunction wrap(DensityFunction unwrapped);

    @Unique
    private MemoizingDensityVisitor vha$memoVisitor;

    @Unique
    private DensityFunction vha$mapAllMemoized(
            DensityFunction function,
            DensityFunction.Visitor ignoredOriginalVisitor
    ) {
        MemoizingDensityVisitor visitor = this.vha$memoVisitor;
        if (visitor == null) {
            visitor = new MemoizingDensityVisitor(this::wrap);
            this.vha$memoVisitor = visitor;
        }
        return function.mapAll(visitor);
    }

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/DensityFunction;"
                            + "mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)"
                            + "Lnet/minecraft/world/level/levelgen/DensityFunction;"
            )
    )
    private DensityFunction vha$memoizeInitMapAll(
            DensityFunction function,
            DensityFunction.Visitor originalVisitor
    ) {
        return vha$mapAllMemoized(function, originalVisitor);
    }

    @Redirect(
            method = "cachedClimateSampler(Lnet/minecraft/world/level/levelgen/NoiseRouter;)"
                    + "Lnet/minecraft/world/level/biome/Climate$Sampler;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/DensityFunction;"
                            + "mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)"
                            + "Lnet/minecraft/world/level/levelgen/DensityFunction;"
            )
    )
    private DensityFunction vha$memoizeClimateMapAll(
            DensityFunction function,
            DensityFunction.Visitor originalVisitor
    ) {
        return vha$mapAllMemoized(function, originalVisitor);
    }

    @Inject(
            method = "cachedClimateSampler(Lnet/minecraft/world/level/levelgen/NoiseRouter;)"
                    + "Lnet/minecraft/world/level/biome/Climate$Sampler;",
            at = @At("RETURN")
    )
    private void vha$enableColumnCacheOnSampler(CallbackInfoReturnable<Climate.Sampler> cir) {
        Climate.Sampler sampler = cir.getReturnValue();
        if (sampler != null) {
            ((ColumnCacheableSampler) (Object) sampler).vha$enableColumnCache();
        }
        MemoizingDensityVisitor visitor = this.vha$memoVisitor;
        if (visitor != null) {
            WorldgenOptMetrics.recordNoiseChunkMemoHits(visitor.drainHits());
        }
    }
}
