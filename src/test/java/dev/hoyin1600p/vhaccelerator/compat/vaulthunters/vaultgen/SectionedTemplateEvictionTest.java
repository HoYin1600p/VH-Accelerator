package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import net.minecraft.core.SectionPos;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class SectionedTemplateEvictionTest {
    private static final Set<String> REVIEWED_SECONDARY_MAP_GET_READERS = Set.of("placeChunkOnCallingThread");

    @Test
    void claimOrRebuildEvictsPlacedSectionRebuildsOnSecondClaimAndSkipsEmptySections() {
        SectionPos populatedPos = SectionPos.of(2, 1, -3);
        SectionPos emptyPos = SectionPos.of(2, 2, -3);
        Object original = new Object();
        Object rebuilt = new Object();
        AtomicInteger rebuildCalls = new AtomicInteger();

        ConcurrentHashMap<SectionPos, Object> sections = new ConcurrentHashMap<>();
        sections.put(populatedPos, original);
        Set<SectionPos> placed = new HashSet<>();
        Object lock = new Object();

        // First claim: returns original and evicts it from the backing ConcurrentHashMap.
        Object first = SectionedTemplateSectionEvictor.claimOrRebuild(
                sections, placed, lock, rebuilt, (ctx, pos) -> {
                    rebuildCalls.incrementAndGet();
                    return ctx;
                }, populatedPos);
        assertSame(original, first);
        assertFalse(sections.containsKey(populatedPos), "Placed section must be evicted immediately");
        assertTrue(placed.contains(populatedPos), "Evicted section must be recorded in placedSections");
        assertEquals(0, rebuildCalls.get());

        // Empty section: returns null, never pollutes placedSections, and never invokes rebuilder.
        Object empty = SectionedTemplateSectionEvictor.claimOrRebuild(
                sections, placed, lock, rebuilt, (ctx, pos) -> {
                    rebuildCalls.incrementAndGet();
                    return ctx;
                }, emptyPos);
        assertNull(empty);
        assertFalse(placed.contains(emptyPos), "Empty section must not be recorded as placed");
        assertEquals(0, rebuildCalls.get());

        // Second claim on an already-evicted section invokes the equivalent rebuild fallback.
        Object second = SectionedTemplateSectionEvictor.claimOrRebuild(
                sections, placed, lock, rebuilt, (ctx, pos) -> {
                    rebuildCalls.incrementAndGet();
                    assertEquals(populatedPos, pos);
                    return ctx;
                }, populatedPos);
        assertSame(rebuilt, second);
        assertEquals(1, rebuildCalls.get());
    }

    @Test
    void readOrRebuildReadsWithoutEvictingAndRebuildsAfterEviction() {
        SectionPos populatedPos = SectionPos.of(1, 0, 1);
        SectionPos emptyPos = SectionPos.of(1, 1, 1);
        Object original = new Object();
        Object rebuilt = new Object();
        AtomicInteger rebuildCalls = new AtomicInteger();

        ConcurrentHashMap<SectionPos, Object> sections = new ConcurrentHashMap<>();
        sections.put(populatedPos, original);
        Set<SectionPos> placed = new HashSet<>();
        Object lock = new Object();

        // Non-evicting read leaves section in map and does not rebuild.
        assertSame(original, SectionedTemplateSectionEvictor.readOrRebuild(
                sections, placed, lock, rebuilt, (ctx, p) -> {
                    rebuildCalls.incrementAndGet();
                    return ctx;
                }, populatedPos));
        assertTrue(sections.containsKey(populatedPos));
        assertTrue(placed.isEmpty());
        assertEquals(0, rebuildCalls.get());

        // Empty section stays null and does not rebuild.
        assertNull(SectionedTemplateSectionEvictor.readOrRebuild(
                sections, placed, lock, rebuilt, (ctx, p) -> {
                    rebuildCalls.incrementAndGet();
                    return ctx;
                }, emptyPos));
        assertEquals(0, rebuildCalls.get());

        // After place() evicts populatedPos, readOrRebuild reconstructs it instead of returning null.
        assertSame(original, SectionedTemplateSectionEvictor.claimOrRebuild(
                sections, placed, lock, rebuilt, (ctx, p) -> ctx, populatedPos));
        assertSame(rebuilt, SectionedTemplateSectionEvictor.readOrRebuild(
                sections, placed, lock, rebuilt, (ctx, p) -> {
                    rebuildCalls.incrementAndGet();
                    return ctx;
                }, populatedPos));
        assertEquals(1, rebuildCalls.get());
    }

    @Test
    void concurrentClaimsOnSamePositionNeverReturnNullAndProduceOneOriginalOneRebuild() throws Exception {
        SectionPos pos = SectionPos.of(3, 2, -1);
        Object original = new Object();
        Object rebuilt = new Object();
        ExecutorService exec = Executors.newFixedThreadPool(2);
        try {
            for (int iter = 0; iter < 2000; iter++) {
                ConcurrentHashMap<SectionPos, Object> sections = new ConcurrentHashMap<>();
                sections.put(pos, original);
                Set<SectionPos> placed = new HashSet<>();
                Object lock = new Object();
                CountDownLatch start = new CountDownLatch(1);

                Future<Object> f1 = exec.submit(() -> {
                    start.await();
                    return SectionedTemplateSectionEvictor.claimOrRebuild(
                            sections, placed, lock, rebuilt, (ctx, p) -> ctx, pos);
                });
                Future<Object> f2 = exec.submit(() -> {
                    start.await();
                    return SectionedTemplateSectionEvictor.claimOrRebuild(
                            sections, placed, lock, rebuilt, (ctx, p) -> ctx, pos);
                });
                start.countDown();

                Object r1 = f1.get(5, TimeUnit.SECONDS);
                Object r2 = f2.get(5, TimeUnit.SECONDS);
                assertNotNull(r1, "Concurrent claim must never return null (iter " + iter + ")");
                assertNotNull(r2, "Concurrent claim must never return null (iter " + iter + ")");
                assertTrue((r1 == original && r2 == rebuilt) || (r1 == rebuilt && r2 == original),
                        "Exactly one caller must receive original and the other rebuilt (iter " + iter + ")");
            }
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void claimOrRebuildPassesThroughNonConcurrentMapUnmodified() {
        SectionPos pos = SectionPos.of(0, 0, 0);
        Object section = new Object();
        Map<SectionPos, Object> plainMap = new HashMap<>();
        plainMap.put(pos, section);
        Set<SectionPos> placed = new HashSet<>();
        Object lock = new Object();

        assertSame(section, SectionedTemplateSectionEvictor.claimOrRebuild(
                plainMap, placed, lock, null, (ctx, p) -> {
                    throw new AssertionError("Rebuilder must not run on non-CHM map");
                }, pos));
        assertTrue(plainMap.containsKey(pos), "Non-CHM map must not be mutated");
        assertTrue(placed.isEmpty());
    }

    @Test
    void evictionMixinHasNoStaticInitializerAndTargetsSectionedTemplatePlace() throws Exception {
        String resource = "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/"
                + "SectionedTemplatePlaceEvictionMixin.class";
        try (InputStream in = SectionedTemplateEvictionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled mixin: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            assertEquals(0, node.methods.stream().filter(m -> "<clinit>".equals(m.name)).count(),
                    "SectionedTemplatePlaceEvictionMixin must not have <clinit>");
            assertTrue(node.methods.stream().anyMatch(m -> "vhaccelerator$takeOrRebuildSection".equals(m.name)));
            assertTrue(node.methods.stream().anyMatch(m -> "vhaccelerator$getOrRebuildSection".equals(m.name)));
        }
    }

    @Test
    void everyShippedVaultJarHasSingleMapGetInPlaceAndOnlyReviewedSecondaryReaders() throws Exception {
        List<Path> vaultJars;
        try (Stream<Path> files = Files.list(Path.of("libs"))) {
            vaultJars = files
                    .filter(p -> p.getFileName().toString().startsWith("the_vault-")
                            && p.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .toList();
        }
        assertFalse(vaultJars.isEmpty(), "Expected shipped Vault JARs under libs/");

        for (Path jarPath : vaultJars) {
            try (JarFile jar = new JarFile(jarPath.toFile())) {
                JarEntry entry = jar.getJarEntry(
                        "iskallia/vault/core/world/template/configured/SectionedTemplate.class");
                assertNotNull(entry, "Missing SectionedTemplate in " + jarPath.getFileName());
                ClassNode node = new ClassNode();
                try (InputStream in = jar.getInputStream(entry)) {
                    new ClassReader(in).accept(node, 0);
                }
                int placeMapGetCount = 0;
                for (MethodNode method : node.methods) {
                    int mapGets = 0;
                    for (AbstractInsnNode insn : method.instructions) {
                        if (insn instanceof MethodInsnNode mi
                                && "java/util/Map".equals(mi.owner)
                                && "get".equals(mi.name)
                                && "(Ljava/lang/Object;)Ljava/lang/Object;".equals(mi.desc)) {
                            mapGets++;
                        }
                    }
                    if ("place".equals(method.name)) {
                        placeMapGetCount += mapGets;
                    } else if (mapGets > 0 && !method.name.startsWith("lambda$")) {
                        assertTrue(REVIEWED_SECONDARY_MAP_GET_READERS.contains(method.name),
                                "Unreviewed SectionedTemplate Map.get reader in " + jarPath.getFileName()
                                        + ": " + method.name + method.desc);
                    }
                }
                assertEquals(1, placeMapGetCount,
                        "SectionedTemplate.place must have exactly one Map.get in " + jarPath.getFileName());
            }
        }
    }
}
