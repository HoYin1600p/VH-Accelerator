package dev.hoyin1600p.vhaccelerator.memory;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.junit.jupiter.api.Test;

final class LootArrayDedupTest {
    @Test
    void isOffByDefault() {
        assertFalse(LootArrayDedup.enabled());
        LootItemCondition[] conditions = new LootItemCondition[0];
        assertSame(conditions, LootArrayDedup.conditions(conditions));
        assertNotSame(conditions, LootArrayDedup.conditions(new LootItemCondition[0]));
    }

    @Test
    void sharesEmptyArraysPerType() {
        LootArrayDedup dedup = new LootArrayDedup(true, 64);
        LootItemCondition[] conditions = new LootItemCondition[0];
        LootItemFunction[] functions = new LootItemFunction[0];

        assertSame(conditions, dedup.canonicalize(conditions));
        assertSame(conditions, dedup.canonicalize(new LootItemCondition[0]));
        assertSame(functions, dedup.canonicalize(functions));
        assertSame(functions, dedup.canonicalize(new LootItemFunction[0]));
    }

    @Test
    void sharesOnlyTheSameInstancesInTheSameOrder() {
        LootArrayDedup dedup = new LootArrayDedup(true, 1);
        String first = new String("condition");
        String second = new String("condition");
        String[] original = {first, second};

        assertSame(original, dedup.canonicalize(original));
        assertSame(original, dedup.canonicalize(new String[] {first, second}));

        String[] reordered = {second, first};
        assertSame(reordered, dedup.canonicalize(reordered));
        String[] equalButDistinct = {first, first};
        assertSame(equalButDistinct, dedup.canonicalize(equalButDistinct));
    }

    @Test
    void leavesLongAndMissingArraysAlone() {
        LootArrayDedup dedup = new LootArrayDedup(true, 8);
        String[] longArray = new String[LootArrayDedup.MAX_LENGTH + 1];

        assertSame(longArray, dedup.canonicalize(longArray));
        String[] another = new String[LootArrayDedup.MAX_LENGTH + 1];
        assertSame(another, dedup.canonicalize(another));
        assertNull(dedup.canonicalize((String[]) null));
    }
}
