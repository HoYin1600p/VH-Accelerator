package dev.hoyin1600p.vhaccelerator.alloc;

import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.SupportType;

/**
 * Lazily-initialized shared {@code values()} arrays for hot paths that would
 * otherwise clone one per call. Each enum sits in its own initialization
 * holder so touching {@code Direction} never prematurely initializes
 * {@code SupportType} (which triggers {@code Block}/{@code GameData}).
 * Every caller sees the same instance: never write to these arrays.
 */
public final class CachedEnumValues {
    private CachedEnumValues() {
    }

    public static Direction[] directions() {
        return Directions.VALUES;
    }

    public static Direction.Axis[] axes() {
        return Axes.VALUES;
    }

    public static SupportType[] supportTypes() {
        return SupportTypes.VALUES;
    }

    public static EquipmentSlot[] equipmentSlots() {
        return EquipmentSlots.VALUES;
    }

    public static InteractionHand[] interactionHands() {
        return InteractionHands.VALUES;
    }

    public static DyeColor[] dyeColors() {
        return DyeColors.VALUES;
    }

    private static final class Directions {
        static final Direction[] VALUES = Direction.values();
    }

    private static final class Axes {
        static final Direction.Axis[] VALUES = Direction.Axis.values();
    }

    private static final class SupportTypes {
        static final SupportType[] VALUES = SupportType.values();
    }

    private static final class EquipmentSlots {
        static final EquipmentSlot[] VALUES = EquipmentSlot.values();
    }

    private static final class InteractionHands {
        static final InteractionHand[] VALUES = InteractionHand.values();
    }

    private static final class DyeColors {
        static final DyeColor[] VALUES = DyeColor.values();
    }
}
