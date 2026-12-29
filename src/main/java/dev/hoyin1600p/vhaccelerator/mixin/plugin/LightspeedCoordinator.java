package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import dev.hoyin1600p.vhaccelerator.backport.BackportOwner;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Coordinates atomic, one-shot dedicated-server suppression of Lightspeed's
 * guarded common caches by setting {@code GlobalCache.isEnabled = false}
 * strictly after archive verification and resource-pack ownership resolution.
 *
 * <p>Top-level class with no nested types to satisfy {@code :verifyMixinPackageLayout}.</p>
 */
final class LightspeedCoordinator {
    static final String LIGHTSPEED_MOD_ID = "lightspeed";
    static final String VERIFIED_LIGHTSPEED_VERSION = "1.18.2-1.1.0";
    static final String VERIFIED_LIGHTSPEED_SHA256 =
            "7e8ddecda4de01eab55d97dbaa749ff002638c859e1f2196de0eeb0961492fa4";
    static final String GLOBAL_CACHE_CLASS = "com.ccr4ft3r.lightspeed.cache.GlobalCache";
    static final String GLOBAL_CACHE_RESOURCE = "com/ccr4ft3r/lightspeed/cache/GlobalCache.class";
    static final String ENABLED_FIELD = "isEnabled";

    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final Object LOCK = new Object();
    private static final int MAX_DETAIL_LENGTH = 120;

    private static LightspeedStatus publishedStatus = LightspeedStatus.UNKNOWN;
    private static boolean evaluated;

    private LightspeedCoordinator() {
    }

    static LightspeedStatus coordinateAtLoad(GateFacts facts, BackportOwner resourcePackOwner) {
        return coordinateAtLoad(
                facts,
                resourcePackOwner,
                BootstrapCompareMode.enabled(),
                LightspeedCoordinator.class.getClassLoader(),
                GLOBAL_CACHE_CLASS,
                null,
                null,
                LightspeedCoordinator::logInfo,
                LightspeedCoordinator::logWarn
        );
    }

