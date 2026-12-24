package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.ChallengeDataManagersAccess;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadGuard;
import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import iskallia.vault.world.data.ChallengeData;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.server.ServerStartingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purges orphaned {@link ChallengeManager} entries for missing or deleting Vault dimensions
 * before {@link ChallengeData#onServerStart} attaches them, refuses to add new managers to
 * inactive/deleting worlds, and exposes the {@code managers} map through the non-mixin
 * {@link ChallengeDataManagersAccess} duck interface.
 *
 * <p>{@link ChallengeDataServerStartGuardMixin} owns the {@code onServerStart}
 * {@code Map.forEach} redirect.</p>
 */
@Mixin(value = ChallengeData.class, remap = false)
public abstract class ChallengeDataUnloadGuardMixin implements ChallengeDataManagersAccess {
    @Shadow
    private Map<UUID, ChallengeManager> managers;

    @Override
    public Map<UUID, ChallengeManager> vhaccelerator$getChallengeManagers() {
        return this.managers;
    }

    @Inject(method = "onServerStart", at = @At("HEAD"), require = 0)
    private static void vhaccelerator$purgeStaleManagersBeforeAttach(
            ServerStartingEvent event,
            CallbackInfo ci) {
        VaultChallengeUnloadGuard.onServerStarting(event);
    }

    @Inject(method = "add", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$rejectManagerForInactiveWorld(
            ServerLevel world,
            ChallengeManager manager,
            CallbackInfo ci) {
        if (VaultChallengeUnloadGuard.shouldRejectAttach(world, manager)) {
            ci.cancel();
        }
    }
}
