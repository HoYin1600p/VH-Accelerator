package dev.hoyin1600p.vhaccelerator.compat.optin;

import dev.hoyin1600p.vhaccelerator.mixin.plugin.ForeignOverlapCoordinator;

/** Opt-in switch for not loading spawn chunks at startup. Off by default. */
public final class SpawnChunkBypassSupport {
    static final String OPT_IN_PROPERTY = "vhaccelerator.skipSpawnChunks";

    private SpawnChunkBypassSupport() {
    }

    public static boolean shouldSkip() {
        return Boolean.getBoolean(OPT_IN_PROPERTY)
                && notClaimedBy("fastload")
                && notClaimedBy("ksyxis");
    }

    private static boolean notClaimedBy(String modId) {
        return ForeignOverlapCoordinator.canApplyWithoutForeignOverlap(
                modId, ForeignOverlapCoordinator.isModLoaded(modId), "MinecraftServerMixin");
    }
}
