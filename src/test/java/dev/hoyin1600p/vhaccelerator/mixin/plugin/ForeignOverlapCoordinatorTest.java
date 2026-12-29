package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.backport.BackportOwner;
import dev.hoyin1600p.vhaccelerator.backport.BootstrapBackportConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCommonConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.bootstrap.ConfigMigration;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public class ForeignOverlapCoordinatorTest {
    private static final Set<String> CLINIT_EVENTS = ConcurrentHashMap.newKeySet();

    private boolean savedCompareCaptureValid;
    private Object savedCompareLaunchValue;

    @TempDir
    Path tempDir;

    @BeforeEach
    void reset() throws Exception {
        ForeignOverlapCoordinator.resetForTest();
        CLINIT_EVENTS.clear();
        savedCompareCaptureValid = readCompareCaptureValid();
        savedCompareLaunchValue = readCompareLaunchValue();
    }

    @AfterEach
    void restoreCompareState() throws Exception {
        writeCompareCaptureValid(savedCompareCaptureValid);
        writeCompareLaunchValue(savedCompareLaunchValue);
    }

    public static void recordClinit(String tag) {
        CLINIT_EVENTS.add(tag);
    }

    @Test
    void manifestInspectorChecksOnlyRegisteredMixinConfigs() throws Exception {
        Path jar = tempDir.resolve("memoryleakfix-sim.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(new Attributes.Name("MixinConfigs"), "memoryleakfix.mixins.json");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            writeEntry(out, "memoryleakfix.mixins.json", """
                    {
                      "package": "ca.fxco.memoryleakfix.mixin",
                      "mixins": ["tagKeyLeak.TagKey_internerMixin"]
                    }
                    """);
            // Unregistered legacy config must NOT block VHA's Drowned fix.
            writeEntry(out, "memoryleakfix-16.mixins.json", """
                    {
                      "package": "ca.fxco.memoryleakfix.mixin",
                      "mixins": ["drownedNavigationLeak.Drowned_navigationMixin"]
                    }
                    """);
        }

        assertTrue(ForeignManifestInspector.registersMixinInArchive(jar, "TagKey_internerMixin"));
        assertFalse(ForeignManifestInspector.registersMixinInArchive(jar, "Drowned_navigationMixin"));
        assertFalse(ForeignManifestInspector.registersMixinInArchive(jar, "NonExistentMixin"));
    }

    @Test
    void manifestInspectorFailsClosedOnMissingOrBrokenArchive() throws Exception {
        assertTrue(ForeignManifestInspector.registersMixinInArchive(tempDir.resolve("missing.jar"), "AnyMixin"));

        Path broken = tempDir.resolve("broken.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(new Attributes.Name("MixinConfigs"), "missing.mixins.json");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(broken), manifest)) {
            writeEntry(out, "other.txt", "hello");
        }
        assertTrue(ForeignManifestInspector.registersMixinInArchive(broken, "AnyMixin"));
    }

    @Test
    void canaryOverrideAcceptsExactOptionAndRejectsParentGroupFallback() {
        FakeOption exact = new FakeOption("mixin.entity.inactive_navigations");
        FakeConfig exactCfg = new FakeConfig(exact, "entity.inactive_navigations.Target");
        assertTrue(ForeignOverlapCoordinator.overrideExactOption(
                "inactive_navigations", "entity.inactive_navigations", exactCfg, "Canary"));
        assertTrue(exact.overridden);
        assertFalse(exact.overrideValue);
        assertEquals("vhaccelerator", exact.overrideMod);

        FakeOption parent = new FakeOption("mixin.entity");
        FakeConfig parentCfg = new FakeConfig(parent, "entity.inactive_navigations.Target");
        assertFalse(ForeignOverlapCoordinator.overrideExactOption(
                "inactive_navigations", "entity.inactive_navigations", parentCfg, "Canary"));
        assertFalse(parent.overridden);
    }

    @Test
    void canApplyWithoutForeignOverlapReturnsTrueWhenModNotLoaded() {
        assertTrue(ForeignOverlapCoordinator.canApplyWithoutForeignOverlap(
                "memoryleakfix", false, "TagKey_internerMixin"));
    }

    @Test
    void hasCaffeineClaimFailsClosedWithoutPriorOnLoadClaim() {
        assertTrue(ForeignOverlapCoordinator.hasCaffeineClaim(
                "inactive_navigations", "entity.inactive_navigations", false));
        assertFalse(ForeignOverlapCoordinator.hasCaffeineClaim(
                "inactive_navigations", "entity.inactive_navigations", true));
    }

    @Test
    void manifestInspectorFailsClosedWhenLoadingModListIsNull() {
        assertTrue(ForeignManifestInspector.registersMixin("memoryleakfix", "TagKey_internerMixin"));
    }

    @Test
    void lightspeedSuppressedForVhaAndModernFixOwners() throws Exception {
        for (BackportOwner owner : List.of(BackportOwner.VHA, BackportOwner.MODERNFIX)) {
            ForeignOverlapCoordinator.resetForTest();
            CLINIT_EVENTS.clear();
            String className = "com.example.ls.GlobalCache_" + owner.name();
            byte[] bytecode = generateGlobalCache(
                    className, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                    Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                    true, true, null, false);
            IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                    new URL[0], getClass().getClassLoader(), Map.of(className, bytecode));
            List<String> infos = new CopyOnWriteArrayList<>();
            List<String> warns = new CopyOnWriteArrayList<>();
            AtomicInteger attempts = new AtomicInteger();

            LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                    eligibleServerFacts(dummyArchive()), owner, false, loader, className,
                    (cls, path) -> Boolean.TRUE, attempts::incrementAndGet, infos::add, warns::add);

            assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, status.state());
            assertTrue(status.detected());
            assertTrue(status.suppressed());
            assertEquals(1, attempts.get());
            assertEquals(1, infos.size());
            assertTrue(warns.isEmpty());
            assertTrue(loader.blockedCacheUtilAttempts.isEmpty());
            assertTrue(CLINIT_EVENTS.contains(className));
            Class<?> cls = Class.forName(className, false, loader);
            assertEquals(Boolean.FALSE, cls.getDeclaredField("isEnabled").get(null));
        }
    }

    @Test
    void lightspeedSkipsModifiedMissingOrUnverifiedArchiveWithoutClinit() throws Exception {
        Path modifiedJar = tempDir.resolve("lightspeed-modified.jar");
        Files.writeString(modifiedJar, "tampered-same-version");
        assertFalse(ModPresence.matchesArchiveSha256(
                modifiedJar, LightspeedCoordinator.VERIFIED_LIGHTSPEED_SHA256));
        assertFalse(ModPresence.matchesArchiveSha256(
                tempDir.resolve("missing.jar"), LightspeedCoordinator.VERIFIED_LIGHTSPEED_SHA256));
        String expected = sha256Hex(modifiedJar);
        assertTrue(ModPresence.matchesArchiveSha256(modifiedJar, expected));

        String className = "com.example.ls.GlobalCache_Unverified";
        byte[] bytecode = generateGlobalCache(
                className, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, true, null, false);
        IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(className, bytecode));
        GateFactsBuilder b = eligibleServerFactsBuilder(dummyArchive());
        b.lightspeedSuppressionSupported = false;
        AtomicInteger attempts = new AtomicInteger();
        List<String> infos = new CopyOnWriteArrayList<>();

        LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                b.build(), BackportOwner.VHA, false, loader, className,
                (cls, path) -> Boolean.TRUE, attempts::incrementAndGet, infos::add, msg -> { });

        assertEquals(LightspeedStatus.STATE_SERVER_SKIPPED, status.state());
        assertTrue(status.detected());
        assertFalse(status.suppressed());
        assertEquals(0, attempts.get());
        assertEquals(1, infos.size());
        assertFalse(CLINIT_EVENTS.contains(className));
    }

    @Test
    void matchesArchiveLocationHandlesFileJarUnionAndRejectsMismatchOrNull() throws Exception {
        Path spacedDir = Files.createDirectories(tempDir.resolve("dir with spaces"));
        Path jar = spacedDir.resolve("lightspeed-1.18.2-1.0.5.jar");
        Files.write(jar, new byte[]{1, 2, 3});
        Path realJar = jar.toRealPath();
        Path otherJar = spacedDir.resolve("other.jar");
        Files.write(otherJar, new byte[]{4, 5, 6});

        URL fileUrl = realJar.toUri().toURL();
        URL jarUrl = new URL("jar:" + fileUrl.toExternalForm()
                + "!/com/ccr4ft3r/lightspeed/cache/GlobalCache.class");
        String rawPath = realJar.toUri().getRawPath();
        URL unionHashUrl = unionUrl("union:" + rawPath
                + "#123!/com/ccr4ft3r/lightspeed/cache/GlobalCache.class");
        URL unionEncodedHashUrl = unionUrl("union:" + rawPath
                + "%2345!/com/ccr4ft3r/lightspeed/cache/GlobalCache.class");

        assertTrue(LightspeedCoordinator.matchesArchiveLocation(fileUrl, realJar));
        assertTrue(LightspeedCoordinator.matchesArchiveLocation(jarUrl, realJar));
        assertTrue(LightspeedCoordinator.matchesArchiveLocation(unionHashUrl, realJar));
        assertTrue(LightspeedCoordinator.matchesArchiveLocation(unionEncodedHashUrl, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(otherJar.toRealPath().toUri().toURL(), realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(null, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(fileUrl, null));

        // Nested archives and malformed union suffixes must fail closed.
        URL nestedJarUrl = new URL("jar:" + fileUrl.toExternalForm() + "!/inner.jar!/Foo.class");
        URL jarUnionUrl = unionUrl("jar:" + unionHashUrl.toExternalForm() + "!/Foo.class");
        URL badUnionSuffix = unionUrl("union:" + rawPath + "#abc!/com/ccr4ft3r/lightspeed/cache/GlobalCache.class");
        URL badUnionEncodedSuffix = unionUrl("union:" + rawPath
                + "%23abc!/com/ccr4ft3r/lightspeed/cache/GlobalCache.class");
        URL emptyUnionSuffix = unionUrl("union:" + rawPath + "#!/com/ccr4ft3r/lightspeed/cache/GlobalCache.class");
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(nestedJarUrl, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(jarUnionUrl, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(badUnionSuffix, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(badUnionEncodedSuffix, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(emptyUnionSuffix, realJar));

        // Single-separator arbitrary entries (e.g. !/inner.jar) must fail closed; root (!/) and exact GlobalCache.class pass.
        URL jarInnerEntry = new URL("jar:" + fileUrl.toExternalForm() + "!/inner.jar");
        URL unionInnerEntry = unionUrl("union:" + rawPath + "#123!/inner.jar");
        URL jarRootUrl = new URL("jar:" + fileUrl.toExternalForm() + "!/");
        URL unionRootUrl = unionUrl("union:" + rawPath + "#123!/");
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(jarInnerEntry, realJar));
        assertFalse(LightspeedCoordinator.matchesArchiveLocation(unionInnerEntry, realJar));
        assertTrue(LightspeedCoordinator.matchesArchiveLocation(jarRootUrl, realJar));
        assertTrue(LightspeedCoordinator.matchesArchiveLocation(unionRootUrl, realJar));
    }

    @Test
    void malformedBootstrapConfigInvalidatesCaptureWhileOptOutSurvivesSnapshot() throws Exception {
        Path malformed = tempDir.resolve("malformed.toml");
        Files.writeString(malformed, "[unterminated\n");
        Object badSnapshot = newBootstrapSnapshot(() -> readBootstrapConfig(malformed));
        assertTrue(snapshotBool(badSnapshot, "compatibility", "suppressLightspeedCaches", true));
        assertFalse(snapshotCaptureValid(badSnapshot));

        Path validOptOut = tempDir.resolve("optout.toml");
        Files.writeString(validOptOut, "[compatibility]\nsuppressLightspeedCaches = false\n");
        Object optOutSnapshot = newBootstrapSnapshot(() -> readBootstrapConfig(validOptOut));
        assertTrue(snapshotCaptureValid(optOutSnapshot));
        assertFalse(snapshotBool(optOutSnapshot, "compatibility", "suppressLightspeedCaches", true));

        GateFactsBuilder b = eligibleServerFactsBuilder(dummyArchive());
        b.bootstrapConfigValid = snapshotCaptureValid(badSnapshot);
        List<String> infos = new CopyOnWriteArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                b.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                "com.example.NeverLoaded", (cls, path) -> Boolean.TRUE,
                attempts::incrementAndGet, infos::add, msg -> { });
        assertEquals(LightspeedStatus.STATE_SERVER_SKIPPED, status.state());
        assertEquals(0, attempts.get());
        assertEquals(1, infos.size());
    }

    @Test
    void wrongTypedBootstrapKeysAndLegacyFallbackAreValidatedStrictly() throws Exception {
        // Quoted "false" suppressLightspeedCaches -> boolValid false, unrelated key remains valid.
        Path quotedSuppress = tempDir.resolve("quoted-suppress.toml");
        Files.writeString(quotedSuppress,
                "[optimizations]\nenableCommonOptimizations = true\n"
                        + "[compatibility]\nsuppressLightspeedCaches = \"false\"\n");
        Object quotedSnapshot = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(quotedSuppress));
        assertTrue(snapshotBoolValid(quotedSnapshot, "optimizations", "enableCommonOptimizations"));
        assertFalse(snapshotBoolValid(quotedSnapshot, "compatibility", "suppressLightspeedCaches"));
        GateFactsBuilder quotedFacts = eligibleServerFactsBuilder(dummyArchive());
        quotedFacts.bootstrapConfigValid = snapshotBoolValid(quotedSnapshot, "compatibility", "suppressLightspeedCaches");
        AtomicInteger quotedAttempts = new AtomicInteger();
        LightspeedStatus quotedStatus = LightspeedCoordinator.coordinateAtLoad(
                quotedFacts.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                "com.example.NeverLoaded", (cls, path) -> Boolean.TRUE,
                quotedAttempts::incrementAndGet, msg -> { }, msg -> { });
        assertEquals(LightspeedStatus.STATE_SERVER_SKIPPED, quotedStatus.state());
        assertEquals(0, quotedAttempts.get());

        // Non-Boolean enableCommonOptimizations = 0 -> boolValid false.
        Path intMaster = tempDir.resolve("int-master.toml");
        Files.writeString(intMaster, "[optimizations]\nenableCommonOptimizations = 0\n");
        Object intSnapshot = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(intMaster));
        assertFalse(snapshotBoolValid(intSnapshot, "optimizations", "enableCommonOptimizations"));
        assertTrue(snapshotBoolValid(intSnapshot, "compatibility", "suppressLightspeedCaches"));

        // Missing file and missing key -> valid defaults.
        Path missingFile = tempDir.resolve("does-not-exist.toml");
        Object missingSnapshot = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(missingFile));
        assertTrue(snapshotCaptureValid(missingSnapshot));
        assertTrue(snapshotBoolValid(missingSnapshot, "optimizations", "enableCommonOptimizations"));
        assertTrue(snapshotBoolValid(missingSnapshot, "compatibility", "suppressLightspeedCaches"));
        assertTrue(snapshotBool(missingSnapshot, "compatibility", "suppressLightspeedCaches", true));

        // Failed legacy copy: COMMON_CONFIG missing, LEGACY_COMMON_CONFIG has enableCommonOptimizations = false.
        Path legacyDir = Files.createDirectories(tempDir.resolve("legacy-config"));
        Files.writeString(legacyDir.resolve(ConfigMigration.LEGACY_COMMON_CONFIG),
                "[optimizations]\nenableCommonOptimizations = false\n");
        Map<List<String>, Boolean> legacyValues = captureBootstrapFrom(legacyDir, false);
        assertEquals(Boolean.FALSE, legacyValues.get(List.of("optimizations", "enableCommonOptimizations")));

        // BootstrapCompareMode: missing file valid, valid true, quoted "true" invalid+false, malformed invalid+false.
        Path compareMissingDir = Files.createDirectories(tempDir.resolve("cmp-missing"));
        assertFalse(invokeCompareRead(compareMissingDir));
        assertTrue(readCompareCaptureValid());

        Path compareTrueDir = Files.createDirectories(tempDir.resolve("cmp-true"));
        Files.writeString(compareTrueDir.resolve(ConfigMigration.COMMON_CONFIG),
                "[diagnostics]\ncompareMode = true\n");
        assertTrue(invokeCompareRead(compareTrueDir));
        assertTrue(readCompareCaptureValid());

        Path compareQuotedDir = Files.createDirectories(tempDir.resolve("cmp-quoted"));
        Files.writeString(compareQuotedDir.resolve(ConfigMigration.COMMON_CONFIG),
                "[diagnostics]\ncompareMode = \"true\"\n");
        assertFalse(invokeCompareRead(compareQuotedDir));
        assertFalse(readCompareCaptureValid());

        Path compareBadDir = Files.createDirectories(tempDir.resolve("cmp-bad"));
        Files.writeString(compareBadDir.resolve(ConfigMigration.COMMON_CONFIG), "[unterminated\n");
        assertFalse(invokeCompareRead(compareBadDir));
        assertFalse(readCompareCaptureValid());

        // BootstrapBackportConfig: invalid non-boolean RESOURCE_PACK_INDEXING key is flagged.
        List<String> packKeyPath = List.of("optimizations", BackportFeature.RESOURCE_PACK_INDEXING.configKey());
        EnumSet<BackportFeature> invalidBackports = EnumSet.noneOf(BackportFeature.class);
        invokeBackportResolveWithValidity(
                path -> packKeyPath.equals(path) ? "yes" : null,
                invalidBackports);
        assertTrue(invalidBackports.contains(BackportFeature.RESOURCE_PACK_INDEXING));
    }

    @Test
    void tableValuedLeavesScalarSectionsDirectoryPathsAndUnrelatedTablesValidatedStrictly() throws Exception {
        // Table-valued suppressLightspeedCaches = {} -> boolValid false, zero reflection attempts.
        Path emptyTableSuppress = tempDir.resolve("empty-table-suppress.toml");
        Files.writeString(emptyTableSuppress, "[compatibility.suppressLightspeedCaches]\n");
        Object emptyTableSnap = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(emptyTableSuppress));
        assertFalse(snapshotBoolValid(emptyTableSnap, "compatibility", "suppressLightspeedCaches"));
        GateFactsBuilder emptyTableFacts = eligibleServerFactsBuilder(dummyArchive());
        emptyTableFacts.bootstrapConfigValid = snapshotBoolValid(
                emptyTableSnap, "compatibility", "suppressLightspeedCaches");
        AtomicInteger emptyTableAttempts = new AtomicInteger();
        assertEquals(
                LightspeedStatus.STATE_SERVER_SKIPPED,
                LightspeedCoordinator.coordinateAtLoad(
                        emptyTableFacts.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                        "com.example.NeverLoaded", (cls, path) -> Boolean.TRUE,
                        emptyTableAttempts::incrementAndGet, msg -> { }, msg -> { }).state());
        assertEquals(0, emptyTableAttempts.get());

        // Table-valued suppressLightspeedCaches = { enabled = false } -> boolValid false, zero reflection attempts.
        ForeignOverlapCoordinator.resetForTest();
        Path nestedTableSuppress = tempDir.resolve("nested-table-suppress.toml");
        Files.writeString(nestedTableSuppress, "[compatibility.suppressLightspeedCaches]\nenabled = false\n");
        Object nestedTableSnap = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(nestedTableSuppress));
        assertFalse(snapshotBoolValid(nestedTableSnap, "compatibility", "suppressLightspeedCaches"));
        GateFactsBuilder nestedTableFacts = eligibleServerFactsBuilder(dummyArchive());
        nestedTableFacts.bootstrapConfigValid = snapshotBoolValid(
                nestedTableSnap, "compatibility", "suppressLightspeedCaches");
        AtomicInteger nestedTableAttempts = new AtomicInteger();
        assertEquals(
                LightspeedStatus.STATE_SERVER_SKIPPED,
                LightspeedCoordinator.coordinateAtLoad(
                        nestedTableFacts.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                        "com.example.NeverLoaded", (cls, path) -> Boolean.TRUE,
                        nestedTableAttempts::incrementAndGet, msg -> { }, msg -> { }).state());
        assertEquals(0, nestedTableAttempts.get());

        // Table-valued enableCommonOptimizations = {} -> boolValid false, zero reflection attempts.
        ForeignOverlapCoordinator.resetForTest();
        Path emptyTableMaster = tempDir.resolve("empty-table-master.toml");
        Files.writeString(emptyTableMaster, "[optimizations.enableCommonOptimizations]\n");
        Object emptyMasterSnap = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(emptyTableMaster));
        assertFalse(snapshotBoolValid(emptyMasterSnap, "optimizations", "enableCommonOptimizations"));
        GateFactsBuilder emptyMasterFacts = eligibleServerFactsBuilder(dummyArchive());
        emptyMasterFacts.bootstrapConfigValid = snapshotBoolValid(
                emptyMasterSnap, "optimizations", "enableCommonOptimizations");
        AtomicInteger emptyMasterAttempts = new AtomicInteger();
        assertEquals(
                LightspeedStatus.STATE_SERVER_SKIPPED,
                LightspeedCoordinator.coordinateAtLoad(
                        emptyMasterFacts.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                        "com.example.NeverLoaded", (cls, path) -> Boolean.TRUE,
                        emptyMasterAttempts::incrementAndGet, msg -> { }, msg -> { }).state());
        assertEquals(0, emptyMasterAttempts.get());

        // Scalar compatibility, optimizations, and diagnostics sections -> relevant capture invalid.
        Path scalarCompat = tempDir.resolve("scalar-compat.toml");
        Files.writeString(scalarCompat, "compatibility = false\n");
        Object scalarCompatSnap = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(scalarCompat));
        assertFalse(snapshotBoolValid(scalarCompatSnap, "compatibility", "suppressLightspeedCaches"));
        assertTrue(snapshotBoolValid(scalarCompatSnap, "optimizations", "enableCommonOptimizations"));

        Path scalarOpt = tempDir.resolve("scalar-opt.toml");
        Files.writeString(scalarOpt, "optimizations = false\n");
        Object scalarOptSnap = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(scalarOpt));
        assertFalse(snapshotBoolValid(scalarOptSnap, "optimizations", "enableCommonOptimizations"));
        assertTrue(snapshotBoolValid(scalarOptSnap, "compatibility", "suppressLightspeedCaches"));

        EnumSet<BackportFeature> scalarOptBackports = EnumSet.noneOf(BackportFeature.class);
        invokeBackportResolveWithValidity(
                path -> List.of("optimizations").equals(path) ? Boolean.FALSE : null,
                scalarOptBackports);
        assertTrue(scalarOptBackports.contains(BackportFeature.RESOURCE_PACK_INDEXING));

        Path scalarDiagDir = Files.createDirectories(tempDir.resolve("scalar-diag"));
        Files.writeString(scalarDiagDir.resolve(ConfigMigration.COMMON_CONFIG), "diagnostics = false\n");
        boolean prevValid = readCompareCaptureValid();
        Object prevLaunch = readCompareLaunchValue();
        try {
            assertFalse(invokeCompareRead(scalarDiagDir));
            assertFalse(readCompareCaptureValid());
        } finally {
            writeCompareCaptureValid(prevValid);
            writeCompareLaunchValue(prevLaunch);
        }

        // Existing directory named vhaccelerator-common.toml -> invalid capture (fail closed).
        Path dirAsCommon = Files.createDirectories(tempDir.resolve("dir-as-common"));
        Files.createDirectories(dirAsCommon.resolve(ConfigMigration.COMMON_CONFIG));
        Object dirSnap = newBootstrapSnapshotWithValidity(
                () -> readBootstrapConfigWithValidity(dirAsCommon.resolve(ConfigMigration.COMMON_CONFIG)));
        assertFalse(snapshotCaptureValid(dirSnap));
        assertFalse(snapshotBoolValid(dirSnap, "compatibility", "suppressLightspeedCaches"));
        try {
            assertFalse(invokeCompareRead(dirAsCommon));
            assertFalse(readCompareCaptureValid());
        } finally {
            writeCompareCaptureValid(prevValid);
            writeCompareLaunchValue(prevLaunch);
        }

        // Truly absent section or key and unrelated legitimate table/integer -> relevant Booleans stay valid.
        Path unrelated = tempDir.resolve("unrelated.toml");
        Files.writeString(unrelated,
                "[compatibility]\n"
                        + "unrelatedCount = 42\n"
                        + "[compatibility.nestedTable]\n"
                        + "label = \"hello\"\n");
        Object unrelatedSnap = newBootstrapSnapshotWithValidity(() -> readBootstrapConfigWithValidity(unrelated));
        assertTrue(snapshotCaptureValid(unrelatedSnap));
        assertTrue(snapshotBoolValid(unrelatedSnap, "compatibility", "suppressLightspeedCaches"));
        assertTrue(snapshotBoolValid(unrelatedSnap, "optimizations", "enableCommonOptimizations"));
        assertTrue(snapshotBool(unrelatedSnap, "compatibility", "suppressLightspeedCaches", true));
        assertTrue(snapshotBool(unrelatedSnap, "optimizations", "enableCommonOptimizations", true));
    }

    @Test
    void unknownLightspeedPresenceRetriesAndNullArchiveSkipsWithoutClinit() throws Exception {
        GateFactsBuilder unknownPresence = eligibleServerFactsBuilder(dummyArchive());
        unknownPresence.lightspeedPresenceKnown = false;
        List<String> infos = new CopyOnWriteArrayList<>();
        List<String> warns = new CopyOnWriteArrayList<>();

        LightspeedStatus first = LightspeedCoordinator.coordinateAtLoad(
                unknownPresence.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                "com.example.Never", (cls, path) -> Boolean.TRUE, null, infos::add, warns::add);
        assertEquals(LightspeedStatus.STATE_UNKNOWN, first.state());
        assertTrue(infos.isEmpty());
        assertTrue(warns.isEmpty());

        String className = "com.example.ls.GlobalCache_PresenceRetry";
        byte[] bytecode = generateGlobalCache(
                className, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, true, null, false);
        IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(className, bytecode));
        LightspeedStatus second = LightspeedCoordinator.coordinateAtLoad(
                eligibleServerFacts(dummyArchive()), BackportOwner.VHA, false, loader, className,
                (cls, path) -> Boolean.TRUE, null, infos::add, warns::add);
        assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, second.state());

        // Supported=true with null archive must skip cleanly with zero <clinit> and zero mutation.
        ForeignOverlapCoordinator.resetForTest();
        CLINIT_EVENTS.clear();
        String nullArchiveClass = "com.example.ls.GlobalCache_NullArchive";
        byte[] nullArchiveBytes = generateGlobalCache(
                nullArchiveClass, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, true, null, false);
        IsolatedNonClientClassLoader nullArchiveLoader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(nullArchiveClass, nullArchiveBytes));
        GateFactsBuilder nullArchiveFacts = eligibleServerFactsBuilder(null);
        nullArchiveFacts.lightspeedSuppressionSupported = true;
        AtomicInteger attempts = new AtomicInteger();
        LightspeedStatus skipped = LightspeedCoordinator.coordinateAtLoad(
                nullArchiveFacts.build(), BackportOwner.VHA, false, nullArchiveLoader, nullArchiveClass,
                (cls, path) -> Boolean.TRUE, attempts::incrementAndGet, msg -> { }, msg -> { });
        assertEquals(LightspeedStatus.STATE_SERVER_SKIPPED, skipped.state());
        assertFalse(skipped.suppressed());
        assertEquals(0, attempts.get());
        assertFalse(CLINIT_EVENTS.contains(nullArchiveClass));
    }

    @Test
    void skipsClientUnknownDistCompareModeMasterOffOptOutAndUnownedPackIndexing() throws Exception {
        Path archive = dummyArchive();
        String sentinelClass = "com.example.ls.ShouldNeverLoad";
        String[] labels = {
                "client", "unknownDist", "compareMode", "masterOff",
                "optOut", "ownerDisabled", "ownerUnavailable", "ownerNull"
        };
        for (String label : labels) {
            ForeignOverlapCoordinator.resetForTest();
            GateFactsBuilder b = eligibleServerFactsBuilder(archive);
            boolean compareMode = false;
            BackportOwner owner = BackportOwner.VHA;
            if ("client".equals(label)) {
                b.physicalClient = true;
                b.dedicatedServer = false;
            } else if ("unknownDist".equals(label)) {
                b.physicalClient = false;
                b.dedicatedServer = false;
            } else if ("compareMode".equals(label)) {
                compareMode = true;
            } else if ("masterOff".equals(label)) {
                b.commonMasterEnabled = false;
            } else if ("optOut".equals(label)) {
                b.suppressLightspeedCaches = false;
            } else if ("ownerDisabled".equals(label)) {
                owner = BackportOwner.DISABLED;
            } else if ("ownerUnavailable".equals(label)) {
                owner = BackportOwner.UNAVAILABLE;
            } else if ("ownerNull".equals(label)) {
                owner = null;
            }
            AtomicInteger attempts = new AtomicInteger();
            List<String> infos = new CopyOnWriteArrayList<>();
            LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                    b.build(), owner, compareMode, getClass().getClassLoader(),
                    sentinelClass, null, attempts::incrementAndGet, infos::add, msg -> { });
            if ("client".equals(label)) {
                assertEquals(LightspeedStatus.STATE_CLIENT_UNTOUCHED, status.state(), label);
            } else {
                assertEquals(LightspeedStatus.STATE_SERVER_SKIPPED, status.state(), label);
            }
            assertTrue(status.detected(), label);
            assertFalse(status.suppressed(), label);
            assertEquals(0, attempts.get(), label);
            assertEquals(1, infos.size(), label);
        }
    }

    @Test
    void unknownDiscoveryRetriesAndCompletedStateNeverRegresses() throws Exception {
        GateFactsBuilder unknownBuilder = new GateFactsBuilder();
        unknownBuilder.modListKnown = false;
        unknownBuilder.modDiscoveryFailed = true;
        List<String> infos = new CopyOnWriteArrayList<>();
        List<String> warns = new CopyOnWriteArrayList<>();

        LightspeedStatus first = LightspeedCoordinator.coordinateAtLoad(
                unknownBuilder.build(), BackportOwner.VHA, false, getClass().getClassLoader(),
                "com.example.Never", null, null, infos::add, warns::add);
        assertEquals(LightspeedStatus.STATE_UNKNOWN, first.state());
        assertTrue(infos.isEmpty());
        assertTrue(warns.isEmpty());

        String className = "com.example.ls.GlobalCache_Retry";
        byte[] bytecode = generateGlobalCache(
                className, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, true, null, false);
        IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(className, bytecode));
        GateFacts validFacts = eligibleServerFacts(dummyArchive());

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch ready = new CountDownLatch(8);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<LightspeedStatus>> futures = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                final boolean useUnknown = (i % 2 == 0);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return LightspeedCoordinator.coordinateAtLoad(
                            useUnknown ? unknownBuilder.build() : validFacts,
                            BackportOwner.VHA, false, loader, className,
                            (cls, path) -> Boolean.TRUE, null, infos::add, warns::add);
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<LightspeedStatus> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, ForeignOverlapCoordinator.lightspeedStatus().state());
        // Calling again with UNKNOWN must never regress a completed state.
        LightspeedStatus afterUnknown = LightspeedCoordinator.coordinateAtLoad(
                unknownBuilder.build(), BackportOwner.VHA, false, loader, className,
                (cls, path) -> Boolean.TRUE, null, infos::add, warns::add);
        assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, afterUnknown.state());
    }

    @Test
    void inheritedPublicFieldFailsWithoutInitializingSuperOrSubclass() throws Exception {
        String superName = "com.example.ls.SuperCache";
        String subName = "com.example.ls.SubCache";
        byte[] superBytes = generateGlobalCache(
                superName, Opcodes.ACC_PUBLIC,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, true, null, false);
        byte[] subBytes = generateSubclass(subName, superName);
        IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(superName, superBytes, subName, subBytes));
        List<String> warns = new CopyOnWriteArrayList<>();

        LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                eligibleServerFacts(dummyArchive()), BackportOwner.VHA, false, loader, subName,
                (cls, path) -> Boolean.TRUE, null, msg -> { }, warns::add);

        assertEquals(LightspeedStatus.STATE_SERVER_FAILED, status.state());
        assertFalse(status.suppressed());
        assertEquals(1, warns.size());
        assertFalse(CLINIT_EVENTS.contains(superName));
        assertFalse(CLINIT_EVENTS.contains(subName));
    }

    @Test
    void invalidDeclaredFieldsClassesAndOriginFailWithoutClinit() throws Exception {
        Path expectedJar = tempDir.resolve("expected.jar");
        Files.write(expectedJar, new byte[]{1});

        String[] cases = {
                "finalField", "instanceField", "stringField",
                "packagePrivateClass", "missingField", "missingClass", "wrongOrigin"
        };
        for (String label : cases) {
            ForeignOverlapCoordinator.resetForTest();
            CLINIT_EVENTS.clear();
            String className = "com.example.ls.Invalid_" + label;
            Map<String, byte[]> classes = switch (label) {
                case "finalField" -> Map.of(className, generateGlobalCache(
                        className, Opcodes.ACC_PUBLIC,
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                        "Ljava/lang/Boolean;", true, true, null, false));
                case "instanceField" -> Map.of(className, generateGlobalCache(
                        className, Opcodes.ACC_PUBLIC,
                        Opcodes.ACC_PUBLIC,
                        "Ljava/lang/Boolean;", true, true, null, false));
                case "stringField" -> Map.of(className, generateGlobalCache(
                        className, Opcodes.ACC_PUBLIC,
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "Ljava/lang/String;", true, true, null, false));
                case "packagePrivateClass" -> Map.of(className, generateGlobalCache(
                        className, 0,
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "Ljava/lang/Boolean;", true, true, null, false));
                case "missingField" -> Map.of(className, generateGlobalCache(
                        className, Opcodes.ACC_PUBLIC,
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "Ljava/lang/Boolean;", false, true, null, false));
                case "missingClass" -> Map.of();
                case "wrongOrigin" -> Map.of(className, generateGlobalCache(
                        className, Opcodes.ACC_PUBLIC,
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "Ljava/lang/Boolean;", true, true, null, false));
                default -> throw new AssertionError(label);
            };
            IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                    new URL[0], getClass().getClassLoader(), classes);
            GateFacts facts = eligibleServerFacts(expectedJar);
            List<String> warns = new CopyOnWriteArrayList<>();

            LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                    facts, BackportOwner.VHA, false, loader, className,
                    (cls, path) -> "wrongOrigin".equals(label) ? Boolean.FALSE : Boolean.TRUE,
                    null, msg -> { }, warns::add);

            assertEquals(LightspeedStatus.STATE_SERVER_FAILED, status.state(), label);
            assertFalse(status.suppressed(), label);
            assertEquals(1, warns.size(), label);
            assertFalse(CLINIT_EVENTS.contains(className), label);
        }
    }

    @Test
    void alreadyDisabledBooleanAndPrimitiveBooleanSucceedStably() throws Exception {
        String boxedName = "com.example.ls.BoxedFalse";
        byte[] boxedBytes = generateGlobalCache(
                boxedName, Opcodes.ACC_PUBLIC,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, false, null, false);
        IsolatedNonClientClassLoader boxedLoader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(boxedName, boxedBytes));
        LightspeedStatus boxedStatus = LightspeedCoordinator.coordinateAtLoad(
                eligibleServerFacts(dummyArchive()), BackportOwner.VHA, false, boxedLoader, boxedName,
                (cls, path) -> Boolean.TRUE, null, msg -> { }, msg -> { });
        assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, boxedStatus.state());
        assertEquals(Boolean.FALSE, Class.forName(boxedName, false, boxedLoader).getDeclaredField("isEnabled").get(null));

        ForeignOverlapCoordinator.resetForTest();
        String primName = "com.example.ls.PrimitiveBool";
        byte[] primBytes = generateGlobalCache(
                primName, Opcodes.ACC_PUBLIC,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Z",
                true, true, null, false);
        IsolatedNonClientClassLoader primLoader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(primName, primBytes));
        LightspeedStatus primStatus = LightspeedCoordinator.coordinateAtLoad(
                eligibleServerFacts(dummyArchive()), BackportOwner.VHA, false, primLoader, primName,
                (cls, path) -> Boolean.TRUE, null, msg -> { }, msg -> { });
        assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, primStatus.state());
        assertEquals(false, Class.forName(primName, false, primLoader).getDeclaredField("isEnabled").get(null));
    }

    @Test
    void throwingAndAssertionErrorClinitsFailClosedWithoutEscaping() throws Exception {
        Path archive = dummyArchive();
        String[] throwTypes = {
                "java/lang/IllegalStateException",
                "java/lang/AssertionError"
        };
        for (int i = 0; i < throwTypes.length; i++) {
            ForeignOverlapCoordinator.resetForTest();
            String className = "com.example.ls.Throwing_" + i;
            byte[] bytecode = generateGlobalCache(
                    className, Opcodes.ACC_PUBLIC,
                    Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                    true, true, throwTypes[i], false);
            IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                    new URL[0], getClass().getClassLoader(), Map.of(className, bytecode));
            List<String> warns = new CopyOnWriteArrayList<>();

            LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                    eligibleServerFacts(archive), BackportOwner.VHA, false, loader, className,
                    (cls, path) -> Boolean.TRUE, null, msg -> { }, warns::add);

            assertEquals(LightspeedStatus.STATE_SERVER_FAILED, status.state(), throwTypes[i]);
            assertFalse(status.suppressed(), throwTypes[i]);
            String expectedReason = "java/lang/AssertionError".equals(throwTypes[i])
                    ? "reflection_failed:AssertionError"
                    : "reflection_failed:ExceptionInInitializerError";
            assertEquals(expectedReason, status.reason(), throwTypes[i]);
            assertEquals(1, warns.size(), throwTypes[i]);
            assertFalse(warns.get(0).contains("\n") || warns.get(0).contains("\r"), throwTypes[i]);
        }

        // Control chars and host filesystem paths in raw exceptions never leak into published reason.
        ForeignOverlapCoordinator.resetForTest();
        List<String> sanitizedWarns = new CopyOnWriteArrayList<>();
        LightspeedStatus leaked = LightspeedCoordinator.coordinateAtLoad(
                eligibleServerFacts(archive), BackportOwner.VHA, false, getClass().getClassLoader(),
                "com.example.Never", (cls, path) -> Boolean.TRUE,
                () -> { throw new IllegalStateException("boom\t\r\nC:\\Users\\secret\\file.jar"); },
                msg -> { }, sanitizedWarns::add);
        assertEquals(LightspeedStatus.STATE_SERVER_FAILED, leaked.state());
        assertEquals("reflection_failed:IllegalStateException", leaked.reason());
        assertFalse(leaked.reason().contains("secret"));
        assertFalse(leaked.reason().contains("C:\\Users"));
        assertTrue(leaked.reason().chars().noneMatch(Character::isISOControl));
        assertEquals(1, sanitizedWarns.size());
        assertFalse(sanitizedWarns.get(0).contains("secret"));
    }

    @Test
    void concurrentEvaluationAttemptsAndLogsExactlyOnce() throws Exception {
        String className = "com.example.ls.ConcurrentCache";
        byte[] bytecode = generateGlobalCache(
                className, Opcodes.ACC_PUBLIC,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/Boolean;",
                true, true, null, false);
        IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                new URL[0], getClass().getClassLoader(), Map.of(className, bytecode));
        AtomicInteger attempts = new AtomicInteger();
        List<String> infos = new CopyOnWriteArrayList<>();
        List<String> warns = new CopyOnWriteArrayList<>();
        GateFacts facts = eligibleServerFacts(dummyArchive());

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch ready = new CountDownLatch(8);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<LightspeedStatus>> futures = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return LightspeedCoordinator.coordinateAtLoad(
                            facts, BackportOwner.VHA, false, loader, className,
                            (cls, path) -> Boolean.TRUE, attempts::incrementAndGet, infos::add, warns::add);
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<LightspeedStatus> future : futures) {
                assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, future.get(5, TimeUnit.SECONDS).state());
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, attempts.get());
        assertEquals(1, infos.size() + warns.size());
        assertEquals(1, infos.size());
    }

    @Test
    void nonRegularLegacyConfigPathMarksBootstrapCaptureInvalid() throws Exception {
        Path cfgDir = tempDir.resolve("legacy-dir-cfg");
        Files.createDirectories(cfgDir.resolve(ConfigMigration.LEGACY_COMMON_CONFIG));

        Object commonSnapshot = newBootstrapSnapshotWithValidity(
                () -> {
                    try {
                        Method m = BootstrapCommonConfig.class.getDeclaredMethod(
                                "captureFromWithValidity", Path.class, boolean.class);
                        m.setAccessible(true);
                        return m.invoke(null, cfgDir, false);
                    } catch (java.lang.reflect.InvocationTargetException wrapped) {
                        Throwable cause = wrapped.getCause();
                        if (cause instanceof RuntimeException re) {
                            throw re;
                        }
                        if (cause instanceof Error err) {
                            throw err;
                        }
                        throw new RuntimeException(cause);
                    } catch (ReflectiveOperationException unexpected) {
                        throw new IllegalStateException(unexpected);
                    }
                });
        assertFalse(snapshotCaptureValid(commonSnapshot));
        assertFalse(snapshotBoolValid(commonSnapshot, "compatibility", "suppressLightspeedCaches"));

        assertFalse(invokeCompareRead(cfgDir));
        assertFalse(readCompareCaptureValid());
    }

    @Test
    void danglingSymlinkConfigMarksBootstrapCaptureInvalid() throws Exception {
        Path cfgDir = tempDir.resolve("dangling-link-cfg");
        Files.createDirectories(cfgDir);
        Path missingTarget = tempDir.resolve("does-not-exist.toml");
        Path commonPath = cfgDir.resolve(ConfigMigration.COMMON_CONFIG);
        try {
            Files.createSymbolicLink(commonPath, missingTarget);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException | SecurityException unsupported) {
            assumeTrue(false, "Symbolic links not supported in this environment: " + unsupported.getClass().getSimpleName());
        }

        Object commonSnapshot = newBootstrapSnapshotWithValidity(
                () -> readBootstrapConfigWithValidity(commonPath));
        assertFalse(snapshotCaptureValid(commonSnapshot));
        assertFalse(snapshotBoolValid(commonSnapshot, "compatibility", "suppressLightspeedCaches"));

        assertFalse(invokeCompareRead(cfgDir));
        assertFalse(readCompareCaptureValid());
    }

    @Test
    void realLightspeedJarSuppressionAvoidsCacheUtilAndLeavesCachesEmpty() throws Exception {
        String jarProp = System.getProperty("lightspeed.jar");
        assumeTrue(jarProp != null && !jarProp.isBlank(), "-Dlightspeed.jar not provided");
        Path realJar = Path.of(jarProp).toRealPath();
        assertTrue(ModPresence.matchesArchiveSha256(realJar, LightspeedCoordinator.VERIFIED_LIGHTSPEED_SHA256));

        try (IsolatedNonClientClassLoader loader = new IsolatedNonClientClassLoader(
                new URL[]{realJar.toUri().toURL()}, getClass().getClassLoader(), Map.of())) {
            AtomicInteger attempts = new AtomicInteger();
            List<String> infos = new CopyOnWriteArrayList<>();
            List<String> warns = new CopyOnWriteArrayList<>();
            LightspeedStatus status = LightspeedCoordinator.coordinateAtLoad(
                    eligibleServerFacts(realJar), BackportOwner.VHA, false, loader,
                    LightspeedCoordinator.GLOBAL_CACHE_CLASS, null,
                    attempts::incrementAndGet, infos::add, warns::add);

            assertEquals(LightspeedStatus.STATE_SERVER_SUPPRESSED, status.state());
            assertTrue(status.suppressed());
            assertEquals(1, attempts.get());
            assertEquals(1, infos.size());
            assertTrue(warns.isEmpty());
            assertTrue(loader.blockedCacheUtilAttempts.isEmpty(),
                    "Unexpected CacheUtil load attempts: " + loader.blockedCacheUtilAttempts);

            Class<?> globalCache = Class.forName(LightspeedCoordinator.GLOBAL_CACHE_CLASS, false, loader);
            assertEquals(Boolean.FALSE, globalCache.getDeclaredField("isEnabled").get(null));
            Field cachesField = globalCache.getDeclaredField("CACHES");
            cachesField.setAccessible(true);
            Object caches = cachesField.get(null);
            assertNotNull(caches);
            if (caches instanceof Map<?, ?> map) {
                assertTrue(map.isEmpty());
            } else if (caches instanceof java.util.Collection<?> collection) {
                assertTrue(collection.isEmpty());
            }
        }
    }

    @Test
    void mixinPluginOnLoadCallsLightspeedCoordinationInRequiredOrder() throws Exception {
        byte[] bytes;
        try (InputStream in = dev.hoyin1600p.vhaccelerator.mixin.VHAcceleratorMixinPlugin.class
                .getResourceAsStream("VHAcceleratorMixinPlugin.class")) {
            assertNotNull(in);
            bytes = in.readAllBytes();
        }
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        MethodNode onLoad = node.methods.stream()
                .filter(m -> "onLoad".equals(m.name) && "(Ljava/lang/String;)V".equals(m.desc))
                .findFirst()
                .orElseThrow();

        int installIdx = -1;
        int discoverIdx = -1;
        int ownershipIdx = -1;
        int lightspeedIdx = -1;
        int idx = 0;
        for (AbstractInsnNode insn = onLoad.instructions.getFirst(); insn != null; insn = insn.getNext(), idx++) {
            if (insn instanceof MethodInsnNode call) {
                if (installIdx < 0
                        && "dev/hoyin1600p/vhaccelerator/backport/fix/EventBusWrapperCacheFix".equals(call.owner)
                        && "install".equals(call.name)) {
                    installIdx = idx;
                } else if (discoverIdx < 0
                        && "dev/hoyin1600p/vhaccelerator/mixin/plugin/GateFactsDiscovery".equals(call.owner)
                        && "discover".equals(call.name)) {
                    discoverIdx = idx;
                } else if (ownershipIdx < 0
                        && "dev/hoyin1600p/vhaccelerator/backport/BackportOwnershipRegistry".equals(call.owner)
                        && "initialize".equals(call.name)) {
                    ownershipIdx = idx;
                } else if (lightspeedIdx < 0
                        && "dev/hoyin1600p/vhaccelerator/mixin/plugin/ForeignOverlapCoordinator".equals(call.owner)
                        && "coordinateLightspeedAtLoad".equals(call.name)) {
                    lightspeedIdx = idx;
                }
            }
        }
        assertTrue(installIdx >= 0, "EventBusWrapperCacheFix.install call missing");
        assertTrue(discoverIdx >= 0, "GateFactsDiscovery.discover call missing");
        assertTrue(ownershipIdx >= 0, "BackportOwnershipRegistry.initialize call missing");
        assertTrue(lightspeedIdx >= 0, "ForeignOverlapCoordinator.coordinateLightspeedAtLoad call missing");
        assertTrue(installIdx < discoverIdx && discoverIdx < ownershipIdx && ownershipIdx < lightspeedIdx,
                "Unexpected onLoad order: install=" + installIdx + " discover=" + discoverIdx
                        + " ownership=" + ownershipIdx + " lightspeed=" + lightspeedIdx);
    }

    private static GateFacts eligibleServerFacts(Path authorizedArchive) {
        return eligibleServerFactsBuilder(authorizedArchive).build();
    }

    private static GateFactsBuilder eligibleServerFactsBuilder(Path authorizedArchive) {
        GateFactsBuilder b = new GateFactsBuilder();
        b.modListKnown = true;
        b.modDiscoveryFailed = false;
        b.physicalClient = false;
        b.dedicatedServer = true;
        b.bootstrapConfigValid = true;
        b.commonMasterEnabled = true;
        b.suppressLightspeedCaches = true;
        b.lightspeedLoaded = true;
        b.lightspeedSuppressionSupported = true;
        b.lightspeedAuthorizedArchive = authorizedArchive;
        return b;
    }

    @SuppressWarnings("unchecked")
    private static Map<List<String>, Boolean> readBootstrapConfig(Path path) {
        try {
            Method m = BootstrapCommonConfig.class.getDeclaredMethod("read", Path.class);
            m.setAccessible(true);
            return (Map<List<String>, Boolean>) m.invoke(null, path);
        } catch (java.lang.reflect.InvocationTargetException wrapped) {
            Throwable cause = wrapped.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    private static Object newBootstrapSnapshot(Supplier<Map<List<String>, Boolean>> loader) throws Exception {
        Class<?> snapshotClass = Class.forName(
                BootstrapCommonConfig.class.getName() + "$Snapshot");
        Constructor<?> ctor = snapshotClass.getDeclaredConstructor(Supplier.class);
        ctor.setAccessible(true);
        return ctor.newInstance(loader);
    }

    private static boolean snapshotBool(Object snapshot, String section, String key, boolean def) throws Exception {
        Method m = snapshot.getClass().getDeclaredMethod("bool", String.class, String.class, boolean.class);
        m.setAccessible(true);
        return (boolean) m.invoke(snapshot, section, key, def);
    }

    private Path dummyArchive() throws Exception {
        Path archive = tempDir.resolve("verified-ls.jar");
        if (!Files.exists(archive)) {
            Files.write(archive, new byte[]{1});
        }
        return archive;
    }

    @SuppressWarnings("unchecked")
    private static Map<List<String>, Boolean> captureBootstrapFrom(Path dir, boolean physicalClient) {
        try {
            Method m = BootstrapCommonConfig.class.getDeclaredMethod("captureFrom", Path.class, boolean.class);
            m.setAccessible(true);
            return (Map<List<String>, Boolean>) m.invoke(null, dir, physicalClient);
        } catch (java.lang.reflect.InvocationTargetException wrapped) {
            Throwable cause = wrapped.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    private static Object readBootstrapConfigWithValidity(Path path) {
        try {
            Method m = BootstrapCommonConfig.class.getDeclaredMethod("readWithValidity", Path.class);
            m.setAccessible(true);
            return m.invoke(null, path);
        } catch (java.lang.reflect.InvocationTargetException wrapped) {
            Throwable cause = wrapped.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    private static Object newBootstrapSnapshotWithValidity(Supplier<Object> loader) throws Exception {
        Class<?> snapshotClass = Class.forName(
                BootstrapCommonConfig.class.getName() + "$Snapshot");
        Method factory = snapshotClass.getDeclaredMethod("withValidity", Supplier.class);
        factory.setAccessible(true);
        return factory.invoke(null, loader);
    }

    private static boolean snapshotBoolValid(Object snapshot, String section, String key) throws Exception {
        Method m = snapshot.getClass().getDeclaredMethod("boolValid", String.class, String.class);
        m.setAccessible(true);
        return (boolean) m.invoke(snapshot, section, key);
    }

    private static boolean invokeCompareRead(Path configDirectory) throws Exception {
        Method m = BootstrapCompareMode.class.getDeclaredMethod("readLaunchValue", Path.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, configDirectory);
    }

    private static boolean readCompareCaptureValid() throws Exception {
        Field f = BootstrapCompareMode.class.getDeclaredField("captureValid");
        f.setAccessible(true);
        return f.getBoolean(null);
    }

    private static void writeCompareCaptureValid(boolean value) throws Exception {
        Field f = BootstrapCompareMode.class.getDeclaredField("captureValid");
        f.setAccessible(true);
        f.setBoolean(null, value);
    }

    private static Object readCompareLaunchValue() throws Exception {
        Field f = BootstrapCompareMode.class.getDeclaredField("launchValue");
        f.setAccessible(true);
        return f.get(null);
    }

    private static void writeCompareLaunchValue(Object value) throws Exception {
        Field f = BootstrapCompareMode.class.getDeclaredField("launchValue");
        f.setAccessible(true);
        f.set(null, value);
    }

    private static void invokeBackportResolveWithValidity(
            Function<List<String>, Object> lookup,
            Set<BackportFeature> invalidOut
    ) throws Exception {
        Method m = BootstrapBackportConfig.class.getDeclaredMethod(
                "resolveValuesWithValidity", Function.class, Set.class);
        m.setAccessible(true);
        m.invoke(null, lookup, invalidOut);
    }

    private static boolean snapshotCaptureValid(Object snapshot) throws Exception {
        Method m = snapshot.getClass().getDeclaredMethod("captureValid");
        m.setAccessible(true);
        return (boolean) m.invoke(snapshot);
    }

    private static URL unionUrl(String spec) throws Exception {
        return new URL(null, spec, new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL u) {
                throw new UnsupportedOperationException();
            }
        });
    }

    private static String sha256Hex(Path path) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static byte[] generateGlobalCache(
            String binaryName,
            int classAccess,
            int fieldAccess,
            String fieldDesc,
            boolean includeField,
            boolean initialBoolean,
            String clinitThrowInternalName,
            boolean referenceCacheUtil
    ) {
        String internalName = binaryName.replace('.', '/');
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, classAccess | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        if (includeField) {
            cw.visitField(fieldAccess, "isEnabled", fieldDesc, null, null).visitEnd();
        }
        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitLdcInsn(binaryName);
        clinit.visitMethodInsn(
                Opcodes.INVOKESTATIC,
                ForeignOverlapCoordinatorTest.class.getName().replace('.', '/'),
                "recordClinit",
                "(Ljava/lang/String;)V",
                false);
        if (includeField && (fieldAccess & Opcodes.ACC_STATIC) != 0) {
            if ("Ljava/lang/Boolean;".equals(fieldDesc)) {
                clinit.visitFieldInsn(
                        Opcodes.GETSTATIC,
                        "java/lang/Boolean",
                        initialBoolean ? "TRUE" : "FALSE",
                        "Ljava/lang/Boolean;");
                clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, "isEnabled", fieldDesc);
            } else if ("Z".equals(fieldDesc)) {
                clinit.visitInsn(initialBoolean ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
                clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, "isEnabled", fieldDesc);
            } else if ("Ljava/lang/String;".equals(fieldDesc)) {
                clinit.visitLdcInsn("false");
                clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, "isEnabled", fieldDesc);
            }
        }
        if (referenceCacheUtil) {
            clinit.visitMethodInsn(
                    Opcodes.INVOKESTATIC, "com/ccr4ft3r/lightspeed/util/CacheUtil", "init", "()V", false);
        }
        if (clinitThrowInternalName != null) {
            clinit.visitTypeInsn(Opcodes.NEW, clinitThrowInternalName);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitLdcInsn("boom\nnewline");
            String ctorDesc = "java/lang/AssertionError".equals(clinitThrowInternalName)
                    ? "(Ljava/lang/Object;)V"
                    : "(Ljava/lang/String;)V";
            clinit.visitMethodInsn(
                    Opcodes.INVOKESPECIAL, clinitThrowInternalName, "<init>", ctorDesc, false);
            clinit.visitInsn(Opcodes.ATHROW);
        } else {
            clinit.visitInsn(Opcodes.RETURN);
        }
        clinit.visitMaxs(0, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] generateSubclass(String binaryName, String superBinaryName) {
        String internalName = binaryName.replace('.', '/');
        String superInternalName = superBinaryName.replace('.', '/');
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, superInternalName, null);
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitLdcInsn(binaryName);
        clinit.visitMethodInsn(
                Opcodes.INVOKESTATIC,
                ForeignOverlapCoordinatorTest.class.getName().replace('.', '/'),
                "recordClinit",
                "(Ljava/lang/String;)V",
                false);
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(0, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static final class IsolatedNonClientClassLoader extends URLClassLoader {
        private final Map<String, byte[]> syntheticClasses;
        final List<String> blockedCacheUtilAttempts = new CopyOnWriteArrayList<>();

        IsolatedNonClientClassLoader(URL[] urls, ClassLoader parent, Map<String, byte[]> syntheticClasses) {
            super(urls, parent);
            this.syntheticClasses = syntheticClasses;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if ("com.ccr4ft3r.lightspeed.util.CacheUtil".equals(name)) {
                blockedCacheUtilAttempts.add(name);
                throw new ClassNotFoundException("Blocked CacheUtil load: " + name);
            }
            if (name.startsWith("net.minecraft.client.")
                    || name.startsWith("net.minecraftforge.client.")
                    || name.startsWith("dev.hoyin1600p.vhaccelerator.client.")) {
                throw new ClassNotFoundException("Blocked client class on dedicated server: " + name);
            }
            byte[] synthetic = syntheticClasses.get(name);
            if (synthetic != null) {
                Class<?> existing = findLoadedClass(name);
                if (existing != null) {
                    return existing;
                }
                Class<?> defined = defineClass(name, synthetic, 0, synthetic.length);
                if (resolve) {
                    resolveClass(defined);
                }
                return defined;
            }
            return super.loadClass(name, resolve);
        }
    }

    private static void writeEntry(JarOutputStream out, String name, String content) throws Exception {
        out.putNextEntry(new JarEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    public static final class FakeOption {
        private final String name;
        boolean overridden;
        boolean overrideValue = true;
        String overrideMod;

        FakeOption(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        public void addModOverride(boolean value, String modId) {
            this.overridden = true;
            this.overrideValue = value;
            this.overrideMod = modId;
        }
    }

    public static final class FakeConfig {
        private final FakeOption option;
        private final String expectedProbe;

        FakeConfig(FakeOption option, String expectedProbe) {
            this.option = option;
            this.expectedProbe = expectedProbe;
        }

        public FakeOption getEffectiveOptionForMixin(String mixinName) {
            return expectedProbe.equals(mixinName) ? option : null;
        }
    }
}
