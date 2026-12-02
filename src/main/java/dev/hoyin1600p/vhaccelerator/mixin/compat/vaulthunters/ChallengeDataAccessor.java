package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import iskallia.vault.world.data.ChallengeData;
import java.util.Map;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Accessor for Vault Hunters' active {@link ChallengeData} manager map. */
@Mixin(value = ChallengeData.class, remap = false)
public interface ChallengeDataAccessor {
    @Accessor("managers")
    Map<UUID, ChallengeManager> vhaccelerator$getManagers();
}
