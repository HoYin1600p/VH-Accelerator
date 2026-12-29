package dev.hoyin1600p.vhaccelerator.client.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.model.MultiVariant;
import net.minecraft.client.renderer.block.model.multipart.AndCondition;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.KeyValueCondition;
import net.minecraft.client.renderer.block.model.multipart.OrCondition;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import sun.misc.Unsafe;

class SelectorPredicateCacheTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final String MIXIN_INTERNAL =
            "dev/hoyin1600p/vhaccelerator/mixin/client/SelectorPredicateCacheMixin";
    private static final String SELECTOR_INTERNAL =
            "net/minecraft/client/renderer/block/model/multipart/Selector";
    private static final String SELECTOR_SUB_INTERNAL =
            "net/minecraft/client/renderer/block/model/multipart/Selector$TestSubclass";
    private static final String CALLBACK_INTERNAL =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final String CACHE_FIELD = "vhaccelerator$predicateCache";
    private static final String HEAD_HANDLER = "vhaccelerator$getCachedPredicate";
    private static final String RETURN_HANDLER = "vhaccelerator$storeCachedPredicate";
    private static final String GET_PREDICATE_DESC =
            "(Lnet/minecraft/world/level/block/state/StateDefinition;)Ljava/util/function/Predicate;";
    private static final String HANDLER_DESC =
            "(Lnet/minecraft/world/level/block/state/StateDefinition;"
                    + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V";

    private Boolean previousCompareMode;

    @BeforeEach
    void setUp() throws Exception {
        previousCompareMode = readCompareModeLaunchValue();
        writeCompareModeLaunchValue(Boolean.FALSE);
        SelectorPredicateCache.resetLaunchForTest();
    }

    @AfterEach
    void tearDown() throws Exception {
        SelectorPredicateCache.resetLaunchForTest();
        writeCompareModeLaunchValue(previousCompareMode);
    }

    @Test
    void nullGuardsAvoidNpeInLookupAndStore() {
        StateDefinition<Block, BlockState> defA = newDefinition();
        StateDefinition<Block, BlockState> defB = newDefinition();
        Predicate<BlockState> predA = state -> true;
        Predicate<BlockState> predB = state -> false;

        assertNull(SelectorPredicateCache.lookup(null, defA));
        assertNull(SelectorPredicateCache.lookup(SelectorPredicateCache.UNCACHEABLE, defA));

        SelectorPredicateCache.Entry entry = new SelectorPredicateCache.Entry(defA, predA);
        assertNull(SelectorPredicateCache.lookup(entry, null));

        SelectorPredicateCache.StoreResult promoted = SelectorPredicateCache.store(entry, defB, predB);
        assertInstanceOf(ConcurrentHashMap.class, promoted.cache());
        assertNull(SelectorPredicateCache.lookup(promoted.cache(), null));

        SelectorPredicateCache.StoreResult uncacheable =
                SelectorPredicateCache.store(SelectorPredicateCache.UNCACHEABLE, defA, predA);
        assertSame(SelectorPredicateCache.UNCACHEABLE, uncacheable.cache());
        assertSame(predA, uncacheable.winner());

        SelectorPredicateCache.StoreResult nullDef =
                SelectorPredicateCache.store(entry, null, predA);
        assertSame(entry, nullDef.cache());
        assertSame(predA, nullDef.winner());

        SelectorPredicateCache.StoreResult nullPred =
                SelectorPredicateCache.store(entry, defA, null);
        assertSame(entry, nullPred.cache());
        assertNull(nullPred.winner());

        assertThrows(NullPointerException.class, () -> new SelectorPredicateCache.Entry(null, predA));
        assertThrows(NullPointerException.class, () -> new SelectorPredicateCache.Entry(defA, null));
    }

    @Test
    void leafOnlyEligibilityRejectsCompositeAndCustomConditions() {
        assertTrue(SelectorPredicateCache.isCacheableCondition(Condition.TRUE));
        assertTrue(SelectorPredicateCache.isCacheableCondition(Condition.FALSE));
        assertTrue(SelectorPredicateCache.isCacheableCondition(new KeyValueCondition("lit", "true")));

        assertFalse(SelectorPredicateCache.isCacheableCondition(null));
        assertFalse(SelectorPredicateCache.isCacheableCondition(def -> state -> true));
        assertFalse(SelectorPredicateCache.isCacheableCondition(new KeyValueCondition("lit", "true") {
        }));
        List<Condition> mutable = new ArrayList<>();
        mutable.add(Condition.TRUE);
        assertFalse(SelectorPredicateCache.isCacheableCondition(new AndCondition(mutable)));
        assertFalse(SelectorPredicateCache.isCacheableCondition(new OrCondition(mutable)));
    }

    @Test
    void singleSlotFastPathUsesEntryAndReferenceIdentity() {
        StateDefinition<Block, BlockState> defA = newDefinition();
        StateDefinition<Block, BlockState> defB = newDefinition();
        Predicate<BlockState> predA = state -> true;

        SelectorPredicateCache.StoreResult stored = SelectorPredicateCache.store(null, defA, predA);
        SelectorPredicateCache.Entry entry =
                assertInstanceOf(SelectorPredicateCache.Entry.class, stored.cache());
        assertSame(predA, stored.winner());
        assertSame(predA, SelectorPredicateCache.lookup(entry, defA));
        assertNull(SelectorPredicateCache.lookup(entry, defB));
    }

    @Test
    void identitySemanticsHoldAfterPromotionEvenWhenEqualsAndHashCodeAlwaysMatch() {
        StateDefinition<Block, BlockState> defA = new AlwaysEqualStateDefinition(allocateBlock());
        StateDefinition<Block, BlockState> defB = new AlwaysEqualStateDefinition(allocateBlock());
        StateDefinition<Block, BlockState> defC = new AlwaysEqualStateDefinition(allocateBlock());
        assertEquals(defA, defB);
        assertEquals(defA.hashCode(), defB.hashCode());

        Predicate<BlockState> predA = state -> true;
        Predicate<BlockState> predB = state -> false;

        Object cache = SelectorPredicateCache.store(null, defA, predA).cache();
        cache = SelectorPredicateCache.store(cache, defB, predB).cache();
        assertInstanceOf(ConcurrentHashMap.class, cache);

        assertSame(predA, SelectorPredicateCache.lookup(cache, defA));
        assertSame(predB, SelectorPredicateCache.lookup(cache, defB));
        assertNull(SelectorPredicateCache.lookup(cache, defC));
    }

    @Test
    void concurrentSameDefinitionMissReturnsCanonicalWinnerWithoutPromoting() throws Exception {
        StateDefinition<Block, BlockState> defA = newDefinition();
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int round = 0; round < 50; round++) {
                AtomicReference<Object> cache = new AtomicReference<>();
                Object lock = new Object();
                CyclicBarrier barrier = new CyclicBarrier(threads);
                List<Future<Predicate<BlockState>>> futures = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    futures.add(pool.submit(() -> {
                        Predicate<BlockState> candidate = new Predicate<>() {
                            @Override
                            public boolean test(BlockState state) {
                                return true;
                            }
                        };
                        barrier.await(5, TimeUnit.SECONDS);
                        synchronized (lock) {
                            Object latest = cache.get();
                            SelectorPredicateCache.StoreResult result =
                                    SelectorPredicateCache.store(latest, defA, candidate);
                            if (result.cache() != latest) {
                                cache.set(result.cache());
                            }
                            return result.winner();
                        }
                    }));
                }
                Predicate<BlockState> firstWinner = futures.get(0).get(5, TimeUnit.SECONDS);
                for (Future<Predicate<BlockState>> future : futures) {
                    assertSame(firstWinner, future.get(5, TimeUnit.SECONDS));
                }
                assertInstanceOf(SelectorPredicateCache.Entry.class, cache.get());
                assertSame(firstWinner, SelectorPredicateCache.lookup(cache.get(), defA));
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void concurrentDistinctDefinitionPromotionPreservesAllEntriesWithoutPartialMap() throws Exception {
        StateDefinition<Block, BlockState> defA = newDefinition();
        StateDefinition<Block, BlockState> defB = newDefinition();
        StateDefinition<Block, BlockState> defC = newDefinition();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            for (int round = 0; round < 50; round++) {
                AtomicReference<Object> cache = new AtomicReference<>();
                Object lock = new Object();
                CyclicBarrier start = new CyclicBarrier(3);
                CountDownLatch writersDone = new CountDownLatch(2);
                Predicate<BlockState> predA = state -> true;
                Predicate<BlockState> predB = state -> false;
                AtomicReference<AssertionError> readerFailure = new AtomicReference<>();

                Future<?> reader = pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    while (writersDone.getCount() > 0) {
                        Object observed = cache.get();
                        if (observed instanceof ConcurrentHashMap<?, ?>) {
                            if (SelectorPredicateCache.lookup(observed, defA) != predA
                                    || SelectorPredicateCache.lookup(observed, defB) != predB) {
                                readerFailure.set(new AssertionError("Observed partial promoted map"));
                                return null;
                            }
                        }
                    }
                    return null;
                });

                Callable<Void> storeA = () -> {
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        synchronized (lock) {
                            Object latest = cache.get();
                            SelectorPredicateCache.StoreResult result =
                                    SelectorPredicateCache.store(latest, defA, predA);
                            if (result.cache() != latest) {
                                cache.set(result.cache());
                            }
                        }
                    } finally {
                        writersDone.countDown();
                    }
                    return null;
                };
                Callable<Void> storeB = () -> {
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        synchronized (lock) {
                            Object latest = cache.get();
                            SelectorPredicateCache.StoreResult result =
                                    SelectorPredicateCache.store(latest, defB, predB);
                            if (result.cache() != latest) {
                                cache.set(result.cache());
                            }
                        }
                    } finally {
                        writersDone.countDown();
                    }
                    return null;
                };

                Future<Void> futureA = pool.submit(storeA);
                Future<Void> futureB = pool.submit(storeB);
                futureA.get(5, TimeUnit.SECONDS);
                futureB.get(5, TimeUnit.SECONDS);
                reader.get(5, TimeUnit.SECONDS);
                if (readerFailure.get() != null) {
                    throw readerFailure.get();
                }

                Object promoted = cache.get();
                assertInstanceOf(ConcurrentHashMap.class, promoted);
                assertSame(predA, SelectorPredicateCache.lookup(promoted, defA));
                assertSame(predB, SelectorPredicateCache.lookup(promoted, defB));

                Predicate<BlockState> predC1 = state -> true;
                Predicate<BlockState> predC2 = state -> false;
                SelectorPredicateCache.StoreResult c1 =
                        SelectorPredicateCache.store(promoted, defC, predC1);
                SelectorPredicateCache.StoreResult c2 =
                        SelectorPredicateCache.store(promoted, defC, predC2);
                assertSame(predC1, c1.winner());
                assertSame(predC1, c2.winner());
                assertSame(predC1, SelectorPredicateCache.lookup(promoted, defC));
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void writeOnceLaunchCaptureAndCompareModeAndTestOverride() {
        assertFalse(SelectorPredicateCache.enabled());

        SelectorPredicateCache.captureLaunchSetting(true);
        assertTrue(SelectorPredicateCache.enabled());

        // Second capture is ignored.
        SelectorPredicateCache.captureLaunchSetting(false);
        assertTrue(SelectorPredicateCache.enabled());

        // Compare Mode disables runtime execution even when launchEnabled is true.
        BootstrapCompareMode.set(true);
        assertFalse(SelectorPredicateCache.enabled());

        // Explicit test override takes precedence over both launchEnabled and Compare Mode.
        SelectorPredicateCache.setEnabledForTest(Boolean.TRUE);
        assertTrue(SelectorPredicateCache.enabled());
        SelectorPredicateCache.setEnabledForTest(Boolean.FALSE);
        assertFalse(SelectorPredicateCache.enabled());
        SelectorPredicateCache.setEnabledForTest(null);
        assertFalse(SelectorPredicateCache.enabled());

        BootstrapCompareMode.set(false);
        assertTrue(SelectorPredicateCache.enabled());
    }

    @Test
    void truthTableEquivalenceMatchesUncachedConditions() throws Exception {
        BooleanProperty lit = BooleanProperty.create("lit");
        IntegerProperty level = IntegerProperty.create("level", 0, 3);
        StateDefinition<Block, BlockState> defA = newDefinition(lit, level);
        StateDefinition<Block, BlockState> defB = newDefinition(lit, level);
        List<BlockState> statesA = defA.getPossibleStates();
        List<BlockState> statesB = defB.getPossibleStates();
        assertEquals(8, statesA.size());
        assertEquals(8, statesB.size());

        List<Condition> conditions = List.of(
                Condition.TRUE,
                Condition.FALSE,
                new KeyValueCondition("lit", "true"),
                new KeyValueCondition("level", "1"),
                new KeyValueCondition("level", "1|3"),
                new KeyValueCondition("level", "!1|3")
        );

        WovenSelectorHarness harness = WovenSelectorHarness.create();
        MultiVariant variant = new MultiVariant(List.of());
        SelectorPredicateCache.captureLaunchSetting(true);

        for (Condition condition : conditions) {
            assertTrue(SelectorPredicateCache.isCacheableCondition(condition));
            Predicate<BlockState> expectedA = condition.getPredicate(defA);
            Predicate<BlockState> expectedB = condition.getPredicate(defB);
            Object selector = harness.newSelector(condition, variant);

            // Single-slot Entry hit and truth-table equivalence
            Predicate<BlockState> cachedA1 = harness.getPredicate(selector, defA);
            Predicate<BlockState> cachedA2 = harness.getPredicate(selector, defA);
            assertSame(cachedA1, cachedA2);
            assertInstanceOf(SelectorPredicateCache.Entry.class, harness.readCacheField(selector));
            for (BlockState state : statesA) {
                assertEquals(expectedA.test(state), cachedA1.test(state),
                        () -> condition + " on " + state.getValues());
            }

            // Promoted ConcurrentHashMap hit and truth-table equivalence
            Predicate<BlockState> cachedB1 = harness.getPredicate(selector, defB);
            Predicate<BlockState> cachedB2 = harness.getPredicate(selector, defB);
            assertSame(cachedB1, cachedB2);
            assertSame(cachedA1, harness.getPredicate(selector, defA));
            assertInstanceOf(ConcurrentHashMap.class, harness.readCacheField(selector));
            for (BlockState state : statesB) {
                assertEquals(expectedB.test(state), cachedB1.test(state),
                        () -> condition + " promoted on " + state.getValues());
            }
        }
    }

    @Test
    void mixinClassHasZeroClinitZeroStaticFieldsZeroNestedClassesAndOneVolatileObjectField()
            throws Exception {
        ClassNode mixinNode = readClassNode(MIXIN_INTERNAL);
        assertNull(mixinNode.methods.stream()
                .filter(m -> "<clinit>".equals(m.name))
                .findFirst()
                .orElse(null), "Mixin must not declare <clinit>");
        assertTrue(mixinNode.innerClasses.stream()
                .noneMatch(ic -> ic.name.startsWith(MIXIN_INTERNAL + "$")),
                "Mixin must not declare nested classes");
        List<FieldNode> staticFields = mixinNode.fields.stream()
                .filter(f -> (f.access & Opcodes.ACC_STATIC) != 0)
                .toList();
        assertTrue(staticFields.isEmpty(), "Mixin must not declare static fields");

        List<FieldNode> uniqueFields = mixinNode.fields.stream()
                .filter(f -> !f.name.equals("condition"))
                .toList();
        assertEquals(1, uniqueFields.size());
        FieldNode cacheField = uniqueFields.get(0);
        assertEquals(CACHE_FIELD, cacheField.name);
        assertEquals("Ljava/lang/Object;", cacheField.desc);
        assertTrue((cacheField.access & Opcodes.ACC_VOLATILE) != 0);
        assertNull(cacheField.value);
    }

    @Test
    void isolatedAsmWovenSelectorCachesPromotesBypassesUncacheableAndPropagatesErrors()
            throws Exception {
        WovenSelectorHarness harness = WovenSelectorHarness.create();
        StateDefinition<Block, BlockState> defA = newDefinition();
        StateDefinition<Block, BlockState> defB = newDefinition();
        MultiVariant variant = new MultiVariant(List.of());

        SelectorPredicateCache.captureLaunchSetting(true);

        // 1. Leaf KeyValueCondition caches in single-slot Entry and hits on repeat call.
        BooleanProperty lit = BooleanProperty.create("lit");
        StateDefinition<Block, BlockState> litDef = newDefinition(lit);
        StateDefinition<Block, BlockState> litDef2 = newDefinition(lit);
        Object leafSelector = harness.newSelector(new KeyValueCondition("lit", "true"), variant);
        Predicate<BlockState> first = harness.getPredicate(leafSelector, litDef);
        Predicate<BlockState> second = harness.getPredicate(leafSelector, litDef);
        assertSame(first, second);
        assertInstanceOf(SelectorPredicateCache.Entry.class, harness.readCacheField(leafSelector));

        // 2. Second distinct definition promotes to ConcurrentHashMap preserving both.
        Predicate<BlockState> third = harness.getPredicate(leafSelector, litDef2);
        assertInstanceOf(ConcurrentHashMap.class, harness.readCacheField(leafSelector));
        assertSame(first, harness.getPredicate(leafSelector, litDef));
        assertSame(third, harness.getPredicate(leafSelector, litDef2));

        // 3. Disabled pass-through does not read or write cache.
        SelectorPredicateCache.setEnabledForTest(Boolean.FALSE);
        Object disabledSelector = harness.newSelector(new KeyValueCondition("lit", "true"), variant);
        Predicate<BlockState> uncached1 = harness.getPredicate(disabledSelector, litDef);
        Predicate<BlockState> uncached2 = harness.getPredicate(disabledSelector, litDef);
        assertNotSame(uncached1, uncached2);
        assertNull(harness.readCacheField(disabledSelector));
        SelectorPredicateCache.setEnabledForTest(null);

        // 4. Concurrent same-definition miss on woven Selector returns canonical winner and stays Entry.
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Object raceSelector = harness.newSelector(new KeyValueCondition("lit", "true"), variant);
            CyclicBarrier barrier = new CyclicBarrier(4);
            List<Future<Predicate<BlockState>>> futures = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return harness.getPredicate(raceSelector, litDef);
                }));
            }
            Predicate<BlockState> winner = futures.get(0).get(5, TimeUnit.SECONDS);
            for (Future<Predicate<BlockState>> future : futures) {
                assertSame(winner, future.get(5, TimeUnit.SECONDS));
            }
            assertInstanceOf(SelectorPredicateCache.Entry.class, harness.readCacheField(raceSelector));
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }

        // 5. Mutable AndCondition marks UNCACHEABLE and sees collection mutations.
        List<Condition> mutableList = new ArrayList<>();
        mutableList.add(Condition.TRUE);
        Object andSelector = harness.newSelector(new AndCondition(mutableList), variant);
        assertTrue(harness.getPredicate(andSelector, defA).test(null));
        assertSame(SelectorPredicateCache.UNCACHEABLE, harness.readCacheField(andSelector));
        mutableList.clear();
        mutableList.add(Condition.FALSE);
        assertFalse(harness.getPredicate(andSelector, defA).test(null));

        // 6. Iterable throwing on second traversal confirms AndCondition is not cached.
        AtomicInteger traversals = new AtomicInteger();
        Iterable<Condition> throwOnSecond = () -> {
            if (traversals.incrementAndGet() >= 2) {
                throw new IllegalStateException("second traversal");
            }
            return List.of(Condition.TRUE).iterator();
        };
        Object throwingAndSelector = harness.newSelector(new AndCondition(throwOnSecond), variant);
        assertTrue(harness.getPredicate(throwingAndSelector, defA).test(null));
        assertSame(SelectorPredicateCache.UNCACHEABLE, harness.readCacheField(throwingAndSelector));
        IllegalStateException secondErr = assertThrows(
                IllegalStateException.class,
                () -> harness.getPredicate(throwingAndSelector, defA)
        );
        assertEquals("second traversal", secondErr.getMessage());

        // 7. Custom Condition and KeyValueCondition subclass bypass and mark UNCACHEABLE.
        AtomicInteger customCalls = new AtomicInteger();
        Condition customCondition = def -> {
            customCalls.incrementAndGet();
            return state -> true;
        };
        Object customSelector = harness.newSelector(customCondition, variant);
        harness.getPredicate(customSelector, defA);
        harness.getPredicate(customSelector, defA);
        assertEquals(2, customCalls.get());
        assertSame(SelectorPredicateCache.UNCACHEABLE, harness.readCacheField(customSelector));

        // 8. Selector subclass bypasses caching and marks UNCACHEABLE.
        Object subSelector = harness.newSubclassSelector(new KeyValueCondition("lit", "true"), variant);
        Predicate<BlockState> sub1 = harness.getPredicate(subSelector, litDef);
        Predicate<BlockState> sub2 = harness.getPredicate(subSelector, litDef);
        assertNotSame(sub1, sub2);
        assertSame(SelectorPredicateCache.UNCACHEABLE, harness.readCacheField(subSelector));

        // 9. Exception propagation from failing Condition leaves cache untouched (null).
        Condition failingCondition = def -> {
            throw new IllegalArgumentException("boom");
        };
        Object failingSelector = harness.newSelector(failingCondition, variant);
        IllegalArgumentException thrown = assertThrows(
                IllegalArgumentException.class,
                () -> harness.getPredicate(failingSelector, defB)
        );
        assertEquals("boom", thrown.getMessage());
        assertNull(harness.readCacheField(failingSelector));
    }

    private static StateDefinition<Block, BlockState> newDefinition(Property<?>... properties) {
        Block block = allocateBlock();
        StateDefinition.Builder<Block, BlockState> builder = new StateDefinition.Builder<>(block);
        builder.add(properties);
        return builder.create(owner -> null, BlockState::new);
    }

    private static Block allocateBlock() {
        try {
            Block block = (Block) unsafe().allocateInstance(Block.class);
            Field props = BlockBehaviour.class.getDeclaredField("properties");
            props.setAccessible(true);
            props.set(block, BlockBehaviour.Properties.of(Material.STONE));
            return block;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to allocate test Block", exception);
        }
    }

    private static Unsafe unsafe() {
        try {
            Field theUnsafe = Unsafe.class.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            return (Unsafe) theUnsafe.get(null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to access sun.misc.Unsafe", exception);
        }
    }

    private static Boolean readCompareModeLaunchValue() throws Exception {
        Field field = BootstrapCompareMode.class.getDeclaredField("launchValue");
        field.setAccessible(true);
        return (Boolean) field.get(null);
    }

    private static void writeCompareModeLaunchValue(Boolean value) throws Exception {
        Field field = BootstrapCompareMode.class.getDeclaredField("launchValue");
        field.setAccessible(true);
        field.set(null, value);
    }

    private static ClassNode readClassNode(String internalName) throws Exception {
        String resource = internalName + ".class";
        try (InputStream in = SelectorPredicateCacheTest.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing class resource " + resource);
            }
            ClassReader reader = new ClassReader(in);
            ClassNode node = new ClassNode();
            reader.accept(node, ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static final class AlwaysEqualStateDefinition extends StateDefinition<Block, BlockState> {
        AlwaysEqualStateDefinition(Block block) {
            super(owner -> null, block, BlockState::new, Map.of());
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof StateDefinition<?, ?>;
        }

        @Override
        public int hashCode() {
            return 42;
        }
    }

    private static final class WovenSelectorHarness {
        private final Constructor<?> selectorCtor;
        private final Constructor<?> subclassCtor;
        private final Method getPredicateMethod;
        private final Field cacheField;

        private WovenSelectorHarness(
                Constructor<?> selectorCtor,
                Constructor<?> subclassCtor,
                Method getPredicateMethod,
                Field cacheField
        ) {
            this.selectorCtor = selectorCtor;
            this.subclassCtor = subclassCtor;
            this.getPredicateMethod = getPredicateMethod;
            this.cacheField = cacheField;
        }

        static WovenSelectorHarness create() throws Exception {
            byte[] wovenSelectorBytes = weaveSelector();
            byte[] subclassBytes = generateSelectorSubclass();
            ClassLoader parent = SelectorPredicateCacheTest.class.getClassLoader();
            ClassLoader isolated = new ClassLoader(parent) {
                @Override
                protected Class<?> loadClass(String name, boolean resolve)
                        throws ClassNotFoundException {
                    if (name.equals(Selector.class.getName())) {
                        Class<?> existing = findLoadedClass(name);
                        if (existing == null) {
                            existing = defineClass(name, wovenSelectorBytes, 0, wovenSelectorBytes.length);
                        }
                        if (resolve) {
                            resolveClass(existing);
                        }
                        return existing;
                    }
                    if (name.equals(SELECTOR_SUB_INTERNAL.replace('/', '.'))) {
                        Class<?> existing = findLoadedClass(name);
                        if (existing == null) {
                            existing = defineClass(name, subclassBytes, 0, subclassBytes.length);
                        }
                        if (resolve) {
                            resolveClass(existing);
                        }
                        return existing;
                    }
                    return super.loadClass(name, resolve);
                }
            };

            Class<?> wovenSelector = isolated.loadClass(Selector.class.getName());
            Class<?> subSelector = isolated.loadClass(SELECTOR_SUB_INTERNAL.replace('/', '.'));
            Constructor<?> selectorCtor = wovenSelector.getConstructor(Condition.class, MultiVariant.class);
            Constructor<?> subclassCtor = subSelector.getConstructor(Condition.class, MultiVariant.class);
            Method getPredicate = wovenSelector.getMethod("getPredicate", StateDefinition.class);
            Field cacheField = wovenSelector.getDeclaredField(CACHE_FIELD);
            cacheField.setAccessible(true);
            return new WovenSelectorHarness(selectorCtor, subclassCtor, getPredicate, cacheField);
        }

        Object newSelector(Condition condition, MultiVariant variant) throws Exception {
            return selectorCtor.newInstance(condition, variant);
        }

        Object newSubclassSelector(Condition condition, MultiVariant variant) throws Exception {
            return subclassCtor.newInstance(condition, variant);
        }

        @SuppressWarnings("unchecked")
        Predicate<BlockState> getPredicate(Object selector, StateDefinition<Block, BlockState> definition)
                throws Exception {
            try {
                return (Predicate<BlockState>) getPredicateMethod.invoke(selector, definition);
            } catch (InvocationTargetException wrapped) {
                Throwable cause = wrapped.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw wrapped;
            }
        }

        Object readCacheField(Object selector) throws Exception {
            return cacheField.get(selector);
        }

        private static byte[] weaveSelector() throws Exception {
            ClassNode target = readClassNode(SELECTOR_INTERNAL);
            ClassNode mixin = readClassNode(MIXIN_INTERNAL);

            FieldNode uniqueField = mixin.fields.stream()
                    .filter(f -> CACHE_FIELD.equals(f.name))
                    .findFirst()
                    .orElseThrow();
            target.fields.add(new FieldNode(
                    uniqueField.access,
                    uniqueField.name,
                    uniqueField.desc,
                    uniqueField.signature,
                    uniqueField.value
            ));

            for (MethodNode m : mixin.methods) {
                if (HEAD_HANDLER.equals(m.name) || RETURN_HANDLER.equals(m.name)) {
                    remapMixinOwner(m);
                    target.methods.add(m);
                }
            }

            MethodNode getPredicate = target.methods.stream()
                    .filter(m -> "getPredicate".equals(m.name) && GET_PREDICATE_DESC.equals(m.desc))
                    .findFirst()
                    .orElseThrow();

            injectHeadAndReturn(getPredicate);

            ClassLoader parent = SelectorPredicateCacheTest.class.getClassLoader();
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
                @Override
                protected String getCommonSuperClass(String type1, String type2) {
                    if (type1.equals(type2)) {
                        return type1;
                    }
                    if (type1.equals(SELECTOR_INTERNAL)
                            || type2.equals(SELECTOR_INTERNAL)
                            || type1.equals(SELECTOR_SUB_INTERNAL)
                            || type2.equals(SELECTOR_SUB_INTERNAL)) {
                        return "java/lang/Object";
                    }
                    try {
                        Class<?> c1 = Class.forName(type1.replace('/', '.'), false, parent);
                        Class<?> c2 = Class.forName(type2.replace('/', '.'), false, parent);
                        if (c1.isAssignableFrom(c2)) {
                            return type1;
                        }
                        if (c2.isAssignableFrom(c1)) {
                            return type2;
                        }
                        if (c1.isInterface() || c2.isInterface()) {
                            return "java/lang/Object";
                        }
                        do {
                            c1 = c1.getSuperclass();
                        } while (!c1.isAssignableFrom(c2));
                        return c1.getName().replace('.', '/');
                    } catch (ClassNotFoundException | LinkageError ignored) {
                        return "java/lang/Object";
                    }
                }
            };
            target.accept(writer);
            return writer.toByteArray();
        }

        private static void remapMixinOwner(MethodNode method) {
            Iterator<AbstractInsnNode> it = method.instructions.iterator();
            while (it.hasNext()) {
                AbstractInsnNode insn = it.next();
                if (insn instanceof FrameNode) {
                    it.remove();
                } else if (insn instanceof FieldInsnNode field && MIXIN_INTERNAL.equals(field.owner)) {
                    field.owner = SELECTOR_INTERNAL;
                } else if (insn instanceof MethodInsnNode call && MIXIN_INTERNAL.equals(call.owner)) {
                    call.owner = SELECTOR_INTERNAL;
                } else if (insn instanceof TypeInsnNode type && MIXIN_INTERNAL.equals(type.desc)) {
                    type.desc = SELECTOR_INTERNAL;
                }
            }
        }

        private static void injectHeadAndReturn(MethodNode method) {
            List<AbstractInsnNode> returns = new ArrayList<>();
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() == Opcodes.ARETURN) {
                    returns.add(insn);
                }
            }

            InsnList head = new InsnList();
            LabelNode continueLabel = new LabelNode();
            head.add(new TypeInsnNode(Opcodes.NEW, CALLBACK_INTERNAL));
            head.add(new InsnNode(Opcodes.DUP));
            head.add(new LdcInsnNode("getPredicate"));
            head.add(new InsnNode(Opcodes.ICONST_1));
            head.add(new MethodInsnNode(
                    Opcodes.INVOKESPECIAL, CALLBACK_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
            head.add(new VarInsnNode(Opcodes.ASTORE, 2));
            head.add(new VarInsnNode(Opcodes.ALOAD, 0));
            head.add(new VarInsnNode(Opcodes.ALOAD, 1));
            head.add(new VarInsnNode(Opcodes.ALOAD, 2));
            head.add(new MethodInsnNode(
                    Opcodes.INVOKEVIRTUAL, SELECTOR_INTERNAL, HEAD_HANDLER, HANDLER_DESC, false));
            head.add(new VarInsnNode(Opcodes.ALOAD, 2));
            head.add(new MethodInsnNode(
                    Opcodes.INVOKEVIRTUAL, CALLBACK_INTERNAL, "isCancelled", "()Z", false));
            head.add(new JumpInsnNode(Opcodes.IFEQ, continueLabel));
            head.add(new VarInsnNode(Opcodes.ALOAD, 2));
            head.add(new MethodInsnNode(
                    Opcodes.INVOKEVIRTUAL, CALLBACK_INTERNAL, "getReturnValue", "()Ljava/lang/Object;", false));
            head.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/util/function/Predicate"));
            head.add(new InsnNode(Opcodes.ARETURN));
            head.add(continueLabel);
            method.instructions.insert(head);

            for (AbstractInsnNode ret : returns) {
                InsnList tail = new InsnList();
                LabelNode returnOriginal = new LabelNode();
                tail.add(new VarInsnNode(Opcodes.ASTORE, 3));
                tail.add(new TypeInsnNode(Opcodes.NEW, CALLBACK_INTERNAL));
                tail.add(new InsnNode(Opcodes.DUP));
                tail.add(new LdcInsnNode("getPredicate"));
                tail.add(new InsnNode(Opcodes.ICONST_1));
                tail.add(new VarInsnNode(Opcodes.ALOAD, 3));
                tail.add(new MethodInsnNode(
                        Opcodes.INVOKESPECIAL,
                        CALLBACK_INTERNAL,
                        "<init>",
                        "(Ljava/lang/String;ZLjava/lang/Object;)V",
                        false));
                tail.add(new VarInsnNode(Opcodes.ASTORE, 2));
                tail.add(new VarInsnNode(Opcodes.ALOAD, 0));
                tail.add(new VarInsnNode(Opcodes.ALOAD, 1));
                tail.add(new VarInsnNode(Opcodes.ALOAD, 2));
                tail.add(new MethodInsnNode(
                        Opcodes.INVOKEVIRTUAL, SELECTOR_INTERNAL, RETURN_HANDLER, HANDLER_DESC, false));
                tail.add(new VarInsnNode(Opcodes.ALOAD, 2));
                tail.add(new MethodInsnNode(
                        Opcodes.INVOKEVIRTUAL, CALLBACK_INTERNAL, "isCancelled", "()Z", false));
                tail.add(new JumpInsnNode(Opcodes.IFEQ, returnOriginal));
                tail.add(new VarInsnNode(Opcodes.ALOAD, 2));
                tail.add(new MethodInsnNode(
                        Opcodes.INVOKEVIRTUAL, CALLBACK_INTERNAL, "getReturnValue", "()Ljava/lang/Object;", false));
                tail.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/util/function/Predicate"));
                tail.add(new InsnNode(Opcodes.ARETURN));
                tail.add(returnOriginal);
                tail.add(new VarInsnNode(Opcodes.ALOAD, 3));
                method.instructions.insertBefore(ret, tail);
            }
        }

        private static byte[] generateSelectorSubclass() {
            ClassWriter cw = new ClassWriter(0);
            cw.visit(
                    Opcodes.V17,
                    Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                    SELECTOR_SUB_INTERNAL,
                    null,
                    SELECTOR_INTERNAL,
                    null
            );
            var mv = cw.visitMethod(
                    Opcodes.ACC_PUBLIC,
                    "<init>",
                    "(Lnet/minecraft/client/renderer/block/model/multipart/Condition;"
                            + "Lnet/minecraft/client/renderer/block/model/MultiVariant;)V",
                    null,
                    null
            );
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitMethodInsn(
                    Opcodes.INVOKESPECIAL,
                    SELECTOR_INTERNAL,
                    "<init>",
                    "(Lnet/minecraft/client/renderer/block/model/multipart/Condition;"
                            + "Lnet/minecraft/client/renderer/block/model/MultiVariant;)V",
                    false
            );
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(3, 3);
            mv.visitEnd();
            cw.visitEnd();
            return cw.toByteArray();
        }
    }
}
