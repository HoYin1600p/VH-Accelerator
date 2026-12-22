package dev.hoyin1600p.vhaccelerator.alloc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.Test;

final class CachedEnumValuesTest {
    @Test
    void matchesBootstrapFreeEnumsWithoutTouchingBlockOrTagRegistries() {
        assertArrayEquals(Direction.values(), CachedEnumValues.directions());
        assertSame(CachedEnumValues.directions(), CachedEnumValues.directions());
        assertArrayEquals(Direction.Axis.values(), CachedEnumValues.axes());
        assertSame(CachedEnumValues.axes(), CachedEnumValues.axes());
        assertArrayEquals(EquipmentSlot.values(), CachedEnumValues.equipmentSlots());
        assertSame(CachedEnumValues.equipmentSlots(), CachedEnumValues.equipmentSlots());
        assertArrayEquals(InteractionHand.values(), CachedEnumValues.interactionHands());
        assertSame(CachedEnumValues.interactionHands(), CachedEnumValues.interactionHands());
    }
}
