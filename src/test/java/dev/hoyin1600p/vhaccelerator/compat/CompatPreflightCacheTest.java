package dev.hoyin1600p.vhaccelerator.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinErrorHandler;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

class CompatPreflightCacheTest {
    private static final String COMPAT_MIXIN_A = "dev.hoyin1600p.vhaccelerator.mixin.compat.demoa.DemoAMixin";
    private static final String COMPAT_MIXIN_B = "dev.hoyin1600p.vhaccelerator.mixin.compat.demob.DemoBMixin";
    private static final String NON_COMPAT_MIXIN = "dev.hoyin1600p.vhaccelerator.mixin.BlockStateMixin";
    private static final String TARGET_A = "com/example/demoa/TargetA";
    private static final String TARGET_B = "com/example/demob/TargetB";

    @TempDir
    Path tempDir;

    @AfterEach
    void clearActiveCacheFile() {
        CompatPreflightErrorHandler.setActiveCacheFile(null);
    }

    @Test
    void zipCentralDirectoryDetectsSameSizeSameMtimeContentSwapAndRejectsInvalidArchives() throws Exception {
        Path jar = tempDir.resolve("target.jar");
        writeJar(jar, Map.of("com/example/demoa/TargetA.class", "AAAA".getBytes(StandardCharsets.UTF_8)));
        FileTime fixedTime = FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(jar, fixedTime);
        long sizeBefore = Files.size(jar);
        String fpBefore = ZipCentralDirectoryFingerprint.compute(jar);
        assertNotNull(fpBefore);
        assertEquals(fpBefore, ZipCentralDirectoryFingerprint.compute(jar));

        // Rewrite with identical filename, identical entry length, and identical mtime, but 1 byte changed.
        writeJar(jar, Map.of("com/example/demoa/TargetA.class", "AAAB".getBytes(StandardCharsets.UTF_8)));
        Files.setLastModifiedTime(jar, fixedTime);
        assertEquals(sizeBefore, Files.size(jar));
        String fpAfter = ZipCentralDirectoryFingerprint.compute(jar);
        assertNotNull(fpAfter);
        assertNotEquals(fpBefore, fpAfter);

        // Corrupt / truncated / directory / ZIP64 marker files must fail closed (null).
        assertNull(ZipCentralDirectoryFingerprint.compute(tempDir));
        Path corrupt = tempDir.resolve("corrupt.jar");
        Files.writeString(corrupt, "not a zip file");
        assertNull(ZipCentralDirectoryFingerprint.compute(corrupt));

        Path zip64 = tempDir.resolve("zip64.jar");
        ByteBuffer eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
        eocd.putInt(0, 0x06054B50);
        eocd.putShort(8, (short) 0xFFFF);
        eocd.putShort(10, (short) 0xFFFF);
        eocd.putInt(12, 0xFFFFFFFF);
        eocd.putInt(16, 0xFFFFFFFF);
        Files.write(zip64, eocd.array());
        assertNull(ZipCentralDirectoryFingerprint.compute(zip64));

        // Non-zero disk number must fail closed.
        Path multiDisk = tempDir.resolve("multidisk.jar");
        ByteBuffer mdEocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
        mdEocd.putInt(0, 0x06054B50);
        mdEocd.putShort(4, (short) 1);
        Files.write(multiDisk, mdEocd.array());
        assertNull(ZipCentralDirectoryFingerprint.compute(multiDisk));

        // Comment-length mismatch (truncated comment) must fail closed.
        Path badComment = tempDir.resolve("badcomment.jar");
        ByteBuffer bcEocd = ByteBuffer.allocate(25).order(ByteOrder.LITTLE_ENDIAN);
        bcEocd.putInt(0, 0x06054B50);
        bcEocd.putShort(20, (short) 10);
        Files.write(badComment, bcEocd.array());
        assertNull(ZipCentralDirectoryFingerprint.compute(badComment));

        // Prepended stub (self-extracting archive) shifting CD offset must fail closed.
        Path prepended = tempDir.resolve("prepended.jar");
        byte[] validBytes = Files.readAllBytes(jar);
        byte[] withStub = new byte[16 + validBytes.length];
        System.arraycopy("SELFEXTRACTSTUB!".getBytes(StandardCharsets.US_ASCII), 0, withStub, 0, 16);
        System.arraycopy(validBytes, 0, withStub, 16, validBytes.length);
        Files.write(prepended, withStub);
        assertNull(ZipCentralDirectoryFingerprint.compute(prepended));
    }

