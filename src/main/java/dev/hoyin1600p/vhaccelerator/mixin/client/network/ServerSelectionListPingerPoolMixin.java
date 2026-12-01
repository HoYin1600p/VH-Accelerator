package dev.hoyin1600p.vhaccelerator.mixin.client.network;

import dev.hoyin1600p.vhaccelerator.client.network.FastIpPingSupport;
import java.util.concurrent.ThreadPoolExecutor;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces {@link ServerSelectionList#THREAD_POOL}'s fixed 5-thread
 * {@code ScheduledThreadPoolExecutor} with a lazily grown, idle-expiring
 * 32-worker pool so unreachable servers cannot block pinging the rest of
 * the multiplayer server list.
 */
@Mixin(ServerSelectionList.class)
public final class ServerSelectionListPingerPoolMixin {
    @Shadow
    @Final
    @Mutable
    static ThreadPoolExecutor THREAD_POOL;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void vha$upgradePingerPool(CallbackInfo ci) {
        if (!FastIpPingSupport.isEnabled()) {
            return;
        }
        ThreadPoolExecutor original = THREAD_POOL;
        if (original == null) {
            return;
        }
        THREAD_POOL = FastIpPingSupport.createScalingPingerPool(original.getThreadFactory());
        original.shutdownNow();
    }
}
