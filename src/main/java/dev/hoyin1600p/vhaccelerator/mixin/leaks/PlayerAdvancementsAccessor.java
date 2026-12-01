package dev.hoyin1600p.vhaccelerator.mixin.leaks;

import javax.annotation.Nullable;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Accessor allowing {@code FakePlayerAdvancementsCleanup} to inspect and detach the bound player. */
@Mixin(PlayerAdvancements.class)
public interface PlayerAdvancementsAccessor {
    @Accessor("player")
    @Nullable
    ServerPlayer vhaccelerator$getPlayer();

    @Accessor("player")
    void vhaccelerator$setPlayer(@Nullable ServerPlayer player);
}
