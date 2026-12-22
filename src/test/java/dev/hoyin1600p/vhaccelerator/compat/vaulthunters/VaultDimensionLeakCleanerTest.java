package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VaultDimensionLeakCleanerTest {
    static final class FakeHelper {
        private static final Map<String, List<String>> ENTRIES = new HashMap<>();
        private static final Map<String, String> CLOCKS = new HashMap<>();
        @SuppressWarnings("unused")
        private static final String NOT_A_MAP = "x";
    }

    private static final String FAKE = FakeHelper.class.getName();

    @BeforeEach
    void fill() {
        FakeHelper.ENTRIES.clear();
        FakeHelper.CLOCKS.clear();
        FakeHelper.ENTRIES.put("vault", List.of("effect"));
        FakeHelper.ENTRIES.put("overworld", List.of("effect"));
        FakeHelper.CLOCKS.put("vault", "clock");
    }

    private static List<Field> fakeFields() {
        return VaultDimensionLeakCleaner.resolve(new String[][] {
                {FAKE, "ENTRIES"},
                {FAKE, "CLOCKS"},
                {FAKE, "NOT_A_MAP"},
                {FAKE, "missing"},
                {"example.missing.Helper", "ENTRIES"},
        }, VaultDimensionLeakCleanerTest.class.getClassLoader());
    }

    @Test
    void resolveSkipsMissingAndReshapedTargets() {
        assertEquals(2, fakeFields().size());
    }

    @Test
    void removeDimensionOnlyDropsTheUnloadedKey() {
        assertEquals(2, VaultDimensionLeakCleaner.removeDimension(fakeFields(), "vault"));
        assertEquals(Map.of("overworld", List.of("effect")), FakeHelper.ENTRIES);
        assertTrue(FakeHelper.CLOCKS.isEmpty());
        assertEquals(0, VaultDimensionLeakCleaner.removeDimension(fakeFields(), "vault"));
    }

    @Test
    void clearAllEmptiesEveryMap() {
        assertEquals(2, VaultDimensionLeakCleaner.clearAll(fakeFields()));
        assertTrue(FakeHelper.ENTRIES.isEmpty());
        assertTrue(FakeHelper.CLOCKS.isEmpty());
        assertEquals(0, VaultDimensionLeakCleaner.clearAll(fakeFields()));
    }
}
