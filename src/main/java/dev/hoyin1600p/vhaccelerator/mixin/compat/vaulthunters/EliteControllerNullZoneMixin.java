package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeControllerGuard;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import iskallia.vault.block.entity.challenge.EliteControllerBlockEntity;
import iskallia.vault.core.world.storage.BlockCuboid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards {@link EliteControllerBlockEntity#createManager()} against a {@code null} {@code zone}
 * field when the controller ticks without having been populated via {@code load(CompoundTag)},
 * passing {@code null} safely to {@code EliteChallengeManager.setZone} (matching all other Vault
 * challenge controllers).
 */
@Mixin(value = EliteControllerBlockEntity.class, remap = false)
public abstract class EliteControllerNullZoneMixin {
    @Redirect(
            method = "createManager()Liskallia/vault/core/vault/challenge/elite/EliteChallengeManager;",
            at = @At(
                    value = "INVOKE",
                    target = "Liskallia/vault/core/world/storage/BlockCuboid;rotate(Lnet/minecraft/world/level/block/Rotation;Lnet/minecraft/core/BlockPos;Z)Liskallia/vault/core/world/storage/BlockCuboid;"
            ),
            require = 0
    )
    private BlockCuboid vhaccelerator$guardNullZoneRotate(
            BlockCuboid zone,
            Rotation rotation,
            BlockPos pivot,
            boolean centered) {
        if (zone == null && VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled()) {
            VaultChallengeControllerGuard.recordNullEliteZoneSkipped(((BlockEntity) (Object) this).getBlockPos());
            return null;
        }
        return zone.rotate(rotation, pivot, centered);
    }

    @Redirect(
            method = "createManager()Liskallia/vault/core/vault/challenge/elite/EliteChallengeManager;",
            at = @At(
                    value = "INVOKE",
                    target = "Liskallia/vault/core/world/storage/BlockCuboid;offset(Lnet/minecraft/core/Vec3i;)Liskallia/vault/core/world/storage/BlockCuboid;"
            ),
            require = 0
    )
    private BlockCuboid vhaccelerator$guardNullZoneOffset(BlockCuboid zone, Vec3i offset) {
        if (zone == null && VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled()) {
            return null;
        }
        return zone.offset(offset);
    }
}
