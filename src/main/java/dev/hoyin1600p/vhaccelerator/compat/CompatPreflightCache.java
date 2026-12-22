package dev.hoyin1600p.vhaccelerator.compat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.VersionInfo;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import net.minecraftforge.fml.loading.moddiscovery.ModInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Persistent warm-launch cache for {@link CompatMixinGroups} bytecode preflight decisions.
 *
 * <p>Avoids re-reading and ASM-parsing target mod bytecode on launches where neither the mod
 * environment nor VHA's compatibility gate inputs have changed, while verifying each inspected
 * target JAR's ZIP Central Directory CRC32C so swapped JARs (even with identical filename,
 * version, size, and mtime) trigger a full scan and fail closed.</p>
 */
public final class CompatPreflightCache {
    static final int SCHEMA_VERSION = 1;
    static final String CACHE_FILE_NAME = "compat-preflight-v1.json";

    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String VHA_MOD_ID = "vhaccelerator";

    /** Resolves an internal class name (slash-separated) to its owning regular default-FS JAR, or null. */
    @FunctionalInterface
    public interface OwnerResolver {
        Path resolveOwningJar(String internalClassName);

        /**
         * Returns {@code true} if the class's package is known to be split across multiple jars or
         * owned by a non-regular/exploded source, so even an absent class cannot be safely cached.
         */
        default boolean isPackageAmbiguous(String internalClassName) {
            return false;
        }
    }

    /** Immutable cached decision for one compatibility group. */
    public static final class GroupRecord {
        public final boolean allowed;
        public final String reason;
        public final Set<String> expected;
        public final Map<String, String> targetJars;
        public final boolean verifyNextLaunch;
        public final CommonCompatibilityAudit.Result commonSideAudit;

        public GroupRecord(
                boolean allowed,
                String reason,
                Collection<String> expected,
                Map<String, String> targetJars,
                boolean verifyNextLaunch
        ) {
            this(allowed, reason, expected, targetJars, verifyNextLaunch, null);
        }

        public GroupRecord(
                boolean allowed,
                String reason,
                Collection<String> expected,
                Map<String, String> targetJars,
                boolean verifyNextLaunch,
                CommonCompatibilityAudit.Result commonSideAudit
        ) {
            this.allowed = allowed;
            this.reason = reason == null ? "" : reason;
            this.expected = Collections.unmodifiableSet(new LinkedHashSet<>(expected));
            this.targetJars = Collections.unmodifiableMap(new TreeMap<>(targetJars));
            this.verifyNextLaunch = verifyNextLaunch;
            this.commonSideAudit = commonSideAudit;
        }
    }

    private final Path cacheFile;
    private final String environmentKey;
    private final OwnerResolver ownerResolver;
    private final Map<String, String> liveJarFingerprints = new HashMap<>();
    private final Map<String, GroupRecord> loadedGroups = new LinkedHashMap<>();
    private final Map<String, GroupRecord> currentGroups = new LinkedHashMap<>();
    private final boolean environmentMatched;
    private boolean dirty;
    private volatile boolean poisoned;

    CompatPreflightCache(
            Path cacheFile,
            String environmentKey,
            OwnerResolver ownerResolver
    ) {
        this.cacheFile = cacheFile;
        this.environmentKey = environmentKey;
        this.ownerResolver = ownerResolver;
        this.environmentMatched = loadExisting();
    }

