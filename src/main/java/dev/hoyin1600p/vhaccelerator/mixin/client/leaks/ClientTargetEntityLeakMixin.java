package dev.hoyin1600p.vhaccelerator.mixin.client.leaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.leaks.CoreLeakFixMetrics;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears {@link Minecraft#crosshairPickEntity} and {@link Minecraft#hitResult}
 * when leaving a world. Neither vanilla 1.18.2 nor ModernFix 5.18 clears these
 * fields in {@code clearLevel}, allowing the last targeted entity to pin the
 * closed {@code ClientLevel} until another world is joined.
 */
@Mixin(Minecraft.class)
public abstract class ClientTargetEntityLeakMixin {
    @Shadow
    @Nullable
    public Entity crosshairPickEntity;

    @Shadow
    @Nullable
    public HitResult hitResult;

    @Inject(method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V", at = @At("TAIL"))
    private void vhaccelerator$clearTargetEntityReferences(Screen progressScreen, CallbackInfo callback) {
        if (this.crosshairPickEntity != null || this.hitResult != null) {
            this.crosshairPickEntity = null;
            this.hitResult = null;
            CoreLeakFixMetrics.recordClientTargetCleared();
        }
        CoreLeakFixMetrics.logSummary(VHAccelerator.LOGGER, "client_clear_level");
    }
}
