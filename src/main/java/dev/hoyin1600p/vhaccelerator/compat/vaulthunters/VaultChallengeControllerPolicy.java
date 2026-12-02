package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure, Vault-API-free decision and map-upgrade helpers for
 * {@link VaultChallengeControllerGuard}, kept separate so unit tests can exercise every branch
 * without loading {@code the_vault} at test runtime.
 */
public final class VaultChallengeControllerPolicy {
    private VaultChallengeControllerPolicy() {
    }

    /**
     * Null-key guards stay active whenever the config setting is enabled, or whenever this
     * {@code ChallengeData} instance had its {@code HashMap} upgraded to {@link ConcurrentHashMap}
     * at construction time (so disabling the toggle live on Vault 3.21.x can never expose a
     * VHA-installed {@link ConcurrentHashMap} to unguarded {@code null} keys).
     */
    public static boolean shouldApplyNullGuard(boolean settingEnabled, boolean upgradedToConcurrentMap) {
        return settingEnabled || upgradedToConcurrentMap;
    }

    /**
     * Upgrades a non-concurrent {@code ChallengeData.managers} map (such as the plain
     * {@code HashMap} used on Vault Hunters 3.21.x / 20.0.3-rem) to a {@link ConcurrentHashMap}
     * while preserving all non-null entries. Already-concurrent maps (Vault 3.22.0+) are returned
     * unchanged.
     */
    public static <V> Map<UUID, V> upgradeManagersMapIfNeeded(
            Map<UUID, V> current,
            boolean settingEnabled) {
        if (!settingEnabled || current == null || current instanceof ConcurrentHashMap) {
            return current;
        }
        ConcurrentHashMap<UUID, V> concurrent = new ConcurrentHashMap<>(Math.max(16, current.size()));
        for (Map.Entry<UUID, V> entry : current.entrySet()) {
            UUID key = entry.getKey();
            V value = entry.getValue();
            if (key != null && value != null) {
                concurrent.put(key, value);
            }
        }
        return concurrent;
    }
}
