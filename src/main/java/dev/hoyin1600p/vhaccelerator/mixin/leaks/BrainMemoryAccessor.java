package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import java.util.Map;
import java.util.Optional;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Accessor for clearing populated {@link Brain} memory entries on entity removal (MC-260605). */
@Mixin(Brain.class)
public interface BrainMemoryAccessor {
    @Accessor("memories")
    Map<MemoryModuleType<?>, Optional<? extends ExpirableValue<?>>> vhaccelerator$getMemories();
}
