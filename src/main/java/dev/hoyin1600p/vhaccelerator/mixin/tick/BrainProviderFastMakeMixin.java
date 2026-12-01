package dev.hoyin1600p.vhaccelerator.mixin.tick;

import com.google.common.collect.ImmutableList;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics;
import dev.hoyin1600p.vhaccelerator.tick.ServerTickSupport;
import java.util.Collection;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.sensing.SensorType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bypasses DFU {@code Codec.parse} inside {@link Brain.Provider#makeBrain(Dynamic)} when
 * the NBT tag has no non-empty {@code memories} compound (true for every newly spawned
 * living entity and every chunk-loaded mob without saved brain memories).
 */
@Mixin(Brain.Provider.class)
public abstract class BrainProviderFastMakeMixin<E extends LivingEntity> {
    @Shadow
    @Final
    private Collection<? extends MemoryModuleType<?>> memoryTypes;

    @Shadow
    @Final
    private Collection<? extends SensorType<? extends Sensor<? super E>>> sensorTypes;

    @Shadow
    @Final
    private Codec<Brain<E>> codec;

    @Inject(method = "makeBrain", at = @At("HEAD"), cancellable = true)
    private void vha$fastMakeEmptyBrain(Dynamic<?> dynamic, CallbackInfoReturnable<Brain<E>> cir) {
        if (ServerTickSupport.canBypassBrainCodecParse(dynamic)) {
            ServerTickMetrics.recordBrainCodecParseBypassed();
            cir.setReturnValue(new Brain<>(
                    this.memoryTypes,
                    this.sensorTypes,
                    ImmutableList.of(),
                    () -> this.codec
            ));
        }
    }
}
