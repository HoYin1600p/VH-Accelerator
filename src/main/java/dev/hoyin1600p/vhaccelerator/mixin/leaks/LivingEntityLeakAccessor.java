package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Accessor for releasing entity references retained by destroyed {@link LivingEntity} instances. */
@Mixin(LivingEntity.class)
public interface LivingEntityLeakAccessor {
    @Accessor("brain")
    Brain<?> vhaccelerator$getBrain();

    @Accessor("lastHurtByMob")
    @Nullable
    LivingEntity vhaccelerator$getLastHurtByMob();

    @Accessor("lastHurtByMob")
    void vhaccelerator$setLastHurtByMob(@Nullable LivingEntity mob);

    @Accessor("lastHurtByPlayer")
    @Nullable
    Player vhaccelerator$getLastHurtByPlayer();

    @Accessor("lastHurtByPlayer")
    void vhaccelerator$setLastHurtByPlayer(@Nullable Player player);
}
