package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import iskallia.vault.core.util.Mat4i;
import iskallia.vault.core.util.RotateMirror;
import iskallia.vault.core.util.Vec4i;
import iskallia.vault.core.world.data.tile.PartialBlockState;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.processor.ProcessorContext;
import iskallia.vault.core.world.processor.tile.TransformTileProcessor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates the 8 temporary {@link Vec4i} allocations per rotated/mirrored tile inside
 * {@link TransformTileProcessor#process(PartialTile, ProcessorContext)} by caching the 12
 * primitive integer matrix components and {@link Rotation}/{@link Mirror} values at construction.
 */
@Mixin(value = TransformTileProcessor.class, remap = false)
public abstract class TransformTileProcessorFastMixin {
    @Unique
    private boolean vha$identityOrientation;

    @Unique
    private boolean vha$zeroTranslation;

    @Unique
    private Rotation vha$rotation;

    @Unique
    private Mirror vha$mirror;

    @Unique
    private int vha$ax;

    @Unique
    private int vha$ay;

    @Unique
    private int vha$az;

    @Unique
    private int vha$bx;

    @Unique
    private int vha$by;

    @Unique
    private int vha$bz;

    @Unique
    private int vha$cx;

    @Unique
    private int vha$cy;

    @Unique
    private int vha$cz;

    @Unique
    private int vha$dx;

    @Unique
    private int vha$dy;

    @Unique
    private int vha$dz;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void vha$cacheMatrix(RotateMirror rotateMirror, Mat4i positionTransform, CallbackInfo ci) {
        Rotation rot = rotateMirror.rotation();
        Mirror mir = rotateMirror.mirror();
        this.vha$rotation = rot;
        this.vha$mirror = mir;
        this.vha$identityOrientation = (mir == Mirror.NONE && rot == Rotation.NONE);

        Vec4i a = positionTransform.a();
        Vec4i b = positionTransform.b();
        Vec4i c = positionTransform.c();
        Vec4i d = positionTransform.d();

        this.vha$ax = a.x();
        this.vha$ay = a.y();
        this.vha$az = a.z();
        this.vha$bx = b.x();
        this.vha$by = b.y();
        this.vha$bz = b.z();
        this.vha$cx = c.x();
        this.vha$cy = c.y();
        this.vha$cz = c.z();
        this.vha$dx = d.x();
        this.vha$dy = d.y();
        this.vha$dz = d.z();
        this.vha$zeroTranslation = (this.vha$dx == 0 && this.vha$dy == 0 && this.vha$dz == 0);
    }

    @Inject(
            method = "process(Liskallia/vault/core/world/data/tile/PartialTile;Liskallia/vault/core/world/processor/ProcessorContext;)Liskallia/vault/core/world/data/tile/PartialTile;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void vha$processPrimitive(
            PartialTile tile,
            ProcessorContext context,
            CallbackInfoReturnable<PartialTile> cir) {
        if (tile == null) {
            cir.setReturnValue(null);
            return;
        }
        if (this.vha$identityOrientation) {
            BlockPos pos = tile.getPos();
            if (!(this.vha$zeroTranslation && pos.getClass() == BlockPos.class)) {
                tile.setPos(new BlockPos(pos.getX() + this.vha$dx, pos.getY() + this.vha$dy, pos.getZ() + this.vha$dz));
            }
            cir.setReturnValue(tile);
            return;
        }

        PartialBlockState state = tile.getState();
        if (this.vha$rotation != Rotation.NONE) {
            state.rotate(this.vha$rotation);
        }
        if (this.vha$mirror != Mirror.NONE) {
            state.mirror(this.vha$mirror);
        }
        tile.setState(state);

        BlockPos pos = tile.getPos();
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();
        int nx = px * this.vha$ax + py * this.vha$bx + pz * this.vha$cx + this.vha$dx;
        int ny = px * this.vha$ay + py * this.vha$by + pz * this.vha$cy + this.vha$dy;
        int nz = px * this.vha$az + py * this.vha$bz + pz * this.vha$cz + this.vha$dz;
        tile.setPos(new BlockPos(nx, ny, nz));
        cir.setReturnValue(tile);
    }
}
