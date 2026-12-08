package dev.hoyin1600p.vhaccelerator.compat.quark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

final class QuarkModuleOrderTest {
    @BeforeEach
    void reset() {
        QuarkModuleOrderSupport.resetForTest();
    }

    @Test
    void sortsShuffledHashMapsDeterministicallyByClassNameAndPreservesMutability() {
        List<Class<?>> classes = new ArrayList<>(List.of(
                String.class,
                Integer.class,
                Double.class,
                Boolean.class,
                Long.class,
                Short.class,
                Byte.class,
                Character.class,
                Float.class,
                Object.class,
                List.class,
                Map.class,
                ArrayList.class,
                HashMap.class,
                LinkedHashMap.class
        ));
        List<String> expectedOrder = classes.stream()
                .map(Class::getName)
                .sorted()
                .toList();

        Random rng = new Random(0x5EED1234L);
        for (int trial = 0; trial < 10; trial++) {
            Collections.shuffle(classes, rng);
            Map<Class<?>, String> shuffled = new HashMap<>();
            for (Class<?> clazz : classes) {
                shuffled.put(clazz, clazz.getSimpleName());
            }

            Map<Class<?>, String> sorted = QuarkModuleOrderSupport.sortByClassName(shuffled);
            assertInstanceOf(LinkedHashMap.class, sorted);
            List<String> actualOrder = sorted.keySet().stream()
                    .map(Class::getName)
                    .toList();
            assertEquals(expectedOrder, actualOrder, "trial " + trial + " must match canonical class-name order");
            for (Class<?> clazz : classes) {
                assertEquals(clazz.getSimpleName(), sorted.get(clazz));
            }

            // Returned map must remain mutable for Quark compatibility.
            sorted.put(Number.class, "Number");
            assertEquals("Number", sorted.get(Number.class));
            sorted.remove(Number.class);
            assertEquals(classes.size(), sorted.size());
        }

        assertEquals(10L, QuarkModuleOrderSupport.sortedInvocations());
        assertEquals(classes.size(), QuarkModuleOrderSupport.lastModuleCount());
    }

    @Test
    void handlesNullEmptyNonClassAndNullKeysGracefully() {
        assertNull(QuarkModuleOrderSupport.sortByClassName(null));
        assertEquals(0L, QuarkModuleOrderSupport.sortedInvocations());

        Map<Class<?>, String> empty = QuarkModuleOrderSupport.sortByClassName(Map.of());
        assertInstanceOf(LinkedHashMap.class, empty);
        assertTrue(empty.isEmpty());
        empty.put(String.class, "mutable");
        assertEquals("mutable", empty.get(String.class));

        Map<Object, String> mixed = new HashMap<>();
        mixed.put(null, "null-key");
        mixed.put("zeta", "str-zeta");
        mixed.put("alpha", "str-alpha");
        mixed.put(String.class, "cls-string");
        mixed.put(Integer.class, "cls-integer");

        Map<Object, String> sorted = QuarkModuleOrderSupport.sortByClassName(mixed);
        assertInstanceOf(LinkedHashMap.class, sorted);
        List<Object> keys = new ArrayList<>(sorted.keySet());
        assertEquals(List.of(Integer.class, String.class, "alpha", "zeta"), keys.subList(0, 4));
        assertNull(keys.get(4));
        assertEquals("null-key", sorted.get(null));
    }

    @Test
    void preflightAcceptsExpectedQuarkLayoutAndRejectsMissingOrChangedMembers() {
        Map<String, ClassNode> valid = validQuarkFixture();
        assertEquals(List.of(), QuarkCompatLayouts.problems(valid::get));

        // Missing ModuleFinder class
        Map<String, ClassNode> noFinder = validQuarkFixture();
        noFinder.remove(QuarkCompatLayouts.MODULE_FINDER);
        assertTrue(QuarkCompatLayouts.problems(noFinder::get).stream()
                .anyMatch(p -> p.contains(QuarkCompatLayouts.MODULE_FINDER)));

        // Missing getFoundModules method
        Map<String, ClassNode> noGetFound = validQuarkFixture();
        noGetFound.get(QuarkCompatLayouts.MODULE_FINDER).methods.clear();
        assertTrue(QuarkCompatLayouts.problems(noGetFound::get).stream()
                .anyMatch(p -> p.contains("getFoundModules")));

        // Wrong descriptor on getFoundModules
        Map<String, ClassNode> wrongDesc = validQuarkFixture();
        wrongDesc.get(QuarkCompatLayouts.MODULE_FINDER).methods.get(0).desc = "()Ljava/util/List;";
        assertTrue(QuarkCompatLayouts.problems(wrongDesc::get).stream()
                .anyMatch(p -> p.contains("getFoundModules")));

        // Missing ModuleLoader class
        Map<String, ClassNode> noLoader = validQuarkFixture();
        noLoader.remove(QuarkCompatLayouts.MODULE_LOADER);
        assertTrue(QuarkCompatLayouts.problems(noLoader::get).stream()
                .anyMatch(p -> p.contains(QuarkCompatLayouts.MODULE_LOADER)));

        // Missing findModules method
        Map<String, ClassNode> noFindModules = validQuarkFixture();
        noFindModules.get(QuarkCompatLayouts.MODULE_LOADER).methods.clear();
        assertTrue(QuarkCompatLayouts.problems(noFindModules::get).stream()
                .anyMatch(p -> p.contains("findModules")));
    }

    private static Map<String, ClassNode> validQuarkFixture() {
        ClassNode finder = new ClassNode();
        finder.name = QuarkCompatLayouts.MODULE_FINDER;
        finder.superName = "java/lang/Object";
        finder.methods.add(new MethodNode(
                Opcodes.ACC_PUBLIC,
                "getFoundModules",
                "()Ljava/util/Map;",
                null,
                null
        ));

        ClassNode loader = new ClassNode();
        loader.name = QuarkCompatLayouts.MODULE_LOADER;
        loader.superName = "java/lang/Object";
        loader.methods.add(new MethodNode(
                Opcodes.ACC_PRIVATE,
                "findModules",
                "()V",
                null,
                null
        ));

        Map<String, ClassNode> map = new HashMap<>();
        map.put(finder.name, finder);
        map.put(loader.name, loader);
        return map;
    }
}