    static LightspeedStatus coordinateAtLoad(
            GateFacts facts,
            BackportOwner resourcePackOwner,
            boolean compareMode,
            ClassLoader loader,
            String globalCacheClassName,
            BiFunction<Class<?>, Path, Boolean> originCheck,
            Runnable attemptHook,
            Consumer<String> infoLog,
            Consumer<String> warnLog
    ) {
        LightspeedStatus result;
        String infoMessage = null;
        String warnMessage = null;

        synchronized (LOCK) {
            if (evaluated) {
                return publishedStatus;
            }
            if (facts == null || !facts.discoveryKnown()) {
                publishedStatus = new LightspeedStatus(
                        LightspeedStatus.STATE_UNKNOWN, false, false, "mod discovery unavailable");
                return publishedStatus;
            }
            if (!facts.lightspeedPresenceKnown) {
                publishedStatus = new LightspeedStatus(
                        LightspeedStatus.STATE_UNKNOWN, false, false, "lightspeed presence lookup failed");
                return publishedStatus;
            }
            if (!facts.lightspeedLoaded) {
                publishedStatus = LightspeedStatus.ABSENT;
                evaluated = true;
                return publishedStatus;
            }

            if (facts.physicalClient) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_CLIENT_UNTOUCHED, true, false, "physical client");
                infoMessage = "Lightspeed detected on physical client; leaving Lightspeed untouched";
            } else if (!facts.dedicatedServer) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_SERVER_SKIPPED,
                        true,
                        false,
                        "dedicated server distribution unconfirmed");
                infoMessage = "Lightspeed detected, but dedicated server distribution could not be confirmed; "
                        + "skipping Lightspeed cache suppression";
            } else if (!facts.bootstrapConfigValid) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_SERVER_SKIPPED,
                        true,
                        false,
                        "bootstrap configuration could not be validated");
                infoMessage = "Lightspeed detected on dedicated server, but bootstrap configuration could not be "
                        + "validated; skipping Lightspeed cache suppression";
            } else if (compareMode) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_SERVER_SKIPPED, true, false, "compare mode enabled");
                infoMessage = "Lightspeed detected on dedicated server, but Compare Mode is enabled; "
                        + "skipping Lightspeed cache suppression";
            } else if (!facts.commonMasterEnabled) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_SERVER_SKIPPED, true, false, "common optimizations disabled");
                infoMessage = "Lightspeed detected on dedicated server, but common optimizations are disabled; "
                        + "skipping Lightspeed cache suppression";
            } else if (!facts.suppressLightspeedCaches) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_SERVER_SKIPPED,
                        true,
                        false,
                        "compatibility.suppressLightspeedCaches=false");
                infoMessage = "Lightspeed detected on dedicated server, but compatibility.suppressLightspeedCaches=false; "
                        + "skipping Lightspeed cache suppression";
            } else if (resourcePackOwner != BackportOwner.VHA && resourcePackOwner != BackportOwner.MODERNFIX) {
                String reason = "resource-pack indexing unowned: " + resourcePackOwner;
                result = new LightspeedStatus(LightspeedStatus.STATE_SERVER_SKIPPED, true, false, reason);
                infoMessage = "Lightspeed detected on dedicated server, but " + reason
                        + "; skipping Lightspeed cache suppression";
            } else if (!facts.lightspeedSuppressionSupported || facts.lightspeedAuthorizedArchive == null) {
                result = new LightspeedStatus(
                        LightspeedStatus.STATE_SERVER_SKIPPED,
                        true,
                        false,
                        "unsupported or unverified lightspeed build");
                infoMessage = "Lightspeed detected on dedicated server, but the installed Lightspeed build is "
                        + "unsupported or unverified; skipping Lightspeed cache suppression";
            } else {
                String failure = disableGlobalCache(
                        loader,
                        globalCacheClassName,
                        facts.lightspeedAuthorizedArchive,
                        originCheck,
                        attemptHook
                );
                if (failure == null) {
                    result = new LightspeedStatus(
                            LightspeedStatus.STATE_SERVER_SUPPRESSED,
                            true,
                            true,
                            "GlobalCache.isEnabled=false (pack indexing owner: " + resourcePackOwner + ")");
                    infoMessage = "Lightspeed detected on dedicated server; set GlobalCache.isEnabled=false "
                            + "for guarded common caches (pack indexing owner: " + resourcePackOwner + ")";
                } else {
                    result = new LightspeedStatus(LightspeedStatus.STATE_SERVER_FAILED, true, false, failure);
                    warnMessage = "Lightspeed cache suppression could not be verified (" + failure
                            + "). No further changes will be attempted.";
                }
            }

            publishedStatus = result;
            evaluated = true;
        }

        if (infoMessage != null && infoLog != null) {
            infoLog.accept(infoMessage);
        } else if (warnMessage != null && warnLog != null) {
            warnLog.accept(warnMessage);
        }
        return result;
    }

    static LightspeedStatus status() {
        synchronized (LOCK) {
            return publishedStatus;
        }
    }

    static boolean isDetected() {
        synchronized (LOCK) {
            if (evaluated) {
                return publishedStatus.detected();
            }
        }
        return ForeignOverlapCoordinator.isModLoaded(LIGHTSPEED_MOD_ID);
    }

    static void resetForTest() {
        synchronized (LOCK) {
            publishedStatus = LightspeedStatus.UNKNOWN;
            evaluated = false;
        }
    }

    static boolean matchesArchiveLocation(URL location, Path expectedRealArchive) {
        if (location == null || expectedRealArchive == null) {
            return false;
        }
        try {
            String candidate = location.toExternalForm();
            if (candidate == null || candidate.isEmpty()) {
                return false;
            }
            // Reject nested archive entry separators outright (e.g. jar:file:/outer.jar!/inner.jar!/Foo.class).
            int firstSep = candidate.indexOf("!/");
            if (firstSep >= 0 && candidate.indexOf("!/", firstSep + 2) >= 0) {
                return false;
            }
            String lower = candidate.toLowerCase(Locale.ROOT);
            if (lower.startsWith("jar:")) {
                candidate = candidate.substring("jar:".length());
                int sep = candidate.indexOf("!/");
                if (sep >= 0) {
                    String entry = candidate.substring(sep + 2);
                    if (!entry.isEmpty() && !GLOBAL_CACHE_RESOURCE.equals(entry)) {
                        return false;
                    }
                    candidate = candidate.substring(0, sep);
                }
                String innerLower = candidate.toLowerCase(Locale.ROOT);
                if (innerLower.startsWith("jar:") || innerLower.startsWith("union:")
                        || innerLower.contains("!/")) {
                    return false;
                }
            } else if (lower.startsWith("union:")) {
                candidate = candidate.substring("union:".length());
                int sep = candidate.indexOf("!/");
                if (sep >= 0) {
                    String entry = candidate.substring(sep + 2);
                    if (!entry.isEmpty() && !GLOBAL_CACHE_RESOURCE.equals(entry)) {
                        return false;
                    }
                    candidate = candidate.substring(0, sep);
                }
                String innerLower = candidate.toLowerCase(Locale.ROOT);
                if (innerLower.startsWith("jar:") || innerLower.startsWith("union:")
                        || innerLower.contains("!/")) {
                    return false;
                }
                candidate = stripStrictUnionNumericSuffix(candidate);
                if (candidate == null) {
                    return false;
                }
                if (!candidate.toLowerCase(Locale.ROOT).startsWith("file:")) {
                    if (candidate.startsWith("//")) {
                        candidate = "file:" + candidate;
                    } else if (candidate.startsWith("/")) {
                        candidate = "file://" + candidate;
                    } else {
                        return false;
                    }
                }
            }
            if (!candidate.toLowerCase(Locale.ROOT).startsWith("file:")) {
                return false;
            }
            if (candidate.indexOf(' ') >= 0) {
                candidate = candidate.replace(" ", "%20");
            }
            URI uri = URI.create(candidate);
            if (!"file".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            Path resolved = Path.of(uri).toRealPath();
            Path expected = expectedRealArchive.toRealPath();
            return expected.equals(resolved);
        } catch (Exception | LinkageError failure) {
            return false;
        }
    }

    private static String disableGlobalCache(
            ClassLoader loader,
            String globalCacheClassName,
            Path expectedArchive,
            BiFunction<Class<?>, Path, Boolean> originCheck,
            Runnable attemptHook
    ) {
        try {
            if (attemptHook != null) {
                attemptHook.run();
            }
            if (loader == null || globalCacheClassName == null || globalCacheClassName.isBlank()) {
                return "missing class loader or class name";
            }
            if (expectedArchive == null) {
                return "missing_verified_archive";
            }
            Class<?> globalCache = Class.forName(globalCacheClassName, false, loader);
            if (!Modifier.isPublic(globalCache.getModifiers())) {
                return "GlobalCache class is not public";
            }
            boolean originValid;
            if (originCheck != null) {
                originValid = Boolean.TRUE.equals(originCheck.apply(globalCache, expectedArchive));
            } else {
                originValid = verifyCodeSource(globalCache, expectedArchive);
            }
            if (!originValid) {
                return "GlobalCache CodeSource did not match verified archive";
            }
            Field enabledField = globalCache.getDeclaredField(ENABLED_FIELD);
            int mods = enabledField.getModifiers();
            if (!Modifier.isPublic(mods) || !Modifier.isStatic(mods) || Modifier.isFinal(mods)) {
                return "GlobalCache.isEnabled must be public static non-final";
            }
            Class<?> fieldType = enabledField.getType();
            if (fieldType != Boolean.class && fieldType != boolean.class) {
                return "GlobalCache.isEnabled has unexpected type: " + fieldType.getName();
            }
            enabledField.set(null, Boolean.FALSE);
            Object actual = enabledField.get(null);
            if (!Boolean.FALSE.equals(actual)) {
                return "GlobalCache.isEnabled readback was " + sanitize(String.valueOf(actual));
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | AssertionError failure) {
            return "reflection_failed:" + failure.getClass().getSimpleName();
        }
    }

    private static boolean verifyCodeSource(Class<?> globalCache, Path expectedArchive) {
        ProtectionDomain domain = globalCache.getProtectionDomain();
        if (domain == null) {
            return false;
        }
        CodeSource codeSource = domain.getCodeSource();
        if (codeSource == null) {
            return false;
        }
        return matchesArchiveLocation(codeSource.getLocation(), expectedArchive);
    }

    private static String stripStrictUnionNumericSuffix(String candidate) {
        int hashIdx = candidate.lastIndexOf('#');
        int encHashIdx = candidate.toLowerCase(Locale.ROOT).lastIndexOf("%23");
        int suffixIdx = Math.max(hashIdx, encHashIdx);
        if (suffixIdx < 0) {
            return candidate;
        }
        if (suffixIdx == 0) {
            return null;
        }
        int tokenLen = suffixIdx == encHashIdx ? 3 : 1;
        String suffix = candidate.substring(suffixIdx + tokenLen);
        return isAllDigits(suffix) ? candidate.substring(0, suffixIdx) : null;
    }

    private static boolean isAllDigits(String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    private static String sanitize(String value) {
        if (value == null || value.isEmpty()) {
            return "no detail";
        }
        StringBuilder cleaned = new StringBuilder(Math.min(value.length(), MAX_DETAIL_LENGTH));
        for (int i = 0; i < value.length() && cleaned.length() < MAX_DETAIL_LENGTH; i++) {
            char ch = value.charAt(i);
            cleaned.append(Character.isISOControl(ch) ? ' ' : ch);
        }
        String result = cleaned.toString().trim();
        return result.isEmpty() ? "no detail" : result;
    }

    private static void logInfo(String message) {
        LOGGER.info("{}", message);
    }

    private static void logWarn(String message) {
        LOGGER.warn("{}", message);
    }
}
