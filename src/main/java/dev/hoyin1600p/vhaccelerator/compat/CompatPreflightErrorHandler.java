package dev.hoyin1600p.vhaccelerator.compat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinErrorHandler;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Self-heals the compatibility preflight cache if a cached compat mixin ever fails during Mixin
 * prepare or apply (for example, throwing {@code InjectionError} before {@code postApply} runs).
 *
 * <p>Deletes the active preflight cache file synchronously so the next launch is guaranteed to run
 * a full bytecode scan and fail closed, while returning the incoming {@link ErrorAction} unchanged.</p>
 */
public final class CompatPreflightErrorHandler implements IMixinErrorHandler {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final String VHA_MIXIN_CONFIG = "vhaccelerator.mixins.json";
    private static volatile Path activeCacheFile;

    public CompatPreflightErrorHandler() {
    }

    public static void setActiveCacheFile(Path cacheFile) {
        activeCacheFile = cacheFile;
    }

    static Path activeCacheFile() {
        return activeCacheFile;
    }

    @Override
    public ErrorAction onPrepareError(
            IMixinConfig config,
            Throwable th,
            IMixinInfo mixin,
            ErrorAction action
    ) {
        if (isCompatMixin(config, mixin)) {
            invalidateActiveCache(mixin != null ? mixin.getClassName() : "unknown", "prepare");
        }
        return action;
    }

    @Override
    public ErrorAction onApplyError(
            String targetClassName,
            Throwable th,
            IMixinInfo mixin,
            ErrorAction action
    ) {
        if (isCompatMixin(mixin != null ? mixin.getConfig() : null, mixin)) {
            invalidateActiveCache(mixin != null ? mixin.getClassName() : targetClassName, "apply");
        }
        return action;
    }

    static boolean isCompatMixin(IMixinConfig config, IMixinInfo mixin) {
        if (mixin != null) {
            String className = mixin.getClassName();
            if (className != null && CompatMixinGroups.groupOf(className) != null) {
                return true;
            }
        }
        return config != null && VHA_MIXIN_CONFIG.equals(config.getName()) && mixin == null;
    }

    static void invalidateActiveCache(String source, String phase) {
        Path path = activeCacheFile;
        if (path == null) {
            return;
        }
        try {
            if (Files.deleteIfExists(path)) {
                LOGGER.warn(
                        "Invalidated VH Accelerator compatibility preflight cache ({}) after Mixin {} error on {}",
                        path,
                        phase,
                        source
                );
            }
        } catch (Exception failure) {
            LOGGER.warn("Failed to invalidate compatibility preflight cache at {}", path, failure);
        }
    }
}
