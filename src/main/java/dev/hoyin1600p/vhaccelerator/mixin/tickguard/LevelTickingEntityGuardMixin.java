package dev.hoyin1600p.vhaccelerator.mixin.tickguard;

import dev.hoyin1600p.vhaccelerator.bugfix.TickCrashGuardSupport;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Opt-in non-destructive ticking-entity crash quarantine in {@link Level#guardEntityTick}.
 */
@Mixin(Level.class)
public abstract class LevelTickingEntityGuardMixin {
    @Redirect(
            method = "guardEntityTick",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"
            )
    )
    @SuppressWarnings("unchecked")
    private <T extends Entity> void vha$guardEntityTickAccept(Consumer<T> ticker, Object entity) {
        TickCrashGuardSupport.runGuardedEntityTick(ticker, (T) entity);
    }
}
