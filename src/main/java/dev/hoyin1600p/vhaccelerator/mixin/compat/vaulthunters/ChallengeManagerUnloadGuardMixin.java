package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.ChallengeManagerZoneAccess;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadGuard;
import iskallia.vault.core.event.Event;
import iskallia.vault.core.event.common.ServerTickEvent;
import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards {@link ChallengeManager} attachment and server-tick dispatch so challenge rooms never
 * tick or call {@code setBlock}/{@code getChunk} against an unloaded, deleting, or closed
 * {@code VirtualWorld}.
 */
@Mixin(value = ChallengeManager.class, remap = false)
public abstract class ChallengeManagerUnloadGuardMixin implements ChallengeManagerZoneAccess {
    @Shadow
    protected abstract void unregisterZone(MinecraftServer server);

    @Override
    public void vhaccelerator$unregisterZone(MinecraftServer server) {
        this.unregisterZone(server);
    }

    @Inject(method = "onAttach", at = @At("HEAD"), cancellable = true, require = 0)
    private void vhaccelerator$guardAttachToInactiveWorld(ServerLevel world, CallbackInfo ci) {
        if (VaultChallengeUnloadGuard.shouldRejectAttach(world, (ChallengeManager) (Object) this)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "registerEvents",
            at = @At(
                    value = "INVOKE",
                    target = "Liskallia/vault/core/event/common/ServerTickEvent;register(Ljava/lang/Object;Ljava/util/function/Consumer;)Liskallia/vault/core/event/Event;"
            ),
            require = 0
    )
    private Event<ServerTickEvent, TickEvent.ServerTickEvent> vhaccelerator$guardServerTickDispatch(
            ServerTickEvent serverTickEvent,
            Object reference,
            Consumer<TickEvent.ServerTickEvent> listener,
            ServerLevel world) {
        Consumer<TickEvent.ServerTickEvent> guarded = VaultChallengeUnloadGuard.wrapServerTickListener(
                (ChallengeManager) (Object) this,
                world,
                listener);
        return serverTickEvent.register(reference, guarded);
    }
}
