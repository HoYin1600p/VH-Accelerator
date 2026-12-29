package dev.hoyin1600p.vhaccelerator.bootstrap;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Captures Compare Mode before Forge attaches the common configuration.
 *
 * <p>Some client mixins can execute before the mod constructor. Reading the
 * Forge config value at that point returns its specification default and can
 * start an optimization even when Compare Mode is enabled on disk. This
 * snapshot deliberately remains stable for the launch so a run can never
 * switch between optimized and baseline behavior partway through startup.</p>
 */
public final class BootstrapCompareMode {
    private static final List<String> CONFIG_PATH =
            List.of("diagnostics", "compareMode");
    private static volatile Boolean launchValue;
    private static volatile boolean captureValid = true;

    private BootstrapCompareMode() {
    }

    public static boolean enabled() {
        Boolean captured = launchValue;
        if (captured != null) {
            return captured;
        }

        synchronized (BootstrapCompareMode.class) {
            if (launchValue == null) {
                launchValue = readLaunchValue();
                if (launchValue) {
                    VHAccelerator.LOGGER.info(
                            "Compare Mode enabled from bootstrap config; "
                                    + "all VH Accelerator optimizations are suppressed"
                    );
                }
            }
            return launchValue;
        }
    }

    public static synchronized void capture() {
        enabled();
    }

    public static boolean captureValid() {
        enabled();
        return captureValid;
    }

    public static synchronized void set(boolean enabled) {
        launchValue = enabled;
    }

    private static boolean readLaunchValue() {
        captureValid = true;
        try {
            return readLaunchValue(FMLPaths.CONFIGDIR.get());
        } catch (Exception | LinkageError exception) {
            captureValid = false;
            VHAccelerator.LOGGER.warn(
                    "Could not resolve config directory for Compare Mode; using its disabled default",
                    exception
            );
            return false;
        }
    }

    static boolean readLaunchValue(Path configDirectory) {
        captureValid = true;
        try {
            if (configDirectory == null) {
                captureValid = false;
                return false;
            }
            Path configPath = configDirectory.resolve(ConfigMigration.COMMON_CONFIG);
            if (!Files.isRegularFile(configPath)) {
                if (!Files.notExists(configPath, LinkOption.NOFOLLOW_LINKS)) {
                    captureValid = false;
                    VHAccelerator.LOGGER.warn(
                            "Common config path {} is not a regular file; Compare Mode capture invalid",
                            configPath
                    );
                    return false;
                }
                configPath = configDirectory.resolve(
                        ConfigMigration.LEGACY_COMMON_CONFIG
                );
                if (!Files.isRegularFile(configPath)) {
                    if (!Files.notExists(configPath, LinkOption.NOFOLLOW_LINKS)) {
                        captureValid = false;
                        VHAccelerator.LOGGER.warn(
                                "Legacy common config path {} is not a regular file; Compare Mode capture invalid",
                                configPath
                        );
                        return false;
                    }
                    return false;
                }
            }

            try (CommentedFileConfig config = CommentedFileConfig.of(configPath)) {
                config.load();
                Object sectionObj = config.get(List.of("diagnostics"));
                if (sectionObj != null && !(sectionObj instanceof UnmodifiableConfig)) {
                    captureValid = false;
                    VHAccelerator.LOGGER.warn(
                            "Invalid non-table diagnostics section in {}; Compare Mode capture invalid",
                            configPath
                    );
                    return false;
                }
                Object configured = config.get(CONFIG_PATH);
                if (configured == null) {
                    return false;
                }
                if (configured instanceof Boolean enabled) {
                    return enabled;
                }
                captureValid = false;
                VHAccelerator.LOGGER.warn(
                        "Invalid non-boolean Compare Mode value in {}; using its disabled default",
                        configPath
                );
                return false;
            }
        } catch (Exception | LinkageError exception) {
            captureValid = false;
            VHAccelerator.LOGGER.warn(
                    "Could not capture Compare Mode from {}; using its disabled default",
                    configDirectory,
                    exception
            );
            return false;
        }
    }
}
