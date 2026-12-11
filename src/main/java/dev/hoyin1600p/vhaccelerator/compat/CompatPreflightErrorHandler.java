package dev.hoyin1600p.vhaccelerator.compat;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinErrorHandler;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Self-heals the compatibility preflight cache if a cached compat mixin ever fails during Mixin
 * prepare or apply (for example, throwing {@code InjectionError} before {@code postApply} runs).
 *
 * <p>Deletes the active preflight cache file synchronously and poisons the in-memory cache so no
 * later rejection in the same launch can re-create it, while returning the incoming
 * {@link ErrorAction} unchanged.</p>
 */
public final class CompatPreflightErrorHandler implements IMixinErrorHandler {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final String VHA_MIXIN_CONFIG = "vhaccelerator.mixins.json";
    private static final String VHA_PACKAGE_PREFIX = "dev.hoyin1600p.vhaccelerator.";
    static final String POISONED_PATH_PROPERTY = "vhaccelerator.preflightCache.poisoned";
    private static volatile CompatPreflightCache activeCache;
    private static volatile Path activeCacheFile;
    private static volatile Path poisonedCacheFile;

    public CompatPreflightErrorHandler() {
    }

    public static void setActiveCache(CompatPreflightCache cache) {
        activeCache = cache;
        activeCacheFile = cache != null ? normalizePath(cache.cacheFile()) : null;
        poisonedCacheFile = null;
        System.clearProperty(POISONED_PATH_PROPERTY);
    }

    public static void setActiveCacheFile(Path cacheFile) {
        activeCache = null;
        activeCacheFile = normalizePath(cacheFile);
        poisonedCacheFile = null;
        System.clearProperty(POISONED_PATH_PROPERTY);
    }

    static Path activeCacheFile() {
        return activeCacheFile;
    }

    static boolean isSessionPoisonedFor(Path cacheFile) {
        if (cacheFile == null) {
            return false;
        }
        Path normalized = normalizePath(cacheFile);
        Path poisoned = poisonedCacheFile;
        if (poisoned != null && poisoned.equals(normalized)) {
            return true;
        }
        String prop = System.getProperty(POISONED_PATH_PROPERTY);
        return prop != null && prop.equals(normalized.toString());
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
            if (className == null || !className.startsWith(VHA_PACKAGE_PREFIX)) {
                return false;
            }
            if (config != null && !VHA_MIXIN_CONFIG.equals(config.getName())) {
                return false;
            }
            return CompatMixinGroups.groupOf(className) != null;
        }
        return config != null && VHA_MIXIN_CONFIG.equals(config.getName());
    }

    static void invalidateActiveCache(String source, String phase) {
        CompatPreflightCache cache = activeCache;
        if (cache != null) {
            cache.poison();
        }
        Path path = resolveCacheFileForInvalidation();
        if (path == null) {
            return;
        }
        Path normalized = normalizePath(path);
        poisonedCacheFile = normalized;
        System.setProperty(POISONED_PATH_PROPERTY, normalized.toString());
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

    private static Path resolveCacheFileForInvalidation() {
        Path path = activeCacheFile;
        if (path != null) {
            return path;
        }
        try {
            Path gameDir = FMLPaths.GAMEDIR.get();
            if (gameDir != null) {
                return normalizePath(gameDir.resolve("cache")
                        .resolve("vhaccelerator")
                        .resolve(CompatPreflightCache.CACHE_FILE_NAME));
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        return null;
    }

    private static Path normalizePath(Path path) {
        return path == null ? null : path.toAbsolutePath().normalize();
    }
}
