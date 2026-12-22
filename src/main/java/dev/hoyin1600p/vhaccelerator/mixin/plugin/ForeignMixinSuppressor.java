package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.transformer.Config;

/**
 * Surgically suppresses a single allowlisted, self-contained mixin inside a
 * foreign optimization mod's Mixin config without disabling sibling mixins or
 * crashing the other mod. Always fails closed (returns {@code false}) if the
 * foreign config is already prepared, uses an unexpected internal layout, or
 * cannot be safely mutated.
 */
public final class ForeignMixinSuppressor {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");

    private static final Set<String> SUPPRESSED_FULL_NAMES = ConcurrentHashMap.newKeySet();
    private static final Map<IMixinConfigPlugin, Set<String>> PROXY_BLOCK_SETS =
            Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private ForeignMixinSuppressor() {
    }

    public static boolean isSuppressed(String fullMixinClassName) {
        return SUPPRESSED_FULL_NAMES.contains(fullMixinClassName);
    }

    /**
     * Suppresses {@code targetMixinFullName} inside the Sponge Mixin config named
     * {@code configName} (for example {@code "memoryleakfix.mixins.json"}).
     * Returns {@code true} only if the target config was found, was not yet
     * prepared, and either had the exact mixin removed/blocked or was already
     * suppressed by VHA. Returns {@code false} (fail-closed) on any other outcome
     * — including when the config is not present, unless callers check mod
     * presence separately via {@link #suppressIfPresent}.
     */
    public static boolean suppressMixin(
            String featureId,
            String modLabel,
            String configName,
            String targetMixinFullName
    ) {
        if (SUPPRESSED_FULL_NAMES.contains(targetMixinFullName)) {
            return true;
        }
        Set<Config> configs;
        try {
            configs = Mixins.getConfigs();
        } catch (RuntimeException | LinkageError | org.spongepowered.asm.service.ServiceNotAvailableError failure) {
            LOGGER.debug("Could not query Mixins.getConfigs() while claiming {}", featureId, failure);
            return false;
        }
        if (configs == null) {
            return false;
        }
        Config matched = null;
        for (Config cfg : configs) {
            if (cfg != null && configName.equals(cfg.getName())) {
                matched = cfg;
                break;
            }
        }
        if (matched == null) {
            return false;
        }
        return suppressInConfigObject(featureId, modLabel, configName, matched, targetMixinFullName);
    }

    /**
     * Like {@link #suppressMixin}, except also returns {@code true} if the given
     * config object was inspected directly (used by unit tests).
     */
    static boolean suppressInConfigObject(
            String featureId,
            String modLabel,
            String configName,
            Object configWrapper,
            String targetMixinFullName
    ) {
        try {
            Object mixinConfig = unwrapMixinConfig(configWrapper);
            if (mixinConfig == null) {
                return false;
            }
            Field preparedField = findField(mixinConfig.getClass(), "prepared");
            if (preparedField == null) {
                return false;
            }
            preparedField.setAccessible(true);
            if (preparedField.getBoolean(mixinConfig)) {
                LOGGER.debug(
                        "Cannot suppress {} from {} for {}: config already prepared",
                        targetMixinFullName,
                        configName,
                        featureId
                );
                return false;
            }

            String pkg = readStringField(mixinConfig, "mixinPackage");
            if (pkg == null) {
                pkg = readStringField(mixinConfig, "packageName");
            }
            String relative = stripPackage(pkg, targetMixinFullName);

            boolean removedFromList = false;
            for (String fieldName : new String[]{"mixinClasses", "mixinClassesClient", "mixinClassesServer"}) {
                removedFromList |= removeEntry(mixinConfig, fieldName, targetMixinFullName, relative);
            }

            boolean wrappedPlugin = wrapPluginIfPresent(mixinConfig, targetMixinFullName, relative);
            if (!removedFromList && !wrappedPlugin) {
                return false;
            }
            SUPPRESSED_FULL_NAMES.add(targetMixinFullName);
            LOGGER.info(
                    "VH Accelerator claimed {} by suppressing overlapping mixin {} from {} (leaving the rest of {} active)",
                    featureId,
                    targetMixinFullName,
                    configName,
                    modLabel
            );
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn(
                    "Could not suppress overlapping mixin {} from {} for {}; yielding to {}",
                    targetMixinFullName,
                    configName,
                    featureId,
                    modLabel,
                    failure
            );
            return false;
        }
    }

    /**
     * Checks whether a config with {@code configName} is currently registered in
     * Sponge Mixin.
     */
    public static boolean isConfigPresent(String configName) {
        try {
            Set<Config> configs = Mixins.getConfigs();
            if (configs == null) {
                return false;
            }
            for (Config cfg : configs) {
                if (cfg != null && configName.equals(cfg.getName())) {
                    return true;
                }
            }
        } catch (RuntimeException | LinkageError | org.spongepowered.asm.service.ServiceNotAvailableError ignored) {
            return false;
        }
        return false;
    }

