package dev.hoyin1600p.vhaccelerator.client.cache.fingerprint;

import java.util.Locale;

final class AssetConfigPathPolicy {
    private AssetConfigPathPolicy() {
    }

    static boolean isVolatileNonAssetConfig(String relative) {
        String normalized = relative.toLowerCase(Locale.ROOT);
        return normalized.equals("distanthorizons.toml")
                || normalized.equals("embeddium-options.json")
                || normalized.equals("essential-mod-partner/data.cache.json")
                || normalized.equals("forge-client.toml")
                || normalized.equals("forgematica-server.properties")
                || normalized.equals("arcanebeam-update-notice-state.json")
                || normalized.equals("forgematica-update-notice-state.json")
                || normalized.equals("temporal_index-update-notice-state.json")
                || normalized.equals("vault_render_optimization-update-notice-state.json")
                || normalized.equals("vhaccelerator-update-notice-state.json")
                // VHA's own options never change the raw JSON, blockstate bytes,
                // material identifiers or block certifications these caches
                // hold; where an option matters (the dynamic-model guard) it is
                // rechecked live on every restore. Toggling one must not force
                // a cold launch.
                || normalized.startsWith("vhaccelerator-") && normalized.endsWith(".toml")
                || normalized.equals("oculus.properties")
                || normalized.equals("powah.json5")
                || normalized.equals("reforgium-renderer.properties")
                || normalized.equals("sidebar_buttons.json")
                || normalized.equals("vaultlootbeams.json")
                || normalized.equals(
                        "modernstartupqol/startup_times.json"
                )
                || normalized.startsWith("xaerominimap")
                || normalized.startsWith("xaeroworldmap")
                || normalized.startsWith("cma/")
                || normalized.startsWith("voicechat/")
                || normalized.startsWith("byg/backups/")
                || normalized.startsWith("konkrete/locals/")
                // Per-world or per-session state written during play.
                || normalized.startsWith("bocchud/")
                || normalized.startsWith("forgematica/")
                || normalized.startsWith("spark/")
                || normalized.startsWith("hydrate/")
                || normalized.equals("arcanebeam/visited_rooms.json")
                || normalized.startsWith("jei/") && normalized.endsWith("sort-order.ini");
    }
}
