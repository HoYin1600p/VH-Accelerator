package dev.hoyin1600p.vhaccelerator.mixin.tick;

import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import java.util.Collection;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.sensing.SensorType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches the immutable empty {@link Brain.Provider} singleton returned for the vast
 * majority of living entities that declare no brain memories or sensors, avoiding
 * repeated {@code MapCodec} and {@code Brain.Provider} allocations on every mob spawn.
 */
@Mixin(Brain.class)
public abstract class BrainEmptyProviderCacheMixin {
    @Unique
    private static volatile Brain.Provider<?> vha$emptyProvider;

    @SuppressWarnings("unchecked")
    @Inject(method = "provider", at = @At("HEAD"), cancellable = true)
    private static <E extends LivingEntity> void vha$reuseEmptyProvider(
            Collection<? extends MemoryModuleType<?>> memoryTypes,
            Collection<? extends SensorType<? extends Sensor<? super E>>> sensorTypes,
            CallbackInfoReturnable<Brain.Provider<E>> cir
    ) {
        if (memoryTypes.isEmpty() && sensorTypes.isEmpty()) {
            Brain.Provider<?> cached = vha$emptyProvider;
            if (cached != null) {
                ServerTickMetrics.recordEmptyBrainProviderReused();
                cir.setReturnValue((Brain.Provider<E>) cached);
            }
        }
    }

    @Inject(method = "provider", at = @At("RETURN"))
    private static <E extends LivingEntity> void vha$captureEmptyProvider(
            Collection<? extends MemoryModuleType<?>> memoryTypes,
            Collection<? extends SensorType<? extends Sensor<? super E>>> sensorTypes,
            CallbackInfoReturnable<Brain.Provider<E>> cir
    ) {
        if (vha$emptyProvider == null && memoryTypes.isEmpty() && sensorTypes.isEmpty()) {
            vha$emptyProvider = cir.getReturnValue();
        }
    }
}
