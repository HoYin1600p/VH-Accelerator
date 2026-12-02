package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeControllerGuard;
import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import iskallia.vault.world.data.ChallengeData;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Guards {@link ChallengeData} map operations against {@code null} UUID keys (which otherwise throw
 * {@link NullPointerException} on Vault 3.22.0+'s {@code ConcurrentHashMap}), and upgrades older
 * Vault builds' plain {@code HashMap} to {@code ConcurrentHashMap} so parallel {@code VirtualWorld}
 * ticks cannot race on {@code ChallengeData.managers}.
 */
@Mixin(value = ChallengeData.class, remap = false)
public abstract class ChallengeDataNullKeyGuardMixin {
    @Shadow
    @Final
    @Mutable
    private Map<UUID, ChallengeManager> managers;

    @Unique
    private boolean vhaccelerator$upgradedToConcurrentMap;

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void vhaccelerator$upgradeManagersMap(CallbackInfo ci) {
        Map<UUID, ChallengeManager> upgraded =
                VaultChallengeControllerGuard.upgradeManagersMapIfNeeded(this.managers);
        if (upgraded != this.managers) {
            this.managers = upgraded;
            this.vhaccelerator$upgradedToConcurrentMap = true;
        }
    }

    @Inject(method = "contains", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$guardContainsNullUuid(UUID uuid, CallbackInfoReturnable<Boolean> cir) {
        if (uuid == null
                && VaultChallengeControllerGuard.shouldApplyNullGuard(this.vhaccelerator$upgradedToConcurrentMap)) {
            VaultChallengeControllerGuard.recordNullLookupBlocked("ChallengeData.contains");
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "get(Ljava/util/UUID;)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$guardGetNullUuid(
            UUID uuid,
            CallbackInfoReturnable<Optional<ChallengeManager>> cir) {
        if (uuid == null
                && VaultChallengeControllerGuard.shouldApplyNullGuard(this.vhaccelerator$upgradedToConcurrentMap)) {
            VaultChallengeControllerGuard.recordNullLookupBlocked("ChallengeData.get");
            cir.setReturnValue(Optional.empty());
        }
    }

    @Inject(method = "remove", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$guardRemoveNullUuid(UUID uuid, CallbackInfo ci) {
        if (uuid == null
                && VaultChallengeControllerGuard.shouldApplyNullGuard(this.vhaccelerator$upgradedToConcurrentMap)) {
            VaultChallengeControllerGuard.recordNullLookupBlocked("ChallengeData.remove");
            ci.cancel();
        }
    }

    @Inject(method = "add", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$guardAddNullManagerOrUuid(
            ServerLevel world,
            ChallengeManager manager,
            CallbackInfo ci) {
        if (!VaultChallengeControllerGuard.shouldApplyNullGuard(this.vhaccelerator$upgradedToConcurrentMap)) {
            return;
        }
        if (VaultChallengeControllerGuard.shouldSkipNullManagerAdd(manager)) {
            ci.cancel();
        }
    }
}
