package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import dev.hoyin1600p.vhaccelerator.backport.BackportOwner;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.fml.loading.LoadingModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Coordinates safe, side-effect-free overlap handling against other optimization
 * mods. Prefers official per-option override APIs (Canary/Lithium/Radium) with
 * exact option-name verification, uses {@link ForeignManifestInspector} to
 * verify whether a foreign mod's active {@code MixinConfigs} actually register
 * an overlapping mixin, and delegates atomic dedicated-server Lightspeed cache
 * coordination to {@link LightspeedCoordinator}. Always fails closed (returns
 * {@code false}) so VHA yields cleanly rather than crashing or disabling
 * unrelated foreign features.
 */
public final class ForeignOverlapCoordinator {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final Map<String, Boolean> CLAIM_RESULTS = new ConcurrentHashMap<>();

    private ForeignOverlapCoordinator() {
    }

    /**
     * {@code onLoad()} helper inside {@code mixin.plugin} so {@link GateFacts}
     * fields stay package-private. Claims Canary/Radium/Lithium's exact
     * {@code mixin.entity.inactive_navigations} option before any foreign
     * mixin config calls {@code shouldApplyMixin}.
     */
    public static void claimInactiveNavigationsIfEnabled(GateFacts facts) {
        if (facts != null
                && facts.modListKnown
                && !facts.modDiscoveryFailed
                && facts.optimizeServerTick
                && (facts.canaryLoaded || facts.radiumLoaded || facts.lithiumLoaded)) {
            claimCaffeineOptionAtLoad("inactive_navigations", "entity.inactive_navigations", true);
        }
    }

