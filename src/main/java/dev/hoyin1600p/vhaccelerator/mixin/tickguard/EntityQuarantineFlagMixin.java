package dev.hoyin1600p.vhaccelerator.mixin.tickguard;

import dev.hoyin1600p.vhaccelerator.bugfix.QuarantinedTickable;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds a per-entity quarantine flag for the opt-in ticking crash guard.
 */
@Mixin(Entity.class)
public abstract class EntityQuarantineFlagMixin implements QuarantinedTickable {
    @Unique
    private boolean vha$tickQuarantined;

    @Override
    public boolean vha$isTickQuarantined() {
        return this.vha$tickQuarantined;
    }

    @Override
    public void vha$setTickQuarantined(boolean quarantined) {
        this.vha$tickQuarantined = quarantined;
    }
}
