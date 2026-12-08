package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.UniformSectionCounts;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Pure duck-interface mixin exposing direct block/fluid count assignment on
 * {@link LevelChunkSection} after an O(1) uniform bedrock section fill.
 */
@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionUniformCountsMixin implements UniformSectionCounts {
    @Shadow
    private short nonEmptyBlockCount;

    @Shadow
    private short tickingBlockCount;

    @Shadow
    private short tickingFluidCount;

    @Override
    @Unique
    public void vha$setUniformCounts(short nonEmptyBlockCount, short tickingBlockCount, short tickingFluidCount) {
        this.nonEmptyBlockCount = nonEmptyBlockCount;
        this.tickingBlockCount = tickingBlockCount;
        this.tickingFluidCount = tickingFluidCount;
    }
}
