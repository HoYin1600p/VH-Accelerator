package org.embeddedt.modernfix.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Test double for ModernFix's early mixin plugin. VH Accelerator only reaches
 * it reflectively ({@code instance}, {@code config}, and
 * {@code isOptionEnabled}), so this stand-in lets tests script ModernFix's
 * effective option decisions.
 */
public final class ModernFixMixinPlugin {
    public static Object instance;
    private static Map<String, Boolean> options = Map.of();
    private static Boolean defaultAnswer;
    public Object config;

    /** Installs a scripted instance; unknown options answer {@code defaultAnswer}. */
    public static void install(Map<String, Boolean> scripted, Boolean defaultAnswer) {
        options = scripted;
        ModernFixMixinPlugin.defaultAnswer = defaultAnswer;
        ModernFixMixinPlugin plugin = new ModernFixMixinPlugin();
        plugin.config = null;
        instance = plugin;
    }

    /** Installs a scripted instance with a {@link Config} exposing {@code optionKeys}. */
    public static void installWithOptionMap(
            Map<String, Boolean> scripted,
            Boolean defaultAnswer,
            Set<String> optionKeys
    ) {
        options = scripted;
        ModernFixMixinPlugin.defaultAnswer = defaultAnswer;
        ModernFixMixinPlugin plugin = new ModernFixMixinPlugin();
        Map<String, Object> optionMap = new LinkedHashMap<>();
        for (String key : optionKeys) {
            optionMap.put(key, new Object());
        }
        plugin.config = new Config(optionMap);
        instance = plugin;
    }

    public static void uninstall() {
        instance = null;
        options = Map.of();
        defaultAnswer = null;
    }

    public boolean isOptionEnabled(String option) {
        Boolean scripted = options.get(option);
        if (scripted != null) {
            return scripted;
        }
        if (defaultAnswer == null) {
            throw new IllegalStateException("unscripted option " + option);
        }
        return defaultAnswer;
    }

    public static final class Config {
        private final Map<String, Object> optionMap;

        public Config(Map<String, Object> optionMap) {
            this.optionMap = optionMap;
        }

        public Map<String, Object> getOptionMap() {
            return optionMap;
        }
    }
}
