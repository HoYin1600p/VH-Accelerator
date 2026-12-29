package dev.hoyin1600p.vhaccelerator.backport;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.bootstrap.ConfigDefaultsRevision;
import dev.hoyin1600p.vhaccelerator.bootstrap.ConfigMigration;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Captures restart-bound backport options before Forge attaches the common
 * configuration. The immutable snapshot prevents one JVM launch from changing
 * ownership halfway through Mixin selection or startup.
 */
public final class BootstrapBackportConfig {
    private static volatile Map<BackportFeature, Boolean> launchValues;
    private static volatile boolean captureFailed;
    private static volatile Set<BackportFeature> invalidFeatures = Set.of();

    private BootstrapBackportConfig() {
    }

    public static boolean enabled(BackportFeature feature) {
        capture();
        return launchValues.get(feature);
    }

    public static boolean captureValid(BackportFeature feature) {
        capture();
        return !captureFailed && !invalidFeatures.contains(feature);
    }

    public static synchronized void capture() {
        if (launchValues != null) {
            return;
        }
        launchValues = readLaunchValues();
    }

    static Map<BackportFeature, Boolean> resolveValues(
            Function<List<String>, Object> lookup
    ) {
        return resolveValuesWithValidity(lookup, EnumSet.noneOf(BackportFeature.class));
    }

    static Map<BackportFeature, Boolean> resolveValuesWithValidity(
            Function<List<String>, Object> lookup,
            Set<BackportFeature> invalidOut
    ) {
        EnumMap<BackportFeature, Boolean> resolved =
                new EnumMap<>(BackportFeature.class);
        for (BackportFeature feature : BackportFeature.values()) {
            String section = feature == BackportFeature.RESOURCE_PACK_INDEXING
                    ? "optimizations"
                    : "backports";
            Object sectionObj = lookup.apply(List.of(section));
            if (sectionObj != null && !(sectionObj instanceof UnmodifiableConfig)) {
                invalidOut.add(feature);
                resolved.put(feature, feature.defaultEnabled());
                continue;
            }
            List<String> configPath = List.of(section, feature.configKey());
            Object configured = lookup.apply(configPath);
            if (configured == null) {
                resolved.put(feature, feature.defaultEnabled());
            } else if (configured instanceof Boolean enabled) {
                resolved.put(feature, enabled);
            } else {
                invalidOut.add(feature);
                resolved.put(feature, feature.defaultEnabled());
            }
        }
        return Map.copyOf(resolved);
    }

    private static Map<BackportFeature, Boolean> readLaunchValues() {
        captureFailed = false;
        invalidFeatures = Set.of();
        try {
            // The first config read of a launch; move stale old defaults first.
            ConfigMigration.migrateCommon();
            ConfigDefaultsRevision.apply();
            Path configDirectory = FMLPaths.CONFIGDIR.get();
            if (configDirectory == null) {
                captureFailed = true;
                return resolveValues(path -> null);
            }
            Path configPath = configDirectory.resolve(ConfigMigration.COMMON_CONFIG);
            if (!Files.isRegularFile(configPath)) {
                if (!Files.notExists(configPath, LinkOption.NOFOLLOW_LINKS)) {
                    captureFailed = true;
                    return resolveValues(path -> null);
                }
                configPath = configDirectory.resolve(
                        ConfigMigration.LEGACY_COMMON_CONFIG
                );
                if (!Files.isRegularFile(configPath)) {
                    if (!Files.notExists(configPath, LinkOption.NOFOLLOW_LINKS)) {
                        captureFailed = true;
                    }
                    return resolveValues(path -> null);
                }
            }

            try (CommentedFileConfig config = CommentedFileConfig.of(configPath)) {
                config.load();
                EnumSet<BackportFeature> invalid = EnumSet.noneOf(BackportFeature.class);
                Map<BackportFeature, Boolean> values =
                        resolveValuesWithValidity(config::get, invalid);
                invalidFeatures = invalid.isEmpty() ? Set.of() : Set.copyOf(invalid);
                return values;
            }
        } catch (Exception | LinkageError exception) {
            captureFailed = true;
            invalidFeatures = Set.of();
            VHAccelerator.LOGGER.warn(
                    "Could not capture backport options; all use their safe defaults",
                    exception
            );
            return resolveValues(path -> null);
        }
    }
}
