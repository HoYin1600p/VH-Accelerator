package dev.hoyin1600p.vhaccelerator.client.compat.jei;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultVersion;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.LoadingModList;

/**
 * Thread-safety guard for JEI search indexing.
 *
 * <p>Vault Hunters ({@code the_vault}) item tooltips (gear rolls, compare overlays, shift/alt
 * details, and {@code ItemTooltipEvent} listeners) are designed for the client render thread and
 * are not safe to evaluate on background workers. Whenever {@code the_vault} is installed, both
 * off-thread JEI search index construction and parallel JEI prefix population stay disabled so JEI
 * builds its search index on the render thread.
 */
public final class JeiSearchThreadSafety {
    private JeiSearchThreadSafety() {
    }

    /**
     * Checks whether {@code the_vault} is installed using Forge's {@link ModList#getModContainerById}
     * (falling back to {@link LoadingModList} only if called before {@link ModList} exists).
     */
    public static boolean isVaultHuntersLoaded() {
        try {
            ModList modList = ModList.get();
            if (modList != null) {
                return modList.getModContainerById(VaultVersion.MOD_ID).isPresent();
            }
            LoadingModList loading = LoadingModList.get();
            return loading != null && loading.getModFileById(VaultVersion.MOD_ID) != null;
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    public static boolean offThreadSearchAllowed() {
        return offThreadSearchAllowed(isVaultHuntersLoaded());
    }

    static boolean offThreadSearchAllowed(boolean vaultHuntersLoaded) {
        return !vaultHuntersLoaded;
    }

    public static boolean asyncSearchIndexEffective(boolean configEnabled) {
        return asyncSearchIndexEffective(configEnabled, isVaultHuntersLoaded());
    }

    static boolean asyncSearchIndexEffective(boolean configEnabled, boolean vaultHuntersLoaded) {
        return configEnabled && offThreadSearchAllowed(vaultHuntersLoaded);
    }

    public static boolean parallelSearchPrefixesEffective(boolean configEnabled) {
        return parallelSearchPrefixesEffective(configEnabled, isVaultHuntersLoaded());
    }

    static boolean parallelSearchPrefixesEffective(boolean configEnabled, boolean vaultHuntersLoaded) {
        return configEnabled && offThreadSearchAllowed(vaultHuntersLoaded);
    }
}
