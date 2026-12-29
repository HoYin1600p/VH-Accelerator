package dev.hoyin1600p.vhaccelerator.bootstrap;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

/** Immutable launch fallback, captured once before Forge attaches its live common config. */
public final class BootstrapCommonConfig {
    private static final Snapshot LAUNCH = Snapshot.withValidity(BootstrapCommonConfig::captureWithValidity);

    private BootstrapCommonConfig() { }

    public static boolean bool(String section, String key, boolean defaultValue) {
        return LAUNCH.bool(section, key, defaultValue);
    }

    public static boolean captureValid() {
        return LAUNCH.captureValid();
    }

    public static boolean boolValid(String section, String key) {
        return LAUNCH.boolValid(section, key);
    }

    private static CaptureResult captureWithValidity() {
        // Migration must precede the first snapshot, not run once for every distribution lookup.
        ConfigMigration.migrateCommon();
        return captureFromWithValidity(FMLPaths.CONFIGDIR.get(), FMLEnvironment.dist == Dist.CLIENT);
    }

    /**
     * Moves stale old defaults first, so the very first launch after an upgrade already gates on
     * the new default, then reads the (migrated) common file.
     */
    static Map<List<String>, Boolean> captureFrom(Path directory, boolean physicalClient) {
        return captureFromWithValidity(directory, physicalClient).values();
    }

    static CaptureResult captureFromWithValidity(Path directory, boolean physicalClient) {
        ConfigDefaultsRevision.apply(directory, physicalClient);
        return readWithValidity(resolveCommonPath(directory));
    }

    static Map<List<String>, Boolean> read(Path path) {
        return readWithValidity(path).values();
    }

    static CaptureResult readWithValidity(Path path) {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            return CaptureResult.EMPTY;
        }
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("Config path is not a regular file");
        }
        try (CommentedFileConfig config = CommentedFileConfig.of(path)) {
            config.load();
            Map<List<String>, Boolean> values = new HashMap<>();
            Set<List<String>> invalidKeys = new HashSet<>();
            Set<List<String>> tablePaths = new HashSet<>();
            collect(config, List.of(), values, invalidKeys, tablePaths);
            return new CaptureResult(
                    Map.copyOf(values), Set.copyOf(invalidKeys), Set.copyOf(tablePaths));
        }
    }

    private static Path resolveCommonPath(Path directory) {
        Path path = directory.resolve(ConfigMigration.COMMON_CONFIG);
        if (Files.isRegularFile(path)) {
            return path;
        }
        if (!Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Common config path is not a regular file");
        }
        Path legacy = directory.resolve(ConfigMigration.LEGACY_COMMON_CONFIG);
        if (Files.isRegularFile(legacy)) {
            return legacy;
        }
        if (!Files.notExists(legacy, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Legacy common config path is not a regular file");
        }
        return path;
    }

    private static void collect(UnmodifiableConfig config, List<String> prefix,
                                Map<List<String>, Boolean> values,
                                Set<List<String>> invalidKeys,
                                Set<List<String>> tablePaths) {
        config.valueMap().forEach((key, value) -> {
            List<String> path = new ArrayList<>(prefix);
            path.add(key);
            List<String> keyPath = List.copyOf(path);
            if (value instanceof Boolean bool) {
                values.put(keyPath, bool);
            } else if (value instanceof UnmodifiableConfig nested) {
                tablePaths.add(keyPath);
                collect(nested, keyPath, values, invalidKeys, tablePaths);
            } else {
                invalidKeys.add(keyPath);
            }
        });
    }

    record CaptureResult(
            Map<List<String>, Boolean> values,
            Set<List<String>> invalidKeys,
            Set<List<String>> tablePaths) {
        static final CaptureResult EMPTY = new CaptureResult(Map.of(), Set.of(), Set.of());
    }

    /** A separate capture object makes the read-once/default contract testable without game paths. */
    static final class Snapshot {
        private final Supplier<CaptureResult> loader;
        private volatile Map<List<String>, Boolean> values;
        private volatile Set<List<String>> invalidKeys = Set.of();
        private volatile Set<List<String>> tablePaths = Set.of();
        private volatile boolean captureFailed;

        Snapshot(Supplier<Map<List<String>, Boolean>> loader) {
            this.loader = () -> new CaptureResult(Map.copyOf(loader.get()), Set.of(), Set.of());
        }

        private Snapshot(Supplier<CaptureResult> loader, boolean withValidity) {
            this.loader = loader;
        }

        static Snapshot withValidity(Supplier<CaptureResult> loader) {
            return new Snapshot(loader, true);
        }

        boolean bool(String section, String key, boolean defaultValue) {
            return captureValues().getOrDefault(List.of(section, key), defaultValue);
        }

        boolean captureValid() {
            captureValues();
            return !captureFailed;
        }

        boolean boolValid(String section, String key) {
            Map<List<String>, Boolean> captured = captureValues();
            List<String> sectionPath = List.of(section);
            List<String> keyPath = List.of(section, key);
            return !captureFailed
                    && !captured.containsKey(sectionPath)
                    && !invalidKeys.contains(sectionPath)
                    && !invalidKeys.contains(keyPath)
                    && !tablePaths.contains(keyPath);
        }

        private Map<List<String>, Boolean> captureValues() {
            Map<List<String>, Boolean> captured = values;
            if (captured == null) {
                synchronized (this) {
                    captured = values;
                    if (captured == null) {
                        try {
                            CaptureResult result = loader.get();
                            captured = Map.copyOf(result.values());
                            invalidKeys = Set.copyOf(result.invalidKeys());
                            tablePaths = Set.copyOf(result.tablePaths());
                        } catch (RuntimeException | LinkageError failure) {
                            captureFailed = true;
                            invalidKeys = Set.of();
                            tablePaths = Set.of();
                            LogManager.getLogger("VH Accelerator").warn(
                                    "Could not capture common bootstrap settings; using defaults until Forge loads the config", failure);
                            captured = Map.of();
                        }
                        values = captured;
                    }
                }
            }
            return captured;
        }
    }
}
