package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.leaks.CoreLeakFixMetrics;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTickList;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears {@link EntityTickList}'s {@code passive} map right after {@link #forEach}
 * finishes iterating. When entities are added or removed mid-tick, vanilla swaps
 * {@code active} into {@code passive} and never clears {@code passive} until the
 * next mid-tick swap, pinning dead or unloaded entities (and their chunks/levels).
 */
@Mixin(EntityTickList.class)
public abstract class EntityTickListLeakMixin {
    @Shadow
    private Int2ObjectMap<Entity> passive;

    @Inject(
            method = "forEach",
            at = {
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/world/level/entity/EntityTickList;iterated:Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;",
                            opcode = Opcodes.PUTFIELD,
                            shift = At.Shift.AFTER,
                            ordinal = 1
                    ),
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/world/level/entity/EntityTickList;iterated:Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;",
                            opcode = Opcodes.PUTFIELD,
                            shift = At.Shift.AFTER,
                            ordinal = 2
                    )
            }
    )
    private void vhaccelerator$clearPassiveAfterForEach(Consumer<Entity> action, CallbackInfo callback) {
        if (!this.passive.isEmpty()) {
            int entries = this.passive.size();
            this.passive.clear();
            CoreLeakFixMetrics.recordEntityTickListCleared(entries);
            if (CoreLeakFixMetrics.claimFirstEntityTickClearLog()) {
                VHAccelerator.LOGGER.info(
                        "[VHA][CoreLeaks] EntityTickList.passive cleanup active (first clear freed {} entries)",
                        entries);
            }
        }
    }
}
