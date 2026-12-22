package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import net.minecraftforge.fml.loading.LoadingModList;

/**
 * Coordinates surgical per-feature overlap blocking against other optimization
 * mods. Prefers official per-option override APIs (ModernFix, Canary/Radium/
 * Lithium) and falls back to {@link ForeignMixinSuppressor} strictly for
 * verified self-contained single mixins. Always fails closed (returns
 * {@code false}) so VHA yields its own overlapping mixin rather than crashing
 * or disabling unrelated optimizations in the other mod.
 */
public final class ForeignOverlapCoordinator {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");

    /** Known CaffeineMC (Canary / Radium / Lithium) mixin config classes on Forge 1.18.2. */
    private static final List<String> CAFFEINE_CONFIG_CLASSES = List.of(
            "com.abdelaziz.canary.common.config.CanaryConfig",
            "me.jellysquid.mods.lithium.common.config.LithiumConfig",
            "me.jellysquid.mods.lithium.common.config.LithiumMixinConfig"
    );

    private static final Map<String, Boolean> CLAIM_RESULTS = new ConcurrentHashMap<>();

    private ForeignOverlapCoordinator() {
    }

    /**
     * Claims a CaffeineMC (Canary / Radium / Lithium) option override via
     * {@code addModOverride(false, "vhaccelerator")}. Returns {@code true} if
     * none of those mods is loaded or the exact option was overridden; returns
     * {@code false} if the mod is loaded and the override failed (fail-closed).
     */
    public static boolean claimCaffeineOption(String featureId, String optionKey, boolean modLoaded) {
        if (!modLoaded) {
            return true;
        }
        if (BootstrapCompareMode.enabled()) {
            return false;
        }
        String cacheKey = "caffeine:" + featureId + ":" + optionKey;
        return CLAIM_RESULTS.computeIfAbsent(cacheKey, k -> tryOverrideCaffeineOption(featureId, optionKey));
    }

    /**
     * Attempts to suppress a single self-contained foreign mixin from
     * {@code configName}. Returns {@code true} if {@code modLoaded} is false,
     * the config isn't present, or suppression succeeded. Returns {@code false}
     * (fail-closed) when {@code modLoaded} is true and the config IS present
     * (or Compare Mode is active) yet suppression could not safely succeed.
     */
    public static boolean claimSingleMixin(
            String featureId,
            String modLabel,
            boolean modLoaded,
            String configName,
            String targetMixinFullName
    ) {
        if (!modLoaded) {
            return true;
        }
        if (BootstrapCompareMode.enabled()) {
            return false;
        }
        String cacheKey = "mixin:" + configName + ":" + targetMixinFullName;
        Boolean cached = CLAIM_RESULTS.get(cacheKey);
        if (Boolean.TRUE.equals(cached)) {
            return true;
        }
        if (!ForeignMixinSuppressor.isConfigPresent(configName)) {
            // Do not cache false while the config is absent: it may register after VHA's onLoad().
            return false;
        }
        if (Boolean.FALSE.equals(cached)) {
            return false;
        }
        boolean result = ForeignMixinSuppressor.suppressMixin(featureId, modLabel, configName, targetMixinFullName);
        CLAIM_RESULTS.put(cacheKey, result);
        return result;
    }

    /**
     * Variant for when a mod ships multiple possible configs (e.g. MemoryLeakFix
     * ships {@code memoryleakfix.mixins.json} and {@code memoryleakfix-16.mixins.json}).
     * Every matching config containing the target mixin must be suppressed cleanly.
     */
    public static boolean claimSingleMixinAcrossConfigs(
            String featureId,
            String modLabel,
            boolean modLoaded,
            List<String> configNames,
            String targetMixinFullName
    ) {
        if (!modLoaded) {
            return true;
        }
        if (BootstrapCompareMode.enabled()) {
            return false;
        }
        boolean foundAnyConfig = false;
        boolean suppressedAny = false;
        for (String configName : configNames) {
            if (ForeignMixinSuppressor.isConfigPresent(configName)) {
                foundAnyConfig = true;
                if (ForeignMixinSuppressor.suppressMixin(featureId, modLabel, configName, targetMixinFullName)) {
                    suppressedAny = true;
                }
            }
        }
        if (!foundAnyConfig) {
            return false;
        }
        return suppressedAny || ForeignMixinSuppressor.isSuppressed(targetMixinFullName);
    }

    /** Null-safe early mod-presence check safe during unit tests and early mixin loading. */
    public static boolean isModLoaded(String modId) {
        try {
            LoadingModList modList = LoadingModList.get();
            return modList != null && modList.getModFileById(modId) != null;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    /** Test-only reset. */
    static void resetForTest() {
        CLAIM_RESULTS.clear();
        ForeignMixinSuppressor.resetForTest();
    }

    private static boolean tryOverrideCaffeineOption(String featureId, String optionKey) {
        ClassLoader loader = ForeignOverlapCoordinator.class.getClassLoader();
        for (String clsName : CAFFEINE_CONFIG_CLASSES) {
            try {
                Class<?> cfgClass = Class.forName(clsName, false, loader);
                Object instance = null;
                try {
                    Method getInstance = cfgClass.getMethod("getInstance");
                    instance = getInstance.invoke(null);
                } catch (NoSuchMethodException ignored) {
                    Field f = cfgClass.getDeclaredField("instance");
                    f.setAccessible(true);
                    instance = f.get(null);
                }
                if (instance == null) {
                    continue;
                }
                Method getOption = instance.getClass().getMethod("getEffectiveOptionForMixin", String.class);
                Object opt = getOption.invoke(instance, optionKey);
                if (opt == null) {
                    continue;
                }
                Method override = opt.getClass().getMethod("addModOverride", boolean.class, String.class);
                override.invoke(opt, false, "vhaccelerator");
                LOGGER.info(
                        "VH Accelerator claimed {} by overriding option {} in {} (leaving the rest active)",
                        featureId,
                        optionKey,
                        clsName
                );
                return true;
            } catch (ClassNotFoundException ignored) {
                // Try next known CaffeineMC config class.
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                LOGGER.debug(
                        "Could not override CaffeineMC option {} on {} for {}",
                        optionKey,
                        clsName,
                        featureId,
                        failure
                );
            }
        }
        return false;
    }
}
