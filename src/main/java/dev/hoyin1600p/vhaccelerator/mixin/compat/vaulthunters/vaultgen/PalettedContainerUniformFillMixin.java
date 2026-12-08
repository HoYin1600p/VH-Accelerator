package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.UniformSectionFiller;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Pure duck-interface mixin exposing O(1) uniform single-value fill on {@link PalettedContainer}.
 *
 * <p>Contains zero injection points so it never conflicts with Noisium, C2ME, or ModernFix,
 * and allows {@code compatibility.optimizeVaultUniformBedrockFill} to toggle live at runtime.</p>
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerUniformFillMixin<T> implements UniformSectionFiller<T> {
    @Shadow
    private volatile PalettedContainer.Data<T> data;

    @Invoker("createOrReuseData")
    protected abstract PalettedContainer.Data<T> vha$uniformCreateOrReuseData(
            @Nullable PalettedContainer.Data<T> previous,
            int bits
    );

    @Override
    @Unique
    public void vha$fillUniform(T value) {
        PalettedContainer.Data<T> uniform = this.vha$uniformCreateOrReuseData(null, 0);
        uniform.palette().idFor(value);
        this.data = uniform;
    }
}
