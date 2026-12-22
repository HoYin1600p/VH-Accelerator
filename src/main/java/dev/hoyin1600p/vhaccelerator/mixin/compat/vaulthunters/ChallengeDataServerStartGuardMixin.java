package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadGuard;
import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import iskallia.vault.world.data.ChallengeData;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards {@link ChallengeData#onServerStart}'s {@code Map.forEach} attach call in its own
 * preflight group so a future Vault change to {@code onServerStart} skips only this redirect
 * rather than disabling the core {@code challenge_unload} guard group.
 */
@Mixin(value = ChallengeData.class, remap = false)
public abstract class ChallengeDataServerStartGuardMixin {
    @Redirect(
            method = "onServerStart",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"
            ),
            require = 0
    )
    private static void vhaccelerator$guardServerStartAttach(
            Map<UUID, ChallengeManager> managers,
            BiConsumer<UUID, ChallengeManager> attachAction,
            ServerStartingEvent event) {
        MinecraftServer server = event != null ? event.getServer() : null;
        managers.forEach(VaultChallengeUnloadGuard.wrapServerStartAttach(server, attachAction));
    }
}
