package dev.hoyin1600p.vhaccelerator.client.cache.fingerprint;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AssetConfigPathPolicyTest {
    private static final String VAULT =
            "the_vault_vault_00000000-0000-0000-0000-000000000000";

    @Test
    void excludesStateWrittenDuringPlay() {
        for (String path : List.of(
                "bocchud/server_dim_" + VAULT + ".json",
                "forgematica/forgematica_server_dim_" + VAULT + ".json",
                "spark/activity.json",
                "arcanebeam/visited_rooms.json",
                "hydrate/transactions/2026-12-22.json",
                "jei/world-sort-order.ini",
                "jei/ingredient-list-mod-sort-order.ini",
                "BocchuD/server_dim_minecraft_overworld.json"
        )) {
            assertTrue(AssetConfigPathPolicy.isVolatileNonAssetConfig(path), path);
        }
    }

    @Test
    void keepsAssetAffectingConfiguration() {
        for (String path : List.of(
                "jei/jei-client.toml",
                "jei/blacklist.cfg",
                "arcanebeam/client.json",
                "arcanebeam-client.toml",
                "forgematica.json",
                "bocchud-client.toml",
                "spark-client.toml",
                "hydrate.toml",
                "create-client.toml",
                "ctm.toml",
                "quark-common.toml"
        )) {
            assertFalse(AssetConfigPathPolicy.isVolatileNonAssetConfig(path), path);
        }
    }
}