    /**
     * Claims a CaffeineMC (Canary / Lithium / Radium) option override via
     * {@code addModOverride(false, "vhaccelerator")} using the exact target
     * rule name {@code "mixin." + optionKey}. Must run ONLY during
     * {@code IMixinConfigPlugin.onLoad()} so the override is recorded before
     * any foreign mixin config calls {@code shouldApplyMixin}. Returns
     * {@code true} if none of those mods is loaded or the exact option was
     * overridden; returns {@code false} (fail-closed) on Compare Mode, missing
     * API, or parent-group fallback (never disables an entire group like
     * {@code mixin.entity}).
     */
    public static boolean claimCaffeineOptionAtLoad(String featureId, String optionKey, boolean modLoaded) {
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
     * Read-only lookup for {@code MixinGateRules}: returns {@code true} iff
     * {@code modLoaded} is {@code false} or an earlier {@code onLoad()} call to
     * {@link #claimCaffeineOptionAtLoad} succeeded (and Compare Mode is off).
     * Never attempts a late override during {@code shouldApplyMixin}.
     */
    public static boolean hasCaffeineClaim(String featureId, String optionKey, boolean modLoaded) {
        if (!modLoaded) {
            return true;
        }
        if (BootstrapCompareMode.enabled()) {
            return false;
        }
        return Boolean.TRUE.equals(CLAIM_RESULTS.get("caffeine:" + featureId + ":" + optionKey));
    }

    /**
     * Returns {@code true} iff {@code modLoaded} is false or {@code modId}'s
     * manifest-registered {@code MixinConfigs} do NOT actively register any
     * mixin matching {@code foreignMixinSuffix}. Side-effect-free and
     * fail-closed (returns {@code false} when inspection fails).
     */
    public static boolean canApplyWithoutForeignOverlap(
            String modId,
            boolean modLoaded,
            String foreignMixinSuffix
    ) {
        if (!modLoaded) {
            return true;
        }
        return !ForeignManifestInspector.registersMixin(modId, foreignMixinSuffix);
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

    /**
     * Atomically evaluates and applies dedicated-server Lightspeed cache
     * suppression after resource-pack indexing ownership is finalized.
     */
    public static LightspeedStatus coordinateLightspeedAtLoad(
            GateFacts facts,
            BackportOwner resourcePackOwner
    ) {
        return LightspeedCoordinator.coordinateAtLoad(facts, resourcePackOwner);
    }

    /** Returns the published Lightspeed coordination status. */
    public static LightspeedStatus lightspeedStatus() {
        return LightspeedCoordinator.status();
    }

    /** Returns whether Lightspeed is detected, reusing completed coordination state when available. */
    public static boolean isLightspeedDetected() {
        return LightspeedCoordinator.isDetected();
    }

    /** Test-only reset. */
    static void resetForTest() {
        CLAIM_RESULTS.clear();
        ForeignManifestInspector.resetForTest();
        LightspeedCoordinator.resetForTest();
    }

    /**
     * Package-private testable override routine accepting any config instance
     * exposing {@code getEffectiveOptionForMixin(String)} returning an option
     * with {@code getName()} and {@code addModOverride(boolean, String)}.
     */
    static boolean overrideExactOption(String featureId, String optionKey, Object configInstance, String ownerLabel) {
        if (configInstance == null) {
            return false;
        }
        String expectedRuleName = optionKey.startsWith("mixin.") ? optionKey : "mixin." + optionKey;
        String probeMixin = (optionKey.startsWith("mixin.") ? optionKey.substring("mixin.".length()) : optionKey)
                + ".Target";
        try {
            Method getOption = configInstance.getClass().getMethod("getEffectiveOptionForMixin", String.class);
            Object opt = getOption.invoke(configInstance, probeMixin);
            if (opt == null) {
                return false;
            }
            Method getName = opt.getClass().getMethod("getName");
            Object resolvedName = getName.invoke(opt);
            if (!expectedRuleName.equals(resolvedName)) {
                LOGGER.warn(
                        "Refusing to override {} option {} for {}: resolved to {} (expected {})",
                        ownerLabel,
                        optionKey,
                        featureId,
                        resolvedName,
                        expectedRuleName
                );
                return false;
            }
            Method override = opt.getClass().getMethod("addModOverride", boolean.class, String.class);
            override.invoke(opt, false, "vhaccelerator");
            LOGGER.info(
                    "VH Accelerator claimed {} by overriding exact option {} in {} (leaving sibling options active)",
                    featureId,
                    expectedRuleName,
                    ownerLabel
            );
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.debug(
                    "Could not override exact option {} on {} for {}",
                    expectedRuleName,
                    ownerLabel,
                    featureId,
                    failure
            );
            return false;
        }
    }

    private static boolean tryOverrideCaffeineOption(String featureId, String optionKey) {
        ClassLoader loader = ForeignOverlapCoordinator.class.getClassLoader();
        // Canary 0.2.x/0.3.x exposes public static Canary.CONFIG.
        Object canaryConfig = readStaticField(loader, "com.abdelaziz.canary.common.Canary", "CONFIG");
        if (canaryConfig != null) {
            return overrideExactOption(featureId, optionKey, canaryConfig, "Canary");
        }
        // Fallback for Lithium / Radium ports exposing getInstance() on their config class.
        for (String clsName : new String[]{
                "me.jellysquid.mods.lithium.common.config.LithiumConfig",
                "me.jellysquid.mods.lithium.common.config.LithiumMixinConfig"
        }) {
            Object cfg = invokeStaticGetter(loader, clsName, "getInstance");
            if (cfg != null) {
                return overrideExactOption(featureId, optionKey, cfg, clsName);
            }
        }
        return false;
    }

    private static Object readStaticField(ClassLoader loader, String className, String fieldName) {
        try {
            Class<?> type = Class.forName(className, false, loader);
            Field field = type.getField(fieldName);
            return field.get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static Object invokeStaticGetter(ClassLoader loader, String className, String methodName) {
        try {
            Class<?> type = Class.forName(className, false, loader);
            Method method = type.getMethod(methodName);
            return method.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }
}
