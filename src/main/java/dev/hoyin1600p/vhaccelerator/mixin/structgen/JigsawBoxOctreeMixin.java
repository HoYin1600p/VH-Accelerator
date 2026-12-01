package dev.hoyin1600p.vhaccelerator.mixin.structgen;

import dev.hoyin1600p.vhaccelerator.worldgen.BoxOctree;
import dev.hoyin1600p.vhaccelerator.worldgen.StructureAndChunkGenMetrics;
import java.util.IdentityHashMap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla's O(N^3) {@link VoxelShape} boolean carving in
 * {@code JigsawPlacement$Placer} with a flat-array {@link BoxOctree} (Structure Layout
 * Optimizer algorithm), yielding identical structure layouts orders of magnitude faster.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
public abstract class JigsawBoxOctreeMixin {
    @Unique
    private final IdentityHashMap<VoxelShape, BoxOctree> vha$octrees = new IdentityHashMap<>(4);

    @Inject(method = "tryPlacingChildren", at = @At("HEAD"))
    private void vha$seedRootOctree(
            PoolElementStructurePiece piece,
            MutableObject<VoxelShape> free,
            int depth,
            boolean useExpansionHack,
            LevelHeightAccessor level,
            CallbackInfo ci
    ) {
        if (depth != 0 || free == null) {
            return;
        }
        VoxelShape rootShape = free.getValue();
        if (rootShape == null || this.vha$octrees.containsKey(rootShape)) {
            return;
        }
        if (rootShape == Shapes.INFINITY) {
            this.vha$octrees.put(rootShape, BoxOctree.unbounded());
            StructureAndChunkGenMetrics.recordOctreeCreated();
            return;
        }
        if (rootShape.isEmpty()) {
            return;
        }
        AABB outer = rootShape.bounds();
        AABB start = AABB.of(piece.getBoundingBox());
        if (outer.minX < start.minX && outer.maxX > start.maxX
                && outer.minY < start.minY && outer.maxY > start.maxY
                && outer.minZ < start.minZ && outer.maxZ > start.maxZ) {
            BoxOctree octree = new BoxOctree(outer);
            octree.addBox(start);
            this.vha$octrees.put(rootShape, octree);
            StructureAndChunkGenMetrics.recordOctreeCreated();
        }
    }

    @Redirect(
            method = "tryPlacingChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/shapes/Shapes;create(Lnet/minecraft/world/phys/AABB;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
                    ordinal = 0
            )
    )
    private VoxelShape vha$seedInnerChildOctree(AABB parentBounds) {
        VoxelShape shape = Shapes.create(parentBounds);
        if (!shape.isEmpty() && shape != Shapes.block() && !this.vha$octrees.containsKey(shape)) {
            this.vha$octrees.put(shape, new BoxOctree(parentBounds));
            StructureAndChunkGenMetrics.recordOctreeCreated();
        }
        return shape;
    }

    @Redirect(
            method = "tryPlacingChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/shapes/Shapes;joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z"
            )
    )
    private boolean vha$queryOctreeIntersection(VoxelShape freeShape, VoxelShape candidateShape, BooleanOp op) {
        if (op == BooleanOp.ONLY_SECOND) {
            BoxOctree octree = this.vha$octrees.get(freeShape);
            if (octree != null) {
                StructureAndChunkGenMetrics.recordOctreeQuery();
                if (candidateShape.isEmpty()) {
                    return false;
                }
                return octree.isOutsideOrIntersects(candidateShape.bounds());
            }
        }
        return Shapes.joinIsNotEmpty(freeShape, candidateShape, op);
    }

    @Redirect(
            method = "tryPlacingChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/shapes/Shapes;joinUnoptimized(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
            )
    )
    private VoxelShape vha$carveOctreeBox(VoxelShape freeShape, VoxelShape placedShape, BooleanOp op) {
        if (op == BooleanOp.ONLY_FIRST) {
            BoxOctree octree = this.vha$octrees.get(freeShape);
            if (octree != null) {
                StructureAndChunkGenMetrics.recordOctreeCarve();
                if (!placedShape.isEmpty()) {
                    octree.addBox(placedShape.bounds());
                }
                return freeShape;
            }
        }
        return Shapes.joinUnoptimized(freeShape, placedShape, op);
    }
}