    /**
     * Builds the runtime cache from FML's {@link LoadingModList} and {@link FMLPaths}.
     * Returns {@code null} (caching disabled, full scan used) when debug diagnostics are active,
     * FML discovery is unavailable, or VHA itself is running from an exploded non-JAR directory.
     */
    public static CompatPreflightCache createRuntime(
            List<String> configuredMixins,
            BiPredicate<String, String> gate,
            String physicalSide,
            boolean compareMode,
            boolean debugDiagnostics
    ) {
        if (debugDiagnostics) {
            return null;
        }
        try {
            LoadingModList modList = LoadingModList.get();
            if (modList == null) {
                return null;
            }
            ModFileInfo vhaFileInfo = modList.getModFileById(VHA_MOD_ID);
            if (vhaFileInfo == null || vhaFileInfo.getFile() == null) {
                return null;
            }
            Path vhaJarPath = regularDefaultPath(vhaFileInfo.getFile().getFilePath());
            if (vhaJarPath == null) {
                // Exploded dev/IDE directory: never serve stale preflight cache.
                return null;
            }
            String vhaJarFp = ZipCentralDirectoryFingerprint.compute(vhaJarPath);
            if (vhaJarFp == null) {
                return null;
            }
            String vhaVersion = vhaFileInfo.getMods().stream()
                    .filter(m -> VHA_MOD_ID.equals(m.getModId()))
                    .map(m -> m.getVersion().toString())
                    .findFirst()
                    .orElse("unknown");

            Path gameDir = FMLPaths.GAMEDIR.get();
            Path modsDir = FMLPaths.MODSDIR.get();
            if (gameDir == null) {
                return null;
            }
            Path cacheFile = gameDir.resolve("cache").resolve("vhaccelerator").resolve(CACHE_FILE_NAME);

            String fmlVersion = readFmlVersionKey();
            List<String> modsDirListing = listModsDirectory(modsDir);
            List<String> modFileListing = listModFiles(modList);
            List<String> modVersions = listModVersions(modList);
            List<String> compatGateVector = buildCompatGateVector(configuredMixins, gate);

            String envKey = computeEnvironmentKey(
                    Runtime.version().toString(),
                    physicalSide,
                    fmlVersion,
                    vhaVersion,
                    vhaJarFp,
                    compareMode,
                    configuredMixins,
                    compatGateVector,
                    modsDirListing,
                    modFileListing,
                    modVersions
            );

            OwnerResolver resolver = new LazyOwnerResolver(() -> FmlOwnerResolver.from(modList));
            CompatPreflightCache cache = new CompatPreflightCache(cacheFile, envKey, resolver);
            cache.liveJarFingerprints.put(normalizePath(vhaJarPath), vhaJarFp);
            CompatPreflightErrorHandler.setActiveCache(cache);
            return cache;
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.debug("Compatibility preflight cache unavailable; using full scan", failure);
            return null;
        }
    }

    /** Computes the SHA-256 environment key from all preflight-relevant launch inputs. */
    public static String computeEnvironmentKey(
            String javaVersion,
            String physicalSide,
            String fmlVersion,
            String vhaVersion,
            String vhaJarFingerprint,
            boolean compareMode,
            List<String> configuredMixins,
            List<String> compatGateVector,
            List<String> modsDirListing,
            List<String> modFileListing,
            List<String> modVersions
    ) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            feedLine(sha, "schema=" + SCHEMA_VERSION);
            feedLine(sha, "java=" + nullSafe(javaVersion));
            feedLine(sha, "side=" + nullSafe(physicalSide));
            feedLine(sha, "fml=" + nullSafe(fmlVersion));
            feedLine(sha, "vha=" + nullSafe(vhaVersion) + "|" + nullSafe(vhaJarFingerprint));
            feedLine(sha, "compare=" + compareMode);
            feedSection(sha, "configuredMixins", configuredMixins);
            feedSection(sha, "compatGateVector", compatGateVector);
            feedSection(sha, "modsDir", modsDirListing);
            feedSection(sha, "modFiles", modFileListing);
            feedSection(sha, "mods", modVersions);
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * Evaluates {@code gate.test("", mixin)} strictly for compat mixins ({@code groupOf(mixin) != null})
     * so non-compat mixins with side effects are never touched by cache key construction.
     */
    public static List<String> buildCompatGateVector(
            List<String> configuredMixins,
            BiPredicate<String, String> gate
    ) {
        List<String> vector = new ArrayList<>();
        for (String mixin : configuredMixins) {
            if (CompatMixinGroups.groupOf(mixin) != null) {
                vector.add(mixin + "=" + gate.test("", mixin));
            }
        }
        return vector;
    }

