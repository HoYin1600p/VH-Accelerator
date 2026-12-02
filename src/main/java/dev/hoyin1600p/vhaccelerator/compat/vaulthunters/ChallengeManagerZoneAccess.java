package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import net.minecraft.server.MinecraftServer;

/** Duck interface exposing Vault's protected {@code ChallengeManager#unregisterZone(MinecraftServer)}. */
public interface ChallengeManagerZoneAccess {
    void vhaccelerator$unregisterZone(MinecraftServer server);
}
