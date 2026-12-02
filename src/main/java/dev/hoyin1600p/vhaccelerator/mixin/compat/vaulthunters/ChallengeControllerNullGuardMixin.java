package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeControllerGuard;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import iskallia.vault.block.entity.challenge.ChallengeControllerBlockEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures {@link ChallengeControllerBlockEntity} always has a non-null {@code uuid} and
 * {@code curses} list even when constructed without a subsequent {@code load(CompoundTag)} call
 * (for example, when promoted from a {@code DUMMY} {@code ProtoChunk} block entity or placed
 * without NBT).
 *
 * <p>Class-level remapping stays enabled so {@code saveAdditional} remaps to vanilla SRG
 * {@code m_183515_}; Vault-owned fields and methods explicitly opt out of remapping, and
 * {@code curses} is initialized via a cached reflective lookup so older Vault builds predating
 * challenge curses never fail on a missing {@code @Shadow} field.</p>
 */
@Mixin(ChallengeControllerBlockEntity.class)
public abstract class ChallengeControllerNullGuardMixin {
    @Shadow(remap = false)
    protected UUID uuid;

    @Inject(method = "<init>", at = @At("TAIL"), remap = false, require = 0)
    private void vhaccelerator$initMissingFields(
            BlockEntityType<?> type,
            BlockPos pos,
            BlockState state,
            CallbackInfo ci) {
        if (!VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled()) {
            return;
        }
        // Silent initialization: normal chunk-loaded controllers immediately overwrite both fields
        // in load(CompoundTag), while unloaded/DUMMY controllers avoid null-UUID and null-curses NPEs.
        if (this.uuid == null) {
            this.uuid = UUID.randomUUID();
        }
        VaultChallengeControllerGuard.ensureControllerCursesInitialized(this, "<init>", pos, false);
    }

    @Inject(method = "onTick", at = @At("HEAD"), remap = false, require = 0)
    private void vhaccelerator$ensureNonNullBeforeTick(
            Level world,
            BlockPos pos,
            BlockState state,
            CallbackInfo ci) {
        if (!VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled()) {
            return;
        }
        if (this.uuid == null) {
            this.uuid = VaultChallengeControllerGuard.ensureUuid(null, "onTick", pos);
        }
        VaultChallengeControllerGuard.ensureControllerCursesInitialized(this, "onTick", pos, true);
    }

    @Inject(method = "saveAdditional", at = @At("HEAD"), require = 0)
    private void vhaccelerator$ensureNonNullBeforeSave(CompoundTag nbt, CallbackInfo ci) {
        if (!VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled()) {
            return;
        }
        BlockPos pos = ((BlockEntity) (Object) this).getBlockPos();
        if (this.uuid == null) {
            this.uuid = VaultChallengeControllerGuard.ensureUuid(null, "saveAdditional", pos);
        }
        VaultChallengeControllerGuard.ensureControllerCursesInitialized(this, "saveAdditional", pos, true);
    }
}