    /**
     * Returns a validated cached record for {@code group}, or {@code null} on cache miss,
     * {@code verifyNextLaunch}, or any target JAR Central Directory mismatch.
     */
    public GroupRecord tryGetValid(String group) {
        if (!environmentMatched) {
            return null;
        }
        GroupRecord record = loadedGroups.get(group);
        if (record == null || record.verifyNextLaunch) {
            return null;
        }
        for (var entry : record.targetJars.entrySet()) {
            String jarPathStr = entry.getKey();
            String expectedFp = entry.getValue();
            if (expectedFp == null || expectedFp.isEmpty()) {
                return null;
            }
            Path jarPath;
            try {
                jarPath = Path.of(jarPathStr);
            } catch (InvalidPathException invalid) {
                return null;
            }
            String actualFp = fingerprintFor(jarPath);
            if (!expectedFp.equals(actualFp)) {
                return null;
            }
        }
        currentGroups.put(group, record);
        return record;
    }

    /**
     * Records a freshly evaluated group. If {@code cacheable} is {@code false} (for example, an
     * inspected third-party class came from an unresolvable/nested/directory source, a JAR that
     * could not be fingerprinted, or a transient bytecode read failure), the group is omitted from
     * persistence so future launches always re-evaluate it safely.
     */
    public void recordEvaluated(
            String group,
            boolean allowed,
            String reason,
            Set<String> expected,
            Map<String, String> targetJars,
            boolean cacheable
    ) {
        recordEvaluated(group, allowed, reason, expected, targetJars, cacheable, null);
    }

    public void recordEvaluated(
            String group,
            boolean allowed,
            String reason,
            Set<String> expected,
            Map<String, String> targetJars,
            boolean cacheable,
            CommonCompatibilityAudit.Result commonSideAudit
    ) {
        if (isPoisoned()) {
            return;
        }
        if (!cacheable) {
            if (currentGroups.remove(group) != null || loadedGroups.containsKey(group)) {
                dirty = true;
            }
            return;
        }
        GroupRecord fresh = new GroupRecord(allowed, reason, expected, targetJars, false, commonSideAudit);
        currentGroups.put(group, fresh);
        dirty = true;
    }

    /**
     * Permanently disables persistence for this launch after a Mixin error handler invalidated the
     * cache file, guaranteeing that no later rejection can re-create the deleted cache.
     */
    public void poison() {
        poisoned = true;
        dirty = false;
    }

    public boolean isPoisoned() {
        return poisoned || CompatPreflightErrorHandler.isSessionPoisonedFor(cacheFile);
    }

    /**
     * Marks a group for forced re-verification on the next launch and persists immediately.
     *
     * <p>Caller must hold {@link CompatMixinGroups}'s monitor lock. Disk persistence happens
     * synchronously under that lock, which is acceptable because unexpected post-apply rejections
     * are rare exceptional paths and must survive an immediate subsequent crash.</p>
     */
    public void markVerifyNextLaunch(String group) {
        if (isPoisoned()) {
            return;
        }
        GroupRecord existing = currentGroups.get(group);
        if (existing == null) {
            existing = loadedGroups.get(group);
        }
        if (existing == null) {
            return;
        }
        GroupRecord flagged = new GroupRecord(
                existing.allowed,
                existing.reason,
                existing.expected,
                existing.targetJars,
                true,
                existing.commonSideAudit
        );
        currentGroups.put(group, flagged);
        dirty = true;
        persistIfDirty();
    }

