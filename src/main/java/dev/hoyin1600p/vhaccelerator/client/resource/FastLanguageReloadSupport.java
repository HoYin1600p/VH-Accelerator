package dev.hoyin1600p.vhaccelerator.client.resource;

import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.searchtree.SearchRegistry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Opt-in: a language change reloads translations and the vanilla search trees
 * instead of every resource. Text that a mod caches during a full reload keeps
 * the old language until F3+T, which is why this is off by default.
 */
public final class FastLanguageReloadSupport {
    public static final String OPT_IN_PROPERTY = "vhaccelerator.fastLanguageReload";
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");

    private FastLanguageReloadSupport() {
    }

    public static boolean isEnabled() {
        return Boolean.getBoolean(OPT_IN_PROPERTY) && VHAcceleratorClientConfig.optimizationsEnabled();
    }

    public static CompletableFuture<Void> reload(Minecraft minecraft) {
        if (!isEnabled()) {
            return minecraft.reloadResourcePacks();
        }
        try {
            minecraft.getLanguageManager().onResourceManagerReload(minecraft.getResourceManager());
            minecraft.getSearchTree(SearchRegistry.CREATIVE_NAMES).refresh();
            minecraft.getSearchTree(SearchRegistry.CREATIVE_TAGS).refresh();
            minecraft.getSearchTree(SearchRegistry.RECIPE_COLLECTIONS).refresh();
            return CompletableFuture.completedFuture(null);
        } catch (RuntimeException failure) {
            LOGGER.warn("Language-only reload failed; reloading all resources", failure);
            return minecraft.reloadResourcePacks();
        }
    }
}
