package dev.hoyin1600p.vhaccelerator.mixin.structgen;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.hoyin1600p.vhaccelerator.worldgen.BoxOctree;
import dev.hoyin1600p.vhaccelerator.worldgen.StructureAndChunkGenMetrics;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureManager;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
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

    // Per tryPlacingChildren call, used to reject rigid children of an already blocked jigsaw.
    @Unique
    private boolean vha$parentRigid;
    @Unique
    private boolean vha$candidateRigid;
    @Unique
    private boolean vha$targetInParent;
    @Unique
    private Vec3i vha$target;
    @Unique
    private Boolean vha$targetBlocked;
    @Unique
    private VoxelShape vha$innerFree;
    @Unique
    private VoxelShape vha$outerFree;

    @Inject(method = "tryPlacingChildren", at = @At("HEAD"))
    private void vha$resetBlockedJigsawState(
            PoolElementStructurePiece piece,
            MutableObject<VoxelShape> free,
            int depth,
            boolean useExpansionHack,
            LevelHeightAccessor level,
            CallbackInfo ci
    ) {
        this.vha$parentRigid = VHAcceleratorConfig.COMMON_SPEC.isLoaded()
                && VHAcceleratorConfig.commonOptimizationsEnabled()
                && piece.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
        this.vha$candidateRigid = false;
        this.vha$target = null;
        this.vha$innerFree = null;
        this.vha$outerFree = free == null ? null : free.getValue();
    }

    @Redirect(
            method = "tryPlacingChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;isInside(Lnet/minecraft/core/Vec3i;)Z"
            ),
            require = 0
    )
    private boolean vha$noteJigsawTarget(BoundingBox parentBox, Vec3i target) {
        boolean inside = parentBox.isInside(target);
        this.vha$target = target;
        this.vha$targetInParent = inside;
        this.vha$targetBlocked = null;
        return inside;
    }

    @Redirect(
            method = "tryPlacingChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructurePoolElement;getShuffledJigsawBlocks(Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureManager;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Rotation;Ljava/util/Random;)Ljava/util/List;",
                    ordinal = 1
            ),
            require = 0
    )
    private List<StructureTemplate.StructureBlockInfo> vha$noteCandidate(
            StructurePoolElement candidate,
            StructureManager structureManager,
            BlockPos origin,
            Rotation rotation,
            Random random
    ) {
        // Restrict early skip to vanilla pool elements whose boxes always cover their jigsaws.
        String cls = candidate.getClass().getName();
        boolean vanillaElement = cls.startsWith("net.minecraft.world.level.levelgen.structure.pools.");
        this.vha$candidateRigid = vanillaElement
                && candidate.getProjection() == StructureTemplatePool.Projection.RIGID;
        return candidate.getShuffledJigsawBlocks(structureManager, origin, rotation, random);
    }

    /**
     * A rigid child of a rigid parent always covers the jigsaw's target block, so if that
     * block is not free every such candidate fails the later collision test. Rejecting it
     * here skips that work without changing the random sequence or the layout.
     */
    @Redirect(
            method = "tryPlacingChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/JigsawBlock;canAttach(Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate$StructureBlockInfo;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate$StructureBlockInfo;)Z"
            ),
            require = 0
    )
    private boolean vha$skipBlockedRigidJigsaw(
            StructureTemplate.StructureBlockInfo parent,
            StructureTemplate.StructureBlockInfo child
    ) {
        return JigsawBlock.canAttach(parent, child) && !this.vha$rigidTargetBlocked();
    }

    @Unique
    private boolean vha$rigidTargetBlocked() {
        if (!this.vha$parentRigid || !this.vha$candidateRigid || this.vha$target == null) {
            return false;
        }
        if (this.vha$targetBlocked == null) {
            VoxelShape freeShape = this.vha$targetInParent ? this.vha$innerFree : this.vha$outerFree;
            BoxOctree octree = freeShape == null ? null : this.vha$octrees.get(freeShape);
            if (octree == null) {
                return false;
            }
            int x = this.vha$target.getX();
            int y = this.vha$target.getY();
            int z = this.vha$target.getZ();
            this.vha$targetBlocked = octree.isOutsideOrIntersects(
                    new AABB(x, y, z, x + 1, y + 1, z + 1).deflate(0.25D));
        }
        return this.vha$targetBlocked;
    }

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
        this.vha$innerFree = shape;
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
