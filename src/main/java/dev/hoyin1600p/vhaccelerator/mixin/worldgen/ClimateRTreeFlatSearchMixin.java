package dev.hoyin1600p.vhaccelerator.mixin.worldgen;

import dev.hoyin1600p.vhaccelerator.worldgen.FlatClimateTree;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lazily flattens {@link Climate.RTree} into a cache-friendly primitive array
 * layout on first standard search, eliminating {@code long[7]} allocations and
 * polymorphic node pointer chasing while preserving exact tie-breaking.
 */
@Mixin(Climate.RTree.class)
public final class ClimateRTreeFlatSearchMixin<T> {
    @Unique
    private volatile FlatClimateTree<T> vha$flatTree;

    @Unique
    private volatile boolean vha$flatTreeBuilt;

    @SuppressWarnings("unchecked")
    @Inject(
            method = "search(Lnet/minecraft/world/level/biome/Climate$TargetPoint;"
                    + "Lnet/minecraft/world/level/biome/Climate$DistanceMetric;)Ljava/lang/Object;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void vha$searchFlat(
            Climate.TargetPoint target,
            @Coerce Object distanceMetric,
            CallbackInfoReturnable<T> cir
    ) {
        if (!FlatClimateTree.isStandardDistanceMetric(distanceMetric)) {
            return;
        }
        FlatClimateTree<T> flat = this.vha$flatTree;
        if (flat == null && !this.vha$flatTreeBuilt) {
            synchronized (this) {
                if (!this.vha$flatTreeBuilt) {
                    this.vha$flatTree = FlatClimateTree.fromTree((Climate.RTree<T>) (Object) this);
                    this.vha$flatTreeBuilt = true;
                }
                flat = this.vha$flatTree;
            }
        }
        if (flat != null) {
            cir.setReturnValue(flat.search(target));
        }
    }
}
