package dev.hoyin1600p.vhaccelerator.mixin.worldgen;

import dev.hoyin1600p.vhaccelerator.worldgen.HolderHolderView;
import dev.hoyin1600p.vhaccelerator.worldgen.MemoizingDensityVisitor;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Memoizes {@code DensityFunctions.HolderHolder.mapAll(Visitor)} results per
 * {@code NoiseChunk} when traversed by {@link MemoizingDensityVisitor}, and
 * exposes its backing {@link Holder} to {@code HeightInvariance}.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$HolderHolder")
public final class DensityHolderHolderMemoMixin implements HolderHolderView {
    @Shadow
    @Final
    private Holder<DensityFunction> function;

    @Override
    public Holder<DensityFunction> vha$function() {
        return this.function;
    }

    @Inject(
            method = "mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)"
                    + "Lnet/minecraft/world/level/levelgen/DensityFunction;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void vha$checkMemoHead(
            DensityFunction.Visitor visitor,
            CallbackInfoReturnable<DensityFunction> cir
    ) {
        if (visitor instanceof MemoizingDensityVisitor memo) {
            DensityFunction cached = memo.getMapped((DensityFunction) (Object) this);
            if (cached != null) {
                cir.setReturnValue(cached);
            }
        }
    }

    @Inject(
            method = "mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)"
                    + "Lnet/minecraft/world/level/levelgen/DensityFunction;",
            at = @At("RETURN")
    )
    private void vha$storeMemoReturn(
            DensityFunction.Visitor visitor,
            CallbackInfoReturnable<DensityFunction> cir
    ) {
        if (visitor instanceof MemoizingDensityVisitor memo) {
            memo.putMapped((DensityFunction) (Object) this, cir.getReturnValue());
        }
    }
}