    /** Test-only reset for isolated unit tests. */
    static void resetForTest() {
        SUPPRESSED_FULL_NAMES.clear();
        PROXY_BLOCK_SETS.clear();
    }

    private static Object unwrapMixinConfig(Object configWrapper) throws ReflectiveOperationException {
        if (configWrapper == null) {
            return null;
        }
        // Standard Sponge Config wrapper stores MixinConfig in private field "config".
        Field cfgField = findField(configWrapper.getClass(), "config");
        if (cfgField != null) {
            cfgField.setAccessible(true);
            Object inner = cfgField.get(configWrapper);
            if (inner != null && findField(inner.getClass(), "prepared") != null) {
                return inner;
            }
        }
        return findField(configWrapper.getClass(), "prepared") != null ? configWrapper : null;
    }

    @SuppressWarnings("unchecked")
    private static boolean removeEntry(
            Object mixinConfig,
            String fieldName,
            String fullName,
            String relativeName
    ) throws ReflectiveOperationException {
        Field field = findField(mixinConfig.getClass(), fieldName);
        if (field == null) {
            return false;
        }
        field.setAccessible(true);
        Object value = field.get(mixinConfig);
        if (!(value instanceof List<?> rawList) || rawList.isEmpty()) {
            return false;
        }
        boolean matched = false;
        List<String> copy = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            String entry = String.valueOf(item);
            if (entry.equals(fullName) || entry.equals(relativeName)) {
                matched = true;
            } else {
                copy.add(entry);
            }
        }
        if (matched) {
            field.set(mixinConfig, copy);
        }
        return matched;
    }

    private static boolean wrapPluginIfPresent(
            Object mixinConfig,
            String fullName,
            String relativeName
    ) throws ReflectiveOperationException {
        Field handleField = findField(mixinConfig.getClass(), "plugin");
        if (handleField == null) {
            return false;
        }
        handleField.setAccessible(true);
        Object pluginHandle = handleField.get(mixinConfig);
        if (pluginHandle == null) {
            return false;
        }
        Field delegateField = findField(pluginHandle.getClass(), "plugin");
        if (delegateField == null) {
            return false;
        }
        delegateField.setAccessible(true);
        Object rawPlugin = delegateField.get(pluginHandle);
        if (!(rawPlugin instanceof IMixinConfigPlugin existing)) {
            return false;
        }

        // Reuse existing VHA proxy block set if we already wrapped this plugin.
        Set<String> blocked = PROXY_BLOCK_SETS.get(existing);
        if (blocked != null) {
            blocked.add(fullName);
            blocked.add(relativeName);
            return true;
        }

        Set<String> newBlocked = ConcurrentHashMap.newKeySet();
        newBlocked.add(fullName);
        newBlocked.add(relativeName);
        InvocationHandler handler = new BlockingPluginHandler(existing, newBlocked);
        IMixinConfigPlugin proxy = (IMixinConfigPlugin) Proxy.newProxyInstance(
                IMixinConfigPlugin.class.getClassLoader(),
                new Class<?>[]{IMixinConfigPlugin.class},
                handler
        );
        PROXY_BLOCK_SETS.put(proxy, newBlocked);
        delegateField.set(pluginHandle, proxy);
        return true;
    }

    private static String stripPackage(String pkg, String fullName) {
        if (pkg == null || pkg.isEmpty()) {
            return fullName;
        }
        String prefix = pkg.endsWith(".") ? pkg : pkg + ".";
        return fullName.startsWith(prefix) ? fullName.substring(prefix.length()) : fullName;
    }

    private static String readStringField(Object target, String name) {
        try {
            Field f = findField(target.getClass(), name);
            if (f == null) {
                return null;
            }
            f.setAccessible(true);
            Object val = f.get(target);
            return val instanceof String s ? s : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static Field findField(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static final class BlockingPluginHandler implements InvocationHandler {
        private final IMixinConfigPlugin delegate;
        private final Set<String> blockedNames;

        BlockingPluginHandler(IMixinConfigPlugin delegate, Set<String> blockedNames) {
            this.delegate = delegate;
            this.blockedNames = blockedNames;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("shouldApplyMixin".equals(name) && args != null && args.length == 2
                    && args[1] instanceof String mixinClassName) {
                if (blockedNames.contains(mixinClassName)) {
                    return Boolean.FALSE;
                }
            }
            if ("getMixins".equals(name)) {
                @SuppressWarnings("unchecked")
                List<String> list = (List<String>) method.invoke(delegate, args);
                if (list == null || list.isEmpty()) {
                    return list;
                }
                List<String> filtered = new ArrayList<>(list.size());
                for (String entry : list) {
                    if (!blockedNames.contains(entry)) {
                        filtered.add(entry);
                    }
                }
                return filtered;
            }
            try {
                return method.invoke(delegate, args);
            } catch (java.lang.reflect.InvocationTargetException ite) {
                throw ite.getCause() != null ? ite.getCause() : ite;
            }
        }
    }
}