    /**
     * Atomically writes the cache file if anything changed during this launch. Called once preflight
     * finishes, so it also drops the package map, which only scans need.
     */
    public void persistIfDirty() {
        if (ownerResolver instanceof LazyOwnerResolver lazy) {
            lazy.release();
        }
        if (isPoisoned() || !dirty || cacheFile == null) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("environmentKey", environmentKey);
        JsonObject groupsObj = new JsonObject();
        for (var entry : currentGroups.entrySet()) {
            GroupRecord r = entry.getValue();
            JsonObject g = new JsonObject();
            g.addProperty("allowed", r.allowed);
            g.addProperty("reason", r.reason);
            g.addProperty("verifyNextLaunch", r.verifyNextLaunch);
            JsonArray exp = new JsonArray();
            for (String m : r.expected) {
                exp.add(m);
            }
            g.add("expected", exp);
            JsonObject jars = new JsonObject();
            for (var jarEntry : r.targetJars.entrySet()) {
                jars.addProperty(jarEntry.getKey(), jarEntry.getValue());
            }
            g.add("targetJars", jars);
            if (r.commonSideAudit != null) {
                JsonObject auditObj = new JsonObject();
                JsonArray helpers = new JsonArray();
                for (String helper : r.commonSideAudit.helperClasses()) {
                    helpers.add(helper);
                }
                auditObj.add("helperClasses", helpers);
                auditObj.addProperty("visitedMethods", r.commonSideAudit.visitedMethods());
                JsonArray auditProblems = new JsonArray();
                for (String problem : r.commonSideAudit.problems()) {
                    auditProblems.add(problem);
                }
                auditObj.add("problems", auditProblems);
                g.add("commonSideAudit", auditObj);
            }
            groupsObj.add(entry.getKey(), g);
        }
        root.add("groups", groupsObj);

        Path parent = cacheFile.getParent();
        Path tempFile = null;
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            long pid = ProcessHandle.current().pid();
            String tmpName = CACHE_FILE_NAME + "." + pid + "." + UUID.randomUUID() + ".tmp";
            tempFile = parent != null ? parent.resolve(tmpName) : Path.of(tmpName);
            Files.writeString(tempFile, GSON.toJson(root), StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, cacheFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(tempFile, cacheFile, StandardCopyOption.REPLACE_EXISTING);
            }
            if (isPoisoned()) {
                // Error handler poisoned and deleted concurrently between our entry check and move.
                Files.deleteIfExists(cacheFile);
            }
            dirty = false;
        } catch (IOException | RuntimeException failure) {
            LOGGER.debug("Could not persist compatibility preflight cache to {}", cacheFile, failure);
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Tracks every non-JDK/non-vanilla class read during one group's full scan, resolving its
     * owning JAR via {@link OwnerResolver} and fingerprinting its ZIP Central Directory.
     */
    public GroupScanTracker newScanTracker() {
        return new GroupScanTracker();
    }

    public final class GroupScanTracker {
        private final Map<String, String> targetJars = new TreeMap<>();
        private boolean cacheable = true;

        public void recordClassLookup(String internalName, boolean found) {
            if (!cacheable || internalName == null) {
                return;
            }
            String normalized = internalName.replace('.', '/');
            if (isAlwaysCoveredByEnvironmentKey(normalized)) {
                return;
            }
            if (!found) {
                // Even when a class is genuinely absent, tie it to its package's owning JAR if that
                // package exists in a loaded mod so same-size/same-mtime JAR swaps are still detected.
                if (ownerResolver != null && ownerResolver.isPackageAmbiguous(normalized)) {
                    cacheable = false;
                    return;
                }
                Path missingPkgJar = ownerResolver != null ? ownerResolver.resolveOwningJar(normalized) : null;
                if (missingPkgJar != null) {
                    recordTargetJar(missingPkgJar);
                }
                return;
            }
            Path jar = ownerResolver != null ? ownerResolver.resolveOwningJar(normalized) : null;
            if (jar == null) {
                cacheable = false;
                return;
            }
            recordTargetJar(jar);
        }

        /** Marks the group uncacheable after a non-CNFE bytecode read failure. */
        public void recordReadFailure(String internalName) {
            LOGGER.debug("Marking compatibility group uncacheable after bytecode read failure on {}", internalName);
            cacheable = false;
        }

        private void recordTargetJar(Path jar) {
            String key = normalizePath(jar);
            if (targetJars.containsKey(key)) {
                return;
            }
            String fp = fingerprintFor(jar);
            if (fp == null) {
                cacheable = false;
                return;
            }
            targetJars.put(key, fp);
        }

        public boolean isCacheable() {
            return cacheable;
        }

        public Map<String, String> targetJars() {
            return targetJars;
        }
    }

    /**
     * Classes belonging to the JDK, Minecraft, Forge, Mojang, ASM, or VHA itself are already
     * covered by {@code javaVersion}, {@code fmlVersion}, and {@code vhaJarFingerprint} in
     * {@code environmentKey}. Every other present class must resolve to a fingerprinted JAR.
     */
    static boolean isAlwaysCoveredByEnvironmentKey(String internalName) {
        return internalName.startsWith("java/")
                || internalName.startsWith("javax/")
                || internalName.startsWith("sun/")
                || internalName.startsWith("jdk/")
                || internalName.startsWith("org/w3c/")
                || internalName.startsWith("org/xml/")
                || internalName.startsWith("org/ietf/")
                || internalName.startsWith("net/minecraft/")
                || internalName.startsWith("net/minecraftforge/")
                || internalName.startsWith("com/mojang/")
                || internalName.startsWith("cpw/mods/")
                || internalName.startsWith("org/objectweb/asm/")
                || internalName.startsWith("org/spongepowered/asm/")
                || internalName.startsWith("dev/hoyin1600p/vhaccelerator/");
    }

    public Path cacheFile() {
        return cacheFile;
    }

    public String environmentKey() {
        return environmentKey;
    }

    private String fingerprintFor(Path jarPath) {
        if (jarPath == null) {
            return null;
        }
        String key = normalizePath(jarPath);
        if (liveJarFingerprints.containsKey(key)) {
            return liveJarFingerprints.get(key);
        }
        String fp = ZipCentralDirectoryFingerprint.compute(jarPath);
        liveJarFingerprints.put(key, fp);
        return fp;
    }

    private boolean loadExisting() {
        if (cacheFile == null || !Files.isRegularFile(cacheFile)) {
            return false;
        }
        try {
            String json = Files.readString(cacheFile, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return false;
            }
            JsonObject root = parsed.getAsJsonObject();
            if (!root.has("schemaVersion") || root.get("schemaVersion").getAsInt() != SCHEMA_VERSION) {
                return false;
            }
            if (!root.has("environmentKey") || !environmentKey.equals(root.get("environmentKey").getAsString())) {
                return false;
            }
            if (!root.has("groups") || !root.get("groups").isJsonObject()) {
                return false;
            }
            JsonObject groupsObj = root.getAsJsonObject("groups");
            for (var entry : groupsObj.entrySet()) {
                if (!entry.getValue().isJsonObject()) {
                    return false;
                }
                JsonObject g = entry.getValue().getAsJsonObject();
                if (!g.has("allowed") || !g.has("reason") || !g.has("expected") || !g.has("targetJars")) {
                    return false;
                }
                boolean allowed = g.get("allowed").getAsBoolean();
                String reason = g.get("reason").getAsString();
                boolean verifyNext = g.has("verifyNextLaunch") && g.get("verifyNextLaunch").getAsBoolean();
                List<String> expected = new ArrayList<>();
                for (JsonElement elem : g.getAsJsonArray("expected")) {
                    expected.add(elem.getAsString());
                }
                Map<String, String> targetJars = new TreeMap<>();
                for (var jarEntry : g.getAsJsonObject("targetJars").entrySet()) {
                    // Validate path syntax upfront so corrupt keys fail closed during load.
                    Path.of(jarEntry.getKey());
                    targetJars.put(jarEntry.getKey(), jarEntry.getValue().getAsString());
                }
                CommonCompatibilityAudit.Result sideAudit = null;
                if (g.has("commonSideAudit") && g.get("commonSideAudit").isJsonObject()) {
                    JsonObject auditObj = g.getAsJsonObject("commonSideAudit");
                    List<String> helpers = new ArrayList<>();
                    for (JsonElement elem : auditObj.getAsJsonArray("helperClasses")) {
                        helpers.add(elem.getAsString());
                    }
                    int visited = auditObj.get("visitedMethods").getAsInt();
                    List<String> auditProblems = new ArrayList<>();
                    for (JsonElement elem : auditObj.getAsJsonArray("problems")) {
                        auditProblems.add(elem.getAsString());
                    }
                    sideAudit = new CommonCompatibilityAudit.Result(helpers, visited, auditProblems);
                }
                loadedGroups.put(entry.getKey(),
                        new GroupRecord(allowed, reason, expected, targetJars, verifyNext, sideAudit));
            }
            return true;
        } catch (IOException | RuntimeException corrupt) {
            LOGGER.debug("Ignoring unreadable or corrupt compatibility preflight cache at {}", cacheFile, corrupt);
            loadedGroups.clear();
            return false;
        }
    }

    /** Builds its delegate on the first scanned class, so warm launches never build it. */
    static final class LazyOwnerResolver implements OwnerResolver {
        /** Nothing can be proven without a package map, so no group may be cached. */
        private static final OwnerResolver UNAVAILABLE = new OwnerResolver() {
            @Override
            public Path resolveOwningJar(String internalClassName) {
                return null;
            }

            @Override
            public boolean isPackageAmbiguous(String internalClassName) {
                return true;
            }
        };

        private final Supplier<? extends OwnerResolver> factory;
        private OwnerResolver delegate;

        LazyOwnerResolver(Supplier<? extends OwnerResolver> factory) {
            this.factory = factory;
        }

        private synchronized OwnerResolver delegate() {
            if (delegate == null) {
                try {
                    delegate = factory.get();
                } catch (RuntimeException | LinkageError failure) {
                    LOGGER.debug("Compatibility preflight package map unavailable; not caching scans", failure);
                    delegate = UNAVAILABLE;
                }
            }
            return delegate;
        }

        synchronized void release() {
            delegate = null;
        }

        @Override
        public Path resolveOwningJar(String internalClassName) {
            return delegate().resolveOwningJar(internalClassName);
        }

        @Override
        public boolean isPackageAmbiguous(String internalClassName) {
            return delegate().isPackageAmbiguous(internalClassName);
        }
    }

    /**
     * Resolves package ownership through FML's {@link LoadingModList} ({@code SecureJar.getPackages()})
     * rather than resource URLs, because Forge 1.18.2 loads game-layer mods via {@code union:}
     * file systems.
     */
    public static final class FmlOwnerResolver implements OwnerResolver {
        private static final Path AMBIGUOUS = Path.of("");
        private final Map<String, Path> packageToJar;

        FmlOwnerResolver(Map<String, Path> packageToJar) {
            this.packageToJar = packageToJar;
        }

        public static FmlOwnerResolver from(LoadingModList modList) {
            Map<String, Path> map = new HashMap<>();
            if (modList != null) {
                for (ModFileInfo fileInfo : modList.getModFiles()) {
                    if (fileInfo == null || fileInfo.getFile() == null || fileInfo.getFile().getSecureJar() == null) {
                        continue;
                    }
                    Path regularJar = regularDefaultPath(fileInfo.getFile().getFilePath());
                    Set<String> packages = fileInfo.getFile().getSecureJar().getPackages();
                    if (packages == null) {
                        continue;
                    }
                    for (String pkg : packages) {
                        if (pkg == null || pkg.isEmpty()) {
                            continue;
                        }
                        String slashPkg = pkg.replace('.', '/');
                        if (regularJar == null) {
                            map.put(slashPkg, AMBIGUOUS);
                        } else {
                            map.merge(slashPkg, regularJar, (a, b) -> a.equals(b) ? a : AMBIGUOUS);
                        }
                    }
                }
            }
            return new FmlOwnerResolver(map);
        }

        @Override
        public Path resolveOwningJar(String internalClassName) {
            if (internalClassName == null) {
                return null;
            }
            int lastSlash = internalClassName.lastIndexOf('/');
            String pkg = lastSlash > 0 ? internalClassName.substring(0, lastSlash) : "";
            Path resolved = packageToJar.get(pkg);
            if (resolved == null || resolved == AMBIGUOUS) {
                return null;
            }
            return resolved;
        }

        @Override
        public boolean isPackageAmbiguous(String internalClassName) {
            if (internalClassName == null) {
                return false;
            }
            int lastSlash = internalClassName.lastIndexOf('/');
            String pkg = lastSlash > 0 ? internalClassName.substring(0, lastSlash) : "";
            return packageToJar.get(pkg) == AMBIGUOUS;
        }
    }

    private static Path regularDefaultPath(Path path) {
        if (path == null || path.getFileSystem() != FileSystems.getDefault()) {
            return null;
        }
        try {
            Path normalized = path.toAbsolutePath().normalize();
            return Files.isRegularFile(normalized) ? normalized : null;
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static String normalizePath(Path path) {
        return path.toAbsolutePath().normalize().toString();
    }

    private static String readFmlVersionKey() {
        try {
            VersionInfo info = FMLLoader.versionInfo();
            if (info == null) {
                return "unknown";
            }
            return nullSafe(info.mcVersion()) + "|" + nullSafe(info.forgeVersion())
                    + "|" + nullSafe(info.mcpVersion()) + "|" + nullSafe(info.forgeGroup());
        } catch (RuntimeException | LinkageError failure) {
            return "unavailable";
        }
    }

    private static List<String> listModsDirectory(Path modsDir) {
        if (modsDir == null || !Files.isDirectory(modsDir)) {
            return List.of();
        }
        List<String> entries = new ArrayList<>();
        try (Stream<Path> stream = Files.list(modsDir)) {
            stream.sorted(Comparator.comparing(p -> p.getFileName().toString())).forEach(path -> {
                try {
                    boolean dir = Files.isDirectory(path);
                    long size = dir ? -1L : Files.size(path);
                    long mtime = Files.getLastModifiedTime(path).toMillis();
                    entries.add(path.getFileName() + "|" + (dir ? "D" : "F") + "|" + size + "|" + mtime);
                } catch (IOException ignored) {
                    entries.add(path.getFileName() + "|ERR");
                }
            });
        } catch (IOException ignored) {
        }
        return entries;
    }

    private static List<String> listModFiles(LoadingModList modList) {
        List<String> entries = new ArrayList<>();
        for (ModFileInfo fileInfo : modList.getModFiles()) {
            if (fileInfo == null || fileInfo.getFile() == null) {
                continue;
            }
            Path regular = regularDefaultPath(fileInfo.getFile().getFilePath());
            if (regular == null) {
                continue;
            }
            try {
                entries.add(regular + "|" + Files.size(regular) + "|" + Files.getLastModifiedTime(regular).toMillis());
            } catch (IOException ignored) {
                entries.add(regular + "|ERR");
            }
        }
        Collections.sort(entries);
        return entries;
    }

    private static List<String> listModVersions(LoadingModList modList) {
        List<String> entries = new ArrayList<>();
        for (ModInfo mod : modList.getMods()) {
            entries.add(mod.getModId() + "=" + mod.getVersion());
        }
        Collections.sort(entries);
        return entries;
    }

    private static void feedSection(MessageDigest sha, String header, List<String> values) {
        feedLine(sha, "[" + header + ":" + values.size() + "]");
        for (String v : values) {
            feedLine(sha, v);
        }
    }

    private static void feedLine(MessageDigest sha, String line) {
        sha.update(line.getBytes(StandardCharsets.UTF_8));
        sha.update((byte) '\n');
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }
}