    @Test
    void environmentKeyChangesForEveryInput() {
        String base = CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3"));

        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.16", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "DEDICATED_SERVER", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.12|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abce", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", true,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A, COMPAT_MIXIN_B), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=false"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|2"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|101|1"), List.of("the_vault=3.22.3")));
        assertNotEquals(base, CompatPreflightCache.computeEnvironmentKey(
                "17.0.15", "CLIENT", "1.18.2|40.3.11|20220404|net.minecraftforge",
                "1.3.5", "v1:10:20:5:abcd", false,
                List.of(COMPAT_MIXIN_A), List.of(COMPAT_MIXIN_A + "=true"),
                List.of("a.jar|F|100|1"), List.of("/mods/a.jar|100|1"), List.of("the_vault=3.22.4")));
    }

    @Test
    void coldScanPersistsAndWarmHitSkipsAllClassLookupsWithIdenticalDecisionsAndGateSideEffects() throws Exception {
        Path jarA = tempDir.resolve("demoa.jar");
        Path jarB = tempDir.resolve("demob.jar");
        writeJar(jarA, Map.of(TARGET_A + ".class", "v1-a".getBytes(StandardCharsets.UTF_8)));
        writeJar(jarB, Map.of(TARGET_B + ".class", "v1-b".getBytes(StandardCharsets.UTF_8)));

        CompatPreflightCache.OwnerResolver resolver = new CompatPreflightCache.FmlOwnerResolver(Map.of(
                "com/example/demoa", jarA,
                "com/example/demob", jarB
        ));
        Map<String, ClassNode> classes = Map.of(
                COMPAT_MIXIN_A.replace('.', '/'), mixinNode(COMPAT_MIXIN_A, TARGET_A, "runA"),
                COMPAT_MIXIN_B.replace('.', '/'), mixinNode(COMPAT_MIXIN_B, TARGET_B, "missingMethod"),
                TARGET_A, targetNode(TARGET_A, "runA"),
                TARGET_B, targetNode(TARGET_B, "otherMethod")
        );
        List<String> mixins = List.of(NON_COMPAT_MIXIN, COMPAT_MIXIN_A, COMPAT_MIXIN_B);
        Path cacheFile = tempDir.resolve("cache/compat-preflight-v1.json");

        // Cold launch: full scan
        AtomicInteger coldLookups = new AtomicInteger();
        AtomicInteger coldCompatGateCalls = new AtomicInteger();
        AtomicInteger coldNonCompatGateCalls = new AtomicInteger();
        Map<String, Boolean> coldMemo = new ConcurrentHashMap<>();
        BiPredicate<String, String> coldGate = (target, mixin) -> coldMemo.computeIfAbsent(mixin, m -> {
            if (CompatMixinGroups.groupOf(m) == null) coldNonCompatGateCalls.incrementAndGet();
            else coldCompatGateCalls.incrementAndGet();
            return true;
        });
        List<String> coldVector = CompatPreflightCache.buildCompatGateVector(mixins, coldGate);
        String envKey = "env-key-1-" + coldVector;
        CompatPreflightCache coldCache = new CompatPreflightCache(cacheFile, envKey, resolver);
        CompatMixinGroups coldGroups = new CompatMixinGroups(mixins, coldGate, name -> {
            coldLookups.incrementAndGet();
            return classes.get(name);
        }, coldCache);
        coldGroups.publishDiagnostics(Map.of("physicalSide", "CLIENT"));

        assertTrue(coldGroups.allows(COMPAT_MIXIN_A));
        assertFalse(coldGroups.allows(COMPAT_MIXIN_B));
        assertTrue(coldLookups.get() > 0);
        assertEquals(2, coldCompatGateCalls.get());
        assertEquals(0, coldNonCompatGateCalls.get());
        assertTrue(Files.isRegularFile(cacheFile));
        assertEquals("scan", coldGroups.snapshot().get(0).get("preflightSource"));
        // Confirm targetJars were actually populated for FML package-resolved (union:-loaded) targets
        String persistedJson = Files.readString(cacheFile, StandardCharsets.UTF_8);
        assertTrue(persistedJson.contains("v1:"), "expected ZIP central directory fingerprint in cache");

        // Warm launch: zero class lookups, identical decisions/reasons/expected and identical gate side-effect count
        AtomicInteger warmLookups = new AtomicInteger();
        AtomicInteger warmCompatGateCalls = new AtomicInteger();
        AtomicInteger warmNonCompatGateCalls = new AtomicInteger();
        Map<String, Boolean> warmMemo = new ConcurrentHashMap<>();
        BiPredicate<String, String> warmGate = (target, mixin) -> warmMemo.computeIfAbsent(mixin, m -> {
            if (CompatMixinGroups.groupOf(m) == null) warmNonCompatGateCalls.incrementAndGet();
            else warmCompatGateCalls.incrementAndGet();
            return true;
        });
        CompatPreflightCache.buildCompatGateVector(mixins, warmGate);
        CompatPreflightCache warmCache = new CompatPreflightCache(cacheFile, envKey, resolver);
        CompatMixinGroups warmGroups = new CompatMixinGroups(mixins, warmGate, name -> {
            warmLookups.incrementAndGet();
            return classes.get(name);
        }, warmCache);
        warmGroups.publishDiagnostics(Map.of("physicalSide", "CLIENT"));

        assertTrue(warmGroups.allows(COMPAT_MIXIN_A));
        assertFalse(warmGroups.allows(COMPAT_MIXIN_B));
        assertEquals(0, warmLookups.get(), "warm cache hit must perform zero class lookups");
        assertEquals(coldCompatGateCalls.get(), warmCompatGateCalls.get());
        assertEquals(0, warmNonCompatGateCalls.get());
        assertEquals("cache", warmGroups.snapshot().get(0).get("preflightSource"));
        assertEquals(summaryByGroup(coldGroups), summaryByGroup(warmGroups));

        // Swap jarA in place with same filename, size, and mtime -> central directory changes -> re-scans group A and fails closed!
        FileTime mtime = Files.getLastModifiedTime(jarA);
        writeJar(jarA, Map.of(TARGET_A + ".class", "v2-a".getBytes(StandardCharsets.UTF_8)));
        Files.setLastModifiedTime(jarA, mtime);

        Map<String, ClassNode> brokenClasses = Map.of(
                COMPAT_MIXIN_A.replace('.', '/'), mixinNode(COMPAT_MIXIN_A, TARGET_A, "runA"),
                COMPAT_MIXIN_B.replace('.', '/'), mixinNode(COMPAT_MIXIN_B, TARGET_B, "missingMethod"),
                TARGET_A, targetNode(TARGET_A, "renamedRunA"),
                TARGET_B, targetNode(TARGET_B, "otherMethod")
        );
        CompatPreflightCache swappedCache = new CompatPreflightCache(cacheFile, envKey, resolver);
        CompatMixinGroups swappedGroups = new CompatMixinGroups(mixins, (t, m) -> true, brokenClasses::get, swappedCache);
        swappedGroups.publishDiagnostics(Map.of("physicalSide", "CLIENT"));

        assertFalse(swappedGroups.allows(COMPAT_MIXIN_A), "swapped jar must re-scan and fail closed");
        assertEquals("partial_cache", swappedGroups.snapshot().get(0).get("preflightSource"));
        assertEquals(List.of("dev.hoyin1600p.vhaccelerator.mixin.compat.demoa"),
                swappedGroups.snapshot().get(0).get("reEvaluatedGroups"));
    }

    @Test
    void corruptCacheUnresolvableOwnerAndVerifyNextLaunchWorkSafely() throws Exception {
        Path jarA = tempDir.resolve("demoa.jar");
        writeJar(jarA, Map.of(TARGET_A + ".class", "v1-a".getBytes(StandardCharsets.UTF_8)));
        // Only demoa resolves to a jar; demob is unresolvable (e.g. exploded/nested) -> must not be cached.
        CompatPreflightCache.OwnerResolver partialResolver = new CompatPreflightCache.FmlOwnerResolver(Map.of(
                "com/example/demoa", jarA
        ));
        Map<String, ClassNode> classes = Map.of(
                COMPAT_MIXIN_A.replace('.', '/'), mixinNode(COMPAT_MIXIN_A, TARGET_A, "runA"),
                COMPAT_MIXIN_B.replace('.', '/'), mixinNode(COMPAT_MIXIN_B, TARGET_B, "runB"),
                TARGET_A, targetNode(TARGET_A, "runA"),
                TARGET_B, targetNode(TARGET_B, "runB")
        );
        List<String> mixins = List.of(COMPAT_MIXIN_A, COMPAT_MIXIN_B);
        Path cacheFile = tempDir.resolve("cache/compat-preflight-v1.json");
        Files.createDirectories(cacheFile.getParent());
        Files.writeString(cacheFile, "{ truncated json", StandardCharsets.UTF_8);

        // Corrupt cache falls back cleanly to full scan
        CompatPreflightCache firstCache = new CompatPreflightCache(cacheFile, "env-partial", partialResolver);
        CompatMixinGroups first = new CompatMixinGroups(mixins, (t, m) -> true, classes::get, firstCache);
        first.publishDiagnostics(Map.of("physicalSide", "CLIENT"));
        assertTrue(first.allows(COMPAT_MIXIN_A));
        assertTrue(first.allows(COMPAT_MIXIN_B));
        assertEquals("scan", first.snapshot().get(0).get("preflightSource"));

        // Next launch: demoa hits cache, demob re-scans because its owner was unresolvable -> partial_cache
        CompatPreflightCache secondCache = new CompatPreflightCache(cacheFile, "env-partial", partialResolver);
        CompatMixinGroups second = new CompatMixinGroups(mixins, (t, m) -> true, classes::get, secondCache);
        second.publishDiagnostics(Map.of("physicalSide", "CLIENT"));
        assertEquals("partial_cache", second.snapshot().get(0).get("preflightSource"));
        assertEquals(List.of("dev.hoyin1600p.vhaccelerator.mixin.compat.demob"),
                second.snapshot().get(0).get("reEvaluatedGroups"));

        // Unexpected applicationRejected on cached group demoa marks verifyNextLaunch=true
        second.applicationRejected(COMPAT_MIXIN_A, TARGET_A.replace('/', '.'), List.of("missing injector"));
        CompatPreflightCache thirdCache = new CompatPreflightCache(cacheFile, "env-partial", partialResolver);
        assertNull(thirdCache.tryGetValid("dev.hoyin1600p.vhaccelerator.mixin.compat.demoa"),
                "verifyNextLaunch must force re-evaluation on next launch");
    }

    @Test
    void errorHandlerDeletesCacheOnCompatMixinErrorsAndPreservesErrorAction() throws Exception {
        Path cacheFile = tempDir.resolve("cache/compat-preflight-v1.json");
        Files.createDirectories(cacheFile.getParent());
        Files.writeString(cacheFile, "{}", StandardCharsets.UTF_8);
        CompatPreflightErrorHandler.setActiveCacheFile(cacheFile);

        CompatPreflightErrorHandler handler = new CompatPreflightErrorHandler();
        IMixinInfo nonCompatInfo = stubMixinInfo(NON_COMPAT_MIXIN, "vhaccelerator.mixins.json");
        assertEquals(IMixinErrorHandler.ErrorAction.ERROR,
                handler.onApplyError("net.minecraft.world.level.block.state.BlockState",
                        new RuntimeException("boom"), nonCompatInfo, IMixinErrorHandler.ErrorAction.ERROR));
        assertTrue(Files.exists(cacheFile), "non-compat mixin error must not delete preflight cache");

        IMixinInfo thirdPartyCompat = stubMixinInfo("com.othermod.mixin.compat.OtherMixin", "othermod.mixins.json");
        assertEquals(IMixinErrorHandler.ErrorAction.WARN,
                handler.onApplyError("com.example.Target",
                        new RuntimeException("OtherModWarn"), thirdPartyCompat, IMixinErrorHandler.ErrorAction.WARN));
        assertTrue(Files.exists(cacheFile), "third-party mod compat mixin error must not delete VHA's cache");

        IMixinInfo compatInfo = stubMixinInfo(COMPAT_MIXIN_A, "vhaccelerator.mixins.json");
        assertEquals(IMixinErrorHandler.ErrorAction.ERROR,
                handler.onApplyError(TARGET_A.replace('/', '.'),
                        new RuntimeException("InjectionError"), compatInfo, IMixinErrorHandler.ErrorAction.ERROR));
        assertFalse(Files.exists(cacheFile), "compat mixin apply error must delete preflight cache synchronously");

        Files.writeString(cacheFile, "{}", StandardCharsets.UTF_8);
        assertEquals(IMixinErrorHandler.ErrorAction.WARN,
                handler.onPrepareError(compatInfo.getConfig(),
                        new RuntimeException("PrepareError"), compatInfo, IMixinErrorHandler.ErrorAction.WARN));
        assertFalse(Files.exists(cacheFile), "compat mixin prepare error must delete preflight cache synchronously");
    }

    @Test
    void errorHandlerPoisonPreventsLaterRejectionFromRecreatingDeletedCache() throws Exception {
        Path jarA = tempDir.resolve("demoa.jar");
        Path jarB = tempDir.resolve("demob.jar");
        writeJar(jarA, Map.of(TARGET_A + ".class", "v1-a".getBytes(StandardCharsets.UTF_8)));
        writeJar(jarB, Map.of(TARGET_B + ".class", "v1-b".getBytes(StandardCharsets.UTF_8)));
        CompatPreflightCache.OwnerResolver resolver = new CompatPreflightCache.FmlOwnerResolver(Map.of(
                "com/example/demoa", jarA,
                "com/example/demob", jarB
        ));
        Map<String, ClassNode> classes = Map.of(
                COMPAT_MIXIN_A.replace('.', '/'), mixinNode(COMPAT_MIXIN_A, TARGET_A, "runA"),
                COMPAT_MIXIN_B.replace('.', '/'), mixinNode(COMPAT_MIXIN_B, TARGET_B, "runB"),
                TARGET_A, targetNode(TARGET_A, "runA"),
                TARGET_B, targetNode(TARGET_B, "runB")
        );
        List<String> mixins = List.of(COMPAT_MIXIN_A, COMPAT_MIXIN_B);
        Path cacheFile = tempDir.resolve("cache/compat-preflight-v1.json");

        // Cold launch populates cache for both groups.
        CompatPreflightCache coldCache = new CompatPreflightCache(cacheFile, "env-poison", resolver);
        CompatMixinGroups cold = new CompatMixinGroups(mixins, (t, m) -> true, classes::get, coldCache);
        cold.publishDiagnostics(Map.of("physicalSide", "CLIENT"));
        assertTrue(Files.exists(cacheFile));

        // Warm launch loads both groups from cache.
        CompatPreflightCache warmCache = new CompatPreflightCache(cacheFile, "env-poison", resolver);
        CompatPreflightErrorHandler.setActiveCache(warmCache);
        CompatMixinGroups warm = new CompatMixinGroups(mixins, (t, m) -> true, classes::get, warmCache);
        warm.publishDiagnostics(Map.of("physicalSide", "CLIENT"));
        assertEquals("cache", warm.snapshot().get(0).get("preflightSource"));

        // Error handler deletes cache after group A fails with WARN (game keeps running).
        CompatPreflightErrorHandler handler = new CompatPreflightErrorHandler();
        IMixinInfo infoA = stubMixinInfo(COMPAT_MIXIN_A, "vhaccelerator.mixins.json");
        handler.onApplyError(TARGET_A.replace('/', '.'),
                new RuntimeException("InjectionError"), infoA, IMixinErrorHandler.ErrorAction.WARN);
        assertFalse(Files.exists(cacheFile));

        // Later in the same launch, group B is rejected in postApply -> must NOT resurrect the cache file!
        warm.applicationRejected(COMPAT_MIXIN_B, TARGET_B.replace('/', '.'), List.of("missing injector"));
        assertFalse(Files.exists(cacheFile),
                "later rejection must not re-create a cache file deleted by CompatPreflightErrorHandler");

        // Cross-classloader simulation: clear static fields but leave system property set -> still poisoned.
        CompatPreflightErrorHandler.setActiveCacheFile(null);
        System.setProperty(CompatPreflightErrorHandler.POISONED_PATH_PROPERTY,
                cacheFile.toAbsolutePath().normalize().toString());
        CompatPreflightCache crossLoaderCache = new CompatPreflightCache(cacheFile, "env-poison", resolver);
        assertTrue(crossLoaderCache.isPoisoned());
        crossLoaderCache.recordEvaluated("dev.hoyin1600p.vhaccelerator.mixin.compat.demoa",
                true, "ok", Set.of(), Map.of(), true);
        crossLoaderCache.persistIfDirty();
        assertFalse(Files.exists(cacheFile),
                "cross-classloader system property poison must also prevent cache persistence");
    }

    @Test
    void readFailureIsNotCachedWhileGenuineAbsenceFingerprintsOwningJarAndScannedRejectionFlagsNextLaunch()
            throws Exception {
        Path jarA = tempDir.resolve("demoa.jar");
        Path jarB = tempDir.resolve("demob.jar");
        writeJar(jarA, Map.of(TARGET_A + ".class", "v1-a".getBytes(StandardCharsets.UTF_8)));
        writeJar(jarB, Map.of("com/example/demob/Other.class", "v1-b".getBytes(StandardCharsets.UTF_8)));
        CompatPreflightCache.OwnerResolver resolver = new CompatPreflightCache.FmlOwnerResolver(Map.of(
                "com/example/demoa", jarA,
                "com/example/demob", jarB
        ));
        ClassNode mixinA = mixinNode(COMPAT_MIXIN_A, TARGET_A, "runA");
        ClassNode mixinB = mixinNode(COMPAT_MIXIN_B, TARGET_B, "runB");
        ClassNode targetA = targetNode(TARGET_A, "runA");
        List<String> mixins = List.of(COMPAT_MIXIN_A, COMPAT_MIXIN_B);
        Path cacheFile = tempDir.resolve("cache/compat-preflight-v1.json");

        // Launch 1: TARGET_A hits a transient IOException (must NOT be cached);
        // TARGET_B is genuinely absent from jarB (cached as disallowed, tied to jarB's fingerprint).
        CompatPreflightCache firstCache = new CompatPreflightCache(cacheFile, "env-readfail", resolver);
        CompatMixinGroups first = new CompatMixinGroups(mixins, (t, m) -> true, name -> {
            if (name.equals(COMPAT_MIXIN_A.replace('.', '/'))) return mixinA;
            if (name.equals(COMPAT_MIXIN_B.replace('.', '/'))) return mixinB;
            if (name.equals(TARGET_A)) throw new IOException("transient disk hiccup");
            if (name.equals(TARGET_B)) throw new ClassNotFoundException(name);
            return null;
        }, firstCache);
        first.publishDiagnostics(Map.of("physicalSide", "CLIENT"));
        assertFalse(first.allows(COMPAT_MIXIN_A));
        assertFalse(first.allows(COMPAT_MIXIN_B));

        // Launch 2: TARGET_A is readable now -> MUST re-scan and succeed; TARGET_B stays cached from jarB.
        CompatPreflightCache secondCache = new CompatPreflightCache(cacheFile, "env-readfail", resolver);
        assertNull(secondCache.tryGetValid("dev.hoyin1600p.vhaccelerator.mixin.compat.demoa"),
                "transient read failure must not be persisted as permanent disabled");
        CompatPreflightCache.GroupRecord cachedB = secondCache.tryGetValid("dev.hoyin1600p.vhaccelerator.mixin.compat.demob");
        assertNotNull(cachedB, "genuine absence in fingerprinted jar should be cached");
        assertFalse(cachedB.targetJars.isEmpty(), "absent class in known package must still fingerprint owning jar");

        // Swap jarB with same size and mtime so TARGET_B now exists -> cachedB must invalidate!
        FileTime mtimeB = Files.getLastModifiedTime(jarB);
        writeJar(jarB, Map.of("com/example/demob/Other.class", "v2-b".getBytes(StandardCharsets.UTF_8)));
        Files.setLastModifiedTime(jarB, mtimeB);
        CompatPreflightCache swappedB = new CompatPreflightCache(cacheFile, "env-readfail", resolver);
        assertNull(swappedB.tryGetValid("dev.hoyin1600p.vhaccelerator.mixin.compat.demob"),
                "swapping owning jar of previously absent class must invalidate cache");

        // Scanned group unexpected rejection must also mark verifyNextLaunch=true.
        CompatPreflightCache scannedCache = new CompatPreflightCache(cacheFile, "env-scanned-reject", resolver);
        CompatMixinGroups scanned = new CompatMixinGroups(List.of(COMPAT_MIXIN_A), (t, m) -> true, name -> {
            if (name.equals(COMPAT_MIXIN_A.replace('.', '/'))) return mixinA;
            if (name.equals(TARGET_A)) return targetA;
            return null;
        }, scannedCache);
        scanned.publishDiagnostics(Map.of("physicalSide", "CLIENT"));
        assertTrue(scanned.allows(COMPAT_MIXIN_A));
        scanned.applicationRejected(COMPAT_MIXIN_A, TARGET_A.replace('/', '.'), List.of("post-apply mismatch"));
        CompatPreflightCache nextAfterScannedReject = new CompatPreflightCache(cacheFile, "env-scanned-reject", resolver);
        assertNull(nextAfterScannedReject.tryGetValid("dev.hoyin1600p.vhaccelerator.mixin.compat.demoa"),
                "unexpected rejection of freshly scanned group must set verifyNextLaunch=true");
    }

    @Test
    void invalidTargetJarPathFailsClosedAndDedicatedServerSideAuditSurvivesCacheHit() throws Exception {
        Path jarA = tempDir.resolve("demoa.jar");
        writeJar(jarA, Map.of(TARGET_A + ".class", "v1-a".getBytes(StandardCharsets.UTF_8)));
        CompatPreflightCache.OwnerResolver resolver = new CompatPreflightCache.FmlOwnerResolver(Map.of(
                "com/example/demoa", jarA
        ));
        Path badCacheFile = tempDir.resolve("cache/bad-path.json");
        Files.createDirectories(badCacheFile.getParent());
        Files.writeString(badCacheFile, """
                {
                  "schemaVersion": 1,
                  "environmentKey": "env-badpath",
                  "groups": {
                    "dev.hoyin1600p.vhaccelerator.mixin.compat.demoa": {
                      "allowed": true,
                      "reason": "ok",
                      "verifyNextLaunch": false,
                      "expected": [],
                      "targetJars": {
                        "bad\\u0000path.jar": "v1:0:0:0:0"
                      }
                    }
                  }
                }
                """, StandardCharsets.UTF_8);
        CompatPreflightCache badCache = new CompatPreflightCache(badCacheFile, "env-badpath", resolver);
        assertNull(badCache.tryGetValid("dev.hoyin1600p.vhaccelerator.mixin.compat.demoa"),
                "invalid path key in targetJars must fail closed without throwing");

        // Dedicated server sideAudit must be identical between cold scan and warm cache hit.
        Path serverCacheFile = tempDir.resolve("cache/server-audit.json");
        Map<String, ClassNode> classes = Map.of(
                COMPAT_MIXIN_A.replace('.', '/'), mixinNode(COMPAT_MIXIN_A, TARGET_A, "runA"),
                TARGET_A, targetNode(TARGET_A, "runA")
        );
        CompatPreflightCache coldServerCache = new CompatPreflightCache(serverCacheFile, "env-server", resolver);
        CompatMixinGroups coldServer = new CompatMixinGroups(List.of(COMPAT_MIXIN_A), (t, m) -> true, classes::get, coldServerCache);
        coldServer.publishDiagnostics(Map.of("physicalSide", "DEDICATED_SERVER"));
        Object coldAudit = coldServer.snapshot().get(0).get("commonSideAudit");
        assertNotNull(coldAudit);

        CompatPreflightCache warmServerCache = new CompatPreflightCache(serverCacheFile, "env-server", resolver);
        CompatMixinGroups warmServer = new CompatMixinGroups(List.of(COMPAT_MIXIN_A), (t, m) -> true, name -> {
            throw new AssertionError("warm cache hit must not inspect " + name);
        }, warmServerCache);
        warmServer.publishDiagnostics(Map.of("physicalSide", "DEDICATED_SERVER"));
        assertEquals("cache", warmServer.snapshot().get(0).get("preflightSource"));
        assertEquals(coldAudit, warmServer.snapshot().get(0).get("commonSideAudit"));
    }

    private static Map<String, List<Object>> summaryByGroup(CompatMixinGroups groups) {
        Map<String, List<Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> row : groups.snapshot()) {
            out.put((String) row.get("group"), List.of(
                    row.get("state"),
                    row.get("preflight"),
                    row.get("reason"),
                    row.get("requiredTargets")
            ));
        }
        return out;
    }

    private static ClassNode mixinNode(String mixinDotted, String targetInternal, String methodName) {
        ClassNode node = new ClassNode();
        node.version = Opcodes.V17;
        node.name = mixinDotted.replace('.', '/');
        AnnotationNode mixinAnn = new AnnotationNode("Lorg/spongepowered/asm/mixin/Mixin;");
        mixinAnn.values = List.of("value", List.of(Type.getObjectType(targetInternal)), "remap", Boolean.FALSE);
        node.invisibleAnnotations = List.of(mixinAnn);

        MethodNode m = new MethodNode(Opcodes.ACC_PRIVATE, "hook", "()V", null, null);
        AnnotationNode inject = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Inject;");
        inject.values = List.of("method", List.of(methodName), "at", new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;"));
        m.visibleAnnotations = List.of(inject);
        node.methods.add(m);
        return node;
    }

    private static ClassNode targetNode(String internalName, String methodName) {
        ClassNode node = new ClassNode();
        node.version = Opcodes.V17;
        node.name = internalName;
        node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, methodName, "()V", null, null));
        return node;
    }

    private static void writeJar(Path jar, Map<String, byte[]> entries) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (var e : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                ze.setTime(1_700_000_000_000L);
                zos.putNextEntry(ze);
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
    }

    private static IMixinInfo stubMixinInfo(String className, String configName) {
        IMixinConfig cfg = (IMixinConfig) java.lang.reflect.Proxy.newProxyInstance(
                CompatPreflightCacheTest.class.getClassLoader(),
                new Class<?>[]{IMixinConfig.class},
                (proxy, method, args) -> "getName".equals(method.getName()) ? configName : null);
        return (IMixinInfo) java.lang.reflect.Proxy.newProxyInstance(
                CompatPreflightCacheTest.class.getClassLoader(),
                new Class<?>[]{IMixinInfo.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getClassName" -> className;
                    case "getConfig" -> cfg;
                    default -> null;
                });
    }
}
