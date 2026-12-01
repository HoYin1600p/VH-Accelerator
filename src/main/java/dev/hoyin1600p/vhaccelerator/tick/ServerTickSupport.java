package dev.hoyin1600p.vhaccelerator.tick;

import com.mojang.serialization.Dynamic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.navigation.PathNavigation;

/**
 * Shared pure helpers and immutable enum-value caches for Piece 8
 * (Curated Lithium Server Tick &amp; Allocation Suite).
 */
public final class ServerTickSupport {
    /** Immutable cached {@link Direction#values()} array for read-only iteration. */
    public static final Direction[] DIRECTIONS = Direction.values();

    /** Immutable cached {@link EquipmentSlot#values()} array for read-only iteration. */
    public static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();

    /**
     * Detects once per {@link PathNavigation} subclass whether it overrides
     * {@code shouldRecomputePath(BlockPos)} (dev name or SRG {@code m_200903_}).
     * Subclasses that override it are kept always-active while tracked so modded
     * custom invalidation logic is never bypassed.
     */
    private static final ClassValue<Boolean> OVERRIDES_SHOULD_RECOMPUTE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            Class<?> current = type;
            while (current != null && current != PathNavigation.class && current != Object.class) {
                if (declaresShouldRecompute(current)) {
                    return Boolean.TRUE;
                }
                current = current.getSuperclass();
            }
            return Boolean.FALSE;
        }
    };

    private ServerTickSupport() {
    }

    public static boolean overridesShouldRecomputePath(Class<?> navigationClass) {
        return OVERRIDES_SHOULD_RECOMPUTE.get(navigationClass);
    }

    /**
     * Returns {@code true} when {@code Brain.Provider.makeBrain(Dynamic)} is guaranteed
     * to decode zero memories and produce an identical empty-memory {@code Brain} without
     * running DFU {@code Codec.parse(dynamic)}.
     */
    public static boolean canBypassBrainCodecParse(Dynamic<?> dynamic) {
        if (dynamic == null) {
            return false;
        }
        Object raw = dynamic.getValue();
        if (!(raw instanceof CompoundTag tag)) {
            return false;
        }
        if (tag.isEmpty() || !tag.contains("memories")) {
            return true;
        }
        return tag.contains("memories", Tag.TAG_COMPOUND) && tag.getCompound("memories").isEmpty();
    }

    private static boolean declaresShouldRecompute(Class<?> cls) {
        try {
            cls.getDeclaredMethod("shouldRecomputePath", BlockPos.class);
            return true;
        } catch (NoSuchMethodException ignored) {
            // Check SRG name in obfuscated production environments.
        }
        try {
            cls.getDeclaredMethod("m_200903_", BlockPos.class);
            return true;
        } catch (NoSuchMethodException ignored) {
            return false;
        }
    }
}
