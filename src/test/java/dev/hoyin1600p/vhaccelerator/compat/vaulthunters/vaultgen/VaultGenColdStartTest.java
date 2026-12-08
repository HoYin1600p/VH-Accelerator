package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.CompatMixinGroups;
import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class VaultGenColdStartTest {
    @Test
    void vaultGenDiagnosticsRecordsBurstsWhenEnabledAndSkipsWhenDisabled() {
        boolean previous = VaultGenDiagnostics.isEnabled();
        try {
            VaultGenDiagnostics.resetForTests();
            VaultGenDiagnostics.setEnabled(false);
            VaultGenDiagnostics.recordLoadPalette(500, 10_000_000L);
            VaultGenDiagnostics.recordSectionSet(100, 1_000_000L, 500_000L);
            VaultGenDiagnostics.recordBedrockFill(4096, 2_000_000L);
            VaultGenDiagnostics.recordTileCollect(12, 300, 250_000L);
            assertFalse(VaultGenDiagnostics.snapshot().anyActivity(),
                    "Disabled VaultGenDiagnostics must not accumulate counts");

            VaultGenDiagnostics.setEnabled(true);
            VaultGenDiagnostics.recordLazyPoolCreated(3);
            VaultGenDiagnostics.recordGeneratorPoolConfigured(4, 31);
            VaultGenDiagnostics.recordRoomCachePrefetch(48, 2_000_000L);
            VaultGenDiagnostics.recordJigsawPrefetch(14, 2, 1_200_000L);
            VaultGenDiagnostics.recordStreamingLoad(15000, 12_000_000L);
            VaultGenDiagnostics.recordLoadPalette(1200, 30_000_000L);
            VaultGenDiagnostics.recordTileCollect(8, 1200, 1_500_000L);
            VaultGenDiagnostics.recordSectionSet(600, 4_000_000L, 2_000_000L);
            VaultGenDiagnostics.recordBedrockFill(4096, 3_000_000L, true, true);

            long futureNow = System.nanoTime() + VaultGenDiagnostics.QUIET_WINDOW_NANOS + 1_000_000L;
            String burst1 = VaultGenDiagnostics.flushBurstIfQuiet(futureNow);
            assertNotNull(burst1);
            assertTrue(burst1.contains("VHA_VAULTGEN_STATS phase=burst#1 lazyPoolThreads=3 genPoolCore=4"));
            assertTrue(burst1.contains("loadPalette[calls=1, blocks=1200"));
            assertTrue(burst1.contains("streamingLoad[calls=1, blocks=15000, fallbacks=0"));
            assertTrue(burst1.contains("slowGt25ms=1"));
            assertTrue(burst1.contains("roomPrefetch[calls=1, templates=48"));
            assertTrue(burst1.contains("jigsawPrefetch[calls=1, templates=14, skippedLargePools=2"));
            assertTrue(burst1.contains("sectionSet[calls=1, blocks=600"));
            assertTrue(burst1.contains("bedrockFill[calls=1, blocks=4096, emptySkips=1, uniformFills=1"));

            // Second burst only reports the delta since burst#1.
            VaultGenDiagnostics.recordSectionSet(200, 1_000_000L, 500_000L);
            String burst2 = VaultGenDiagnostics.flushBurstIfQuiet(
                    System.nanoTime() + VaultGenDiagnostics.QUIET_WINDOW_NANOS + 1_000_000L);
            assertNotNull(burst2);
            assertTrue(burst2.contains("phase=burst#2"));
            assertTrue(burst2.contains("loadPalette[calls=0, blocks=0"));
            assertTrue(burst2.contains("sectionSet[calls=1, blocks=200"));

            // Final summary reports cumulative totals across all bursts.
            String finalLine = VaultGenDiagnostics.logSummary("server_stopped");
            assertNotNull(finalLine);
            assertTrue(finalLine.contains("phase=server_stopped"));
            assertTrue(finalLine.contains("sectionSet[calls=2, blocks=800"));
        } finally {
            VaultGenDiagnostics.resetForTests();
            VaultGenDiagnostics.setEnabled(previous);
        }
    }

    @Test
    void lazyLoadingThreadCountRespectsConservativeServerCap() {
        assertEquals(1, VaultGenExecutors.lazyLoadingThreadCount(0));
        assertEquals(1, VaultGenExecutors.lazyLoadingThreadCount(1));
        assertEquals(2, VaultGenExecutors.lazyLoadingThreadCount(2));
        assertEquals(2, VaultGenExecutors.lazyLoadingThreadCount(3));
        assertEquals(2, VaultGenExecutors.lazyLoadingThreadCount(4));
        assertEquals(2, VaultGenExecutors.lazyLoadingThreadCount(5));
        assertEquals(3, VaultGenExecutors.lazyLoadingThreadCount(6));
        assertEquals(3, VaultGenExecutors.lazyLoadingThreadCount(7));
        assertEquals(4, VaultGenExecutors.lazyLoadingThreadCount(8));
        assertEquals(4, VaultGenExecutors.lazyLoadingThreadCount(16));
        assertEquals(4, VaultGenExecutors.lazyLoadingThreadCount(32));
    }

    @Test
    void configureGeneratorPoolUnblocksSingleCoreOverflowExecutorAndBoundsByMaxPoolSize() throws Exception {
        ThreadPoolExecutor overflowStyle = new ThreadPoolExecutor(
                1,
                8,
                10L,
                TimeUnit.MINUTES,
                new java.util.concurrent.LinkedBlockingQueue<>(135));
        try {
            VaultGenExecutors.configureGeneratorPool(overflowStyle, 4);
            assertEquals(4, overflowStyle.getCorePoolSize());
            assertTrue(overflowStyle.allowsCoreThreadTimeOut());

            CountDownLatch allStarted = new CountDownLatch(2);
            Future<?> f1 = overflowStyle.submit(() -> {
                allStarted.countDown();
                try {
                    assertTrue(allStarted.await(5L, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> f2 = overflowStyle.submit(() -> {
                allStarted.countDown();
                try {
                    assertTrue(allStarted.await(5L, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            f1.get(5L, TimeUnit.SECONDS);
            f2.get(5L, TimeUnit.SECONDS);
        } finally {
            overflowStyle.shutdownNow();
            assertTrue(overflowStyle.awaitTermination(5L, TimeUnit.SECONDS));
        }

        ThreadPoolExecutor tinyMax = new ThreadPoolExecutor(
                1,
                2,
                10L,
                TimeUnit.MINUTES,
                new java.util.concurrent.LinkedBlockingQueue<>(135));
        try {
            VaultGenExecutors.configureGeneratorPool(tinyMax, 4);
            assertEquals(2, tinyMax.getCorePoolSize(), "Core size must stay clamped to maximumPoolSize");
            assertTrue(tinyMax.allowsCoreThreadTimeOut());
        } finally {
            tinyMax.shutdownNow();
            assertTrue(tinyMax.awaitTermination(5L, TimeUnit.SECONDS));
        }
    }

    @Test
    void compatFirstUseCheckTogglePreservesFirstUseSemanticsInBothModes() {
        boolean previous = CompatMixinGroups.isFastFirstUseCheckEnabled();
        try {
            String mixinA = "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen.PartialBlockStateFastMixin";
            String mixinB = "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen.PartialBlockPropertiesFastMixin";
            CompatMixinGroups groups = new CompatMixinGroups(List.of(mixinA, mixinB), (t, m) -> false, name -> null);
            groups.publishDiagnostics(java.util.Map.of("physicalSide", "DEDICATED_SERVER", "debug", true));

            CompatMixinGroups.setFastFirstUseCheck(true);
            assertTrue(CompatMixinGroups.isFastFirstUseCheckEnabled());
            CompatMixinGroups.recordFirstUse(mixinA);
            CompatMixinGroups.recordFirstUse(mixinA);

            CompatMixinGroups.setFastFirstUseCheck(false);
            assertFalse(CompatMixinGroups.isFastFirstUseCheckEnabled());
            CompatMixinGroups.recordFirstUse(mixinB);
            CompatMixinGroups.recordFirstUse(mixinB);

            var snap = groups.snapshot();
            assertEquals(1, snap.size());
            assertEquals(2L, snap.get(0).get("firstCallbackInvocationCount"),
                    "Both fast-path and legacy modes must record first-use exactly once per mixin");
        } finally {
            CompatMixinGroups.setFastFirstUseCheck(previous);
        }
    }

    @Test
    void lazyLoadingPoolRunsConcurrentlyWithLowerPriorityNumberedDaemonThreads() throws Exception {
        ThreadFactory fixedNameNonDaemonFactory = r -> {
            Thread t = new Thread(r);
            t.setName("Vault-LazyLoading");
            t.setDaemon(false);
            t.setPriority(Thread.MAX_PRIORITY);
            return t;
        };

        ExecutorService pool = VaultGenExecutors.createLazyLoadingPool(fixedNameNonDaemonFactory);
        try {
            ThreadPoolExecutor tpe = assertInstanceOf(ThreadPoolExecutor.class, pool);
            int expectedThreads = VaultGenExecutors.lazyLoadingThreadCount();
            assertTrue(expectedThreads >= 1 && expectedThreads <= 4,
                    "Lazy loading thread count must be conservatively bounded in [1, 4], got " + expectedThreads);
            assertEquals(expectedThreads, tpe.getCorePoolSize());
            assertEquals(expectedThreads, tpe.getMaximumPoolSize());
            assertTrue(tpe.allowsCoreThreadTimeOut(), "Lazy loading pool must allow core thread timeout");
            assertEquals(60L, tpe.getKeepAliveTime(TimeUnit.SECONDS));

            int concurrentCount = Math.min(2, expectedThreads);
            CountDownLatch allStarted = new CountDownLatch(concurrentCount);
            Set<String> workerNames = ConcurrentHashMap.newKeySet();
            Set<Boolean> daemonFlags = ConcurrentHashMap.newKeySet();
            Set<Integer> priorities = ConcurrentHashMap.newKeySet();

            Runnable barrierTask = () -> {
                Thread current = Thread.currentThread();
                workerNames.add(current.getName());
                daemonFlags.add(current.isDaemon());
                priorities.add(current.getPriority());
                allStarted.countDown();
                try {
                    assertTrue(allStarted.await(5L, TimeUnit.SECONDS),
                            "Lazy loading pool must execute tasks concurrently up to its pool size");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Interrupted while awaiting concurrent execution", e);
                }
            };

            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < concurrentCount; i++) {
                futures.add(pool.submit(barrierTask));
            }
            for (Future<?> f : futures) {
                f.get(5L, TimeUnit.SECONDS);
            }

            assertEquals(concurrentCount, workerNames.size(), "Lazy loading threads must have distinct numbered names");
            for (String name : workerNames) {
                assertTrue(name.startsWith("Vault-LazyLoading-"),
                        "Expected numbered thread name preserving prefix, got: " + name);
            }
            assertEquals(Set.of(Boolean.TRUE), daemonFlags, "All lazy loading threads must be daemon");
            assertEquals(Set.of(VaultGenExecutors.WORKER_THREAD_PRIORITY), priorities,
                    "All lazy loading threads must run at NORM_PRIORITY - 1");
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5L, TimeUnit.SECONDS));
        }
    }

    @Test
    void lazyLoadingPoolHandlesNullFactoryAndNullThreadFromFactory() throws Exception {
        ExecutorService nullFactoryPool = VaultGenExecutors.createLazyLoadingPool(null);
        try {
            String name = nullFactoryPool.submit(() -> Thread.currentThread().getName()).get(5L, TimeUnit.SECONDS);
            assertTrue(name.startsWith("Vault-LazyLoading-"), "Expected default prefix, got: " + name);
        } finally {
            nullFactoryPool.shutdownNow();
            assertTrue(nullFactoryPool.awaitTermination(5L, TimeUnit.SECONDS));
        }

        ExecutorService nullThreadPool = VaultGenExecutors.createLazyLoadingPool(runnable -> null);
        try {
            Boolean daemon = nullThreadPool.submit(() -> Thread.currentThread().isDaemon()).get(5L, TimeUnit.SECONDS);
            assertTrue(daemon, "Fallback thread when factory returns null must be daemon");
        } finally {
            nullThreadPool.shutdownNow();
            assertTrue(nullThreadPool.awaitTermination(5L, TimeUnit.SECONDS));
        }
    }

    @Test
    void preloadTasksRestoreInterruptFlagAfterAwaitTerminationWithoutPrematureShutdownNow() throws Exception {
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch allowTaskFinish = new CountDownLatch(1);
        AtomicBoolean taskCompleted = new AtomicBoolean(false);
        AtomicInteger completedCount = new AtomicInteger(0);

        List<VaultGenExecutors.TemplateLoadEntry> entries = List.of(
                new VaultGenExecutors.TemplateLoadEntry(new ResourceLocation("the_vault", "test_room"), () -> {
                    taskStarted.countDown();
                    try {
                        assertTrue(allowTaskFinish.await(5L, TimeUnit.SECONDS));
                        taskCompleted.set(true);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError("Task must not be interrupted by premature shutdownNow()", e);
                    }
                }));

        ExecutorService workerPool = Executors.newFixedThreadPool(1);
        AtomicBoolean callerInterruptedAfterReturn = new AtomicBoolean(false);
        AtomicBoolean poolTerminatedAfterReturn = new AtomicBoolean(false);
        Thread caller = new Thread(() -> {
            VaultGenExecutors.runPreloadTasks(workerPool, entries, completedCount);
            callerInterruptedAfterReturn.set(Thread.currentThread().isInterrupted());
            poolTerminatedAfterReturn.set(workerPool.isTerminated());
            Thread.interrupted(); // clear
        }, "PreloadInterruptTestCaller");

        caller.start();
        assertTrue(taskStarted.await(5L, TimeUnit.SECONDS));
        // Interrupt the caller while it is blocked in future.get().
        caller.interrupt();
        // Give the caller a moment to catch InterruptedException and loop back into future.get(),
        // then allow the worker task to finish normally.
        Thread.sleep(50L);
        allowTaskFinish.countDown();
        caller.join(5_000L);

        assertFalse(caller.isAlive(), "Caller thread must finish cleanly");
        assertTrue(taskCompleted.get(), "In-flight template task must finish without premature shutdownNow()");
        assertEquals(1, completedCount.get());
        assertTrue(poolTerminatedAfterReturn.get(), "Preload executor must terminate cleanly before return");
        assertTrue(callerInterruptedAfterReturn.get(),
                "Caller thread's interrupt flag must be restored after awaitTermination");
    }

    @Test
    void coldStartMixinsMatchBytecodeAndVaultGenLayoutsPassAcrossAllShippedVaultJars() throws Exception {
        ClassNode templateMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/StructureTemplateLazyLoadMixin.class");
        assertMixinTarget(templateMixin, "iskallia/vault/core/world/template/StructureTemplate");
        assertFalse(hasClinit(templateMixin), "StructureTemplateLazyLoadMixin must not have <clinit>");
        assertTrue(hasRedirectHandler(
                templateMixin,
                "<clinit>",
                "Ljava/util/concurrent/Executors;newSingleThreadExecutor(Ljava/util/concurrent/ThreadFactory;)Ljava/util/concurrent/ExecutorService;",
                true
        ));
        assertTrue(hasInjectHandler(templateMixin, "loadPalette", false));
        assertTrue(hasField(templateMixin, "tiles", "Ljava/util/Map;"));
        assertTrue(hasField(templateMixin, "palette",
                "Liskallia/vault/core/world/template/StructureTemplate$IdPalette;"));
        assertTrue(hasField(templateMixin, "path", "Ljava/lang/String;"));
        assertTrue(hasField(templateMixin, "filter",
                "Liskallia/vault/core/world/data/tile/TilePredicate;"));

        ClassNode cacheMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/ModConfigsParallelCacheMixin.class");
        assertMixinTarget(cacheMixin, "iskallia/vault/init/ModConfigs");
        assertFalse(hasClinit(cacheMixin), "ModConfigsParallelCacheMixin must not have <clinit>");
        assertTrue(hasInjectHandler(cacheMixin, "cacheTemplates", true));

        List<Path> vaultJars = listShippedVaultJars();
        assertFalse(vaultJars.isEmpty(), "Expected shipped Vault jars in libs/");

        for (Path jarPath : vaultJars) {
            try (JarFile jar = new JarFile(jarPath.toFile())) {
                MixinTargetPreflight.ClassLookup lookup = jarLookup(jar);
                assertEquals(List.of(), VaultGenLayouts.problems(lookup),
                        "VaultGenLayouts must pass with zero problems for " + jarPath.getFileName());

                ClassNode structureTemplate = readClassFromJar(
                        jar, "iskallia/vault/core/world/template/StructureTemplate.class");
                MethodNode clinit = findMethod(structureTemplate, "<clinit>", "()V");
                assertNotNull(clinit, "StructureTemplate.<clinit> must exist in " + jarPath.getFileName());
                assertTrue(containsInvoke(
                        clinit,
                        "java/util/concurrent/Executors",
                        "newSingleThreadExecutor",
                        "(Ljava/util/concurrent/ThreadFactory;)Ljava/util/concurrent/ExecutorService;"
                ), "StructureTemplate.<clinit> must call Executors.newSingleThreadExecutor in " + jarPath.getFileName());
                assertNotNull(findMethod(
                        structureTemplate,
                        "loadPalette",
                        "(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V"
                ), "StructureTemplate.loadPalette must exist in " + jarPath.getFileName());
                assertTrue(hasField(structureTemplate, "tiles", "Ljava/util/Map;"));
                assertTrue(hasField(structureTemplate, "palette",
                        "Liskallia/vault/core/world/template/StructureTemplate$IdPalette;"));
                assertTrue(hasField(structureTemplate, "path", "Ljava/lang/String;"));
                assertTrue(hasField(structureTemplate, "filter",
                        "Liskallia/vault/core/world/data/tile/TilePredicate;"));

                ClassNode modConfigs = readClassFromJar(jar, "iskallia/vault/init/ModConfigs.class");
                assertNotNull(findMethod(modConfigs, "cacheTemplates", "()V"),
                        "ModConfigs.cacheTemplates must exist in " + jarPath.getFileName());
            }
        }
    }

    @Test
    void vaultGenLayoutsRejectsDriftedBytecodeMissingBedrockMethodsAndMissingHelpers() throws Exception {
        List<Path> vaultJars = listShippedVaultJars();
        assertFalse(vaultJars.isEmpty(), "Expected shipped Vault jars in libs/");
        try (JarFile jar = new JarFile(vaultJars.get(0).toFile())) {
            MixinTargetPreflight.ClassLookup base = jarLookup(jar);
            assertEquals(List.of(), VaultGenLayouts.problems(base));

            // 1. Mutated StructureTemplate.loadPalette bytecode must be rejected.
            ClassNode mutatedTemplate = base.find("iskallia/vault/core/world/template/StructureTemplate");
            MethodNode loadPalette = findMethod(mutatedTemplate, "loadPalette",
                    "(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V");
            loadPalette.instructions.insert(new InsnNode(Opcodes.NOP));
            List<String> templateProblems = VaultGenLayouts.problems(
                    name -> "iskallia/vault/core/world/template/StructureTemplate".equals(name)
                            ? mutatedTemplate : base.find(name));
            assertTrue(templateProblems.stream().anyMatch(p -> p.contains("loadPalette")),
                    "Expected loadPalette fingerprint failure, got: " + templateProblems);

            // 2. BedrockFill declaring neither blocksToFill nor fillSection must be rejected.
            ClassNode strippedBedrock = base.find("iskallia/vault/core/world/generator/BedrockFill");
            strippedBedrock.methods.removeIf(m -> m.name.equals("blocksToFill") || m.name.equals("fillSection"));
            List<String> bedrockProblems = VaultGenLayouts.problems(
                    name -> "iskallia/vault/core/world/generator/BedrockFill".equals(name)
                            ? strippedBedrock : base.find(name));
            assertTrue(bedrockProblems.stream().anyMatch(p -> p.contains("BedrockFill declares neither")),
                    "Expected BedrockFill failure, got: " + bedrockProblems);

            // 3. BlocksToProtoSectionTask overriding setBlocks must be rejected.
            ClassNode overridingProto = base.find("iskallia/vault/core/world/template/tasks/BlocksToProtoSectionTask");
            overridingProto.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "setBlocks",
                    "(ILjava/util/List;Z)Ljava/util/List;", null, null));
            List<String> overrideProblems = VaultGenLayouts.problems(
                    name -> "iskallia/vault/core/world/template/tasks/BlocksToProtoSectionTask".equals(name)
                            ? overridingProto : base.find(name));
            assertTrue(overrideProblems.stream().anyMatch(p -> p.contains("unexpected override")),
                    "Expected unexpected override failure, got: " + overrideProblems);

            // 4. Missing helper-referenced Vault class/method must be rejected.
            ClassNode strippedRegistry = base.find("iskallia/vault/core/world/data/BlockRegistry");
            strippedRegistry.methods.removeIf(m -> m.name.equals("getIdForBlock"));
            List<String> helperProblems = VaultGenLayouts.problems(
                    name -> "iskallia/vault/core/world/data/BlockRegistry".equals(name)
                            ? strippedRegistry : base.find(name));
            assertTrue(helperProblems.stream().anyMatch(p -> p.contains("getIdForBlock")),
                    "Expected missing helper method failure, got: " + helperProblems);
        }
    }

    static List<Path> listShippedVaultJars() throws IOException {
        Path libs = Path.of("libs");
        if (Files.isDirectory(libs)) {
            try (Stream<Path> files = Files.list(libs)) {
                List<Path> found = files
                        .filter(p -> p.getFileName().toString().startsWith("the_vault-")
                                && p.getFileName().toString().endsWith(".jar"))
                        .sorted()
                        .toList();
                if (!found.isEmpty()) {
                    return found;
                }
            }
        }
        String vaultJarPath = System.getProperty("vha.test.vaultApiJar");
        return vaultJarPath != null ? List.of(Path.of(vaultJarPath)) : List.of();
    }

    static MixinTargetPreflight.ClassLookup jarLookup(JarFile jar) {
        return internalName -> {
            JarEntry entry = jar.getJarEntry(internalName + ".class");
            if (entry != null) {
                try (InputStream in = jar.getInputStream(entry)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, 0);
                    return node;
                }
            }
            try (InputStream in = VaultGenColdStartTest.class.getClassLoader()
                    .getResourceAsStream(internalName + ".class")) {
                if (in == null) {
                    return null;
                }
                ClassNode node = new ClassNode();
                new ClassReader(in).accept(node, 0);
                return node;
            }
        };
    }

    private static ClassNode readClassFromClasspath(String resource) throws IOException {
        try (InputStream in = VaultGenColdStartTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static ClassNode readClassFromJar(JarFile jar, String entryName) throws IOException {
        JarEntry entry = jar.getJarEntry(entryName);
        assertNotNull(entry, "Missing entry in Vault jar: " + entryName);
        try (InputStream in = jar.getInputStream(entry)) {
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static boolean hasClinit(ClassNode node) {
        return findMethod(node, "<clinit>", "()V") != null;
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        for (FieldNode field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean containsInvoke(MethodNode method, String owner, String name, String desc) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && owner.equals(call.owner)
                    && name.equals(call.name)
                    && desc.equals(call.desc)) {
                return true;
            }
        }
        return false;
    }

    private static void assertMixinTarget(ClassNode node, String expectedInternalName) {
        AnnotationNode mixin = findAnnotation(node.invisibleAnnotations, node.visibleAnnotations,
                "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixin, "Missing @Mixin on " + node.name);
        Object value = annotationValue(mixin, "value");
        assertNotNull(value, "Missing @Mixin value on " + node.name);
        @SuppressWarnings("unchecked")
        List<Type> targets = (List<Type>) value;
        assertTrue(targets.stream().anyMatch(t -> expectedInternalName.equals(t.getInternalName())),
                node.name + " must target " + expectedInternalName);
        assertEquals(Boolean.FALSE, annotationValue(mixin, "remap"),
                node.name + " must set remap=false");
    }

    private static boolean hasInjectHandler(ClassNode node, String targetMethod, boolean expectStatic) {
        for (MethodNode method : node.methods) {
            AnnotationNode inject = findAnnotation(method.invisibleAnnotations, method.visibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/Inject;");
            if (inject != null) {
                Object methods = annotationValue(inject, "method");
                if (methods instanceof List<?> list && list.contains(targetMethod)) {
                    boolean isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
                    assertEquals(expectStatic, isStatic,
                            node.name + "#" + method.name + " static modifier mismatch");
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasRedirectHandler(
            ClassNode node,
            String targetMethod,
            String expectedInvokeTarget,
            boolean expectStatic
    ) {
        for (MethodNode method : node.methods) {
            AnnotationNode redirect = findAnnotation(method.invisibleAnnotations, method.visibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/Redirect;");
            if (redirect != null) {
                Object methods = annotationValue(redirect, "method");
                Object at = annotationValue(redirect, "at");
                if (methods instanceof List<?> list && list.contains(targetMethod)
                        && at instanceof AnnotationNode atNode
                        && expectedInvokeTarget.equals(annotationValue(atNode, "target"))) {
                    boolean isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
                    assertEquals(expectStatic, isStatic,
                            node.name + "#" + method.name + " static modifier mismatch");
                    return true;
                }
            }
        }
        return false;
    }

    private static AnnotationNode findAnnotation(
            List<AnnotationNode> invisible,
            List<AnnotationNode> visible,
            String desc
    ) {
        AnnotationNode found = findAnnotation(invisible, desc);
        return found != null ? found : findAnnotation(visible, desc);
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations, String desc) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (desc.equals(ann.desc)) {
                return ann;
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }
}
