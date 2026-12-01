package dev.hoyin1600p.vhaccelerator.leaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.mixin.leaks.BrainMemoryAccessor;
import dev.hoyin1600p.vhaccelerator.mixin.leaks.LivingEntityLeakAccessor;
import java.util.Map;
import java.util.Optional;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

/**
 * Common-side helpers for Piece 1 vanilla memory-leak fixes (MC-260605 brain
 * memory cleanup on entity destruction and related living-entity references).
 */
public final class CoreLeakFixes {
    private CoreLeakFixes() {
    }

    /**
     * Replaces every populated memory entry in a destroyed {@link LivingEntity}'s
     * {@link Brain} with {@link Optional#empty()} while preserving all keys so
     * subsequent {@code Brain#getMemory} reads never throw {@link NullPointerException}.
     * Also clears {@code lastHurtByMob} and {@code lastHurtByPlayer}.
     */
    public static int clearLivingEntityDestroyedReferences(LivingEntity entity) {
        if (entity == null) {
            return 0;
        }
        int clearedEntries = 0;
        LivingEntityLeakAccessor accessor = (LivingEntityLeakAccessor) entity;
        Brain<?> brain = accessor.vhaccelerator$getBrain();
        if (brain != null) {
            Map<MemoryModuleType<?>, Optional<? extends ExpirableValue<?>>> memories =
                    ((BrainMemoryAccessor) brain).vhaccelerator$getMemories();
            clearedEntries += clearBrainMemoryMap(memories);
        }
        if (accessor.vhaccelerator$getLastHurtByMob() != null) {
            accessor.vhaccelerator$setLastHurtByMob(null);
            clearedEntries++;
        }
        if (accessor.vhaccelerator$getLastHurtByPlayer() != null) {
            accessor.vhaccelerator$setLastHurtByPlayer(null);
            clearedEntries++;
        }
        if (clearedEntries > 0) {
            CoreLeakFixMetrics.recordBrainMemoriesCleared(clearedEntries);
            if (CoreLeakFixMetrics.claimFirstBrainClearLog()) {
                VHAccelerator.LOGGER.info(
                        "[VHA][CoreLeaks] first destroyed-entity brain/reference cleanup active (cleared {} refs)",
                        clearedEntries);
            }
        }
        return clearedEntries;
    }

    /**
     * Pure helper extracted for unit testing: replaces present values with
     * {@link Optional#empty()} without removing any registered keys.
     */
    public static <K> int clearBrainMemoryMap(
            Map<K, Optional<? extends ExpirableValue<?>>> memories) {
        if (memories == null || memories.isEmpty()) {
            return 0;
        }
        int cleared = 0;
        for (Map.Entry<K, Optional<? extends ExpirableValue<?>>> entry : memories.entrySet()) {
            Optional<? extends ExpirableValue<?>> value = entry.getValue();
            if (value != null && value.isPresent()) {
                entry.setValue(Optional.empty());
                cleared++;
            }
        }
        return cleared;
    }
}
