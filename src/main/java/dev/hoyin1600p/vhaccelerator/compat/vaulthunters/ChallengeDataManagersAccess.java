package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import java.util.Map;
import java.util.UUID;

/**
 * Non-mixin duck interface implemented on Vault Hunters' {@code ChallengeData}
 * by {@code ChallengeDataUnloadGuardMixin}.
 *
 * <p>Kept outside the {@code mixin} package so runtime code in
 * {@link VaultChallengeUnloadGuard} can safely run {@code instanceof} checks
 * even if the challenge-unload mixin group is skipped on an incompatible Vault
 * Hunters build (referencing an unapplied {@code @Mixin} interface directly
 * triggers Mixin's {@code IllegalClassLoadError}).</p>
 */
public interface ChallengeDataManagersAccess {
    Map<UUID, ChallengeManager> vhaccelerator$getChallengeManagers();
}
