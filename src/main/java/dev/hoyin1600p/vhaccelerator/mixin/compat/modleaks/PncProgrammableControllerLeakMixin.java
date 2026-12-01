package dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakCleanup;
import dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakFixMetrics;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes PneumaticCraft 3.6.4-45's {@code ProgrammableControllerBlockEntity}
 * registering itself on {@link MinecraftForge#EVENT_BUS} inside {@code <init>}
 * before its level is known (leaking every client-side and preview instance).
 * Its only {@code @SubscribeEvent} handler ({@code onSemiblockEvent}) returns
 * immediately on client levels, so registration is deferred to {@code onLoad()}
 * on server levels only and tracked for guaranteed cleanup on world unload.
 */
@Pseudo
@Mixin(
        targets = "me.desht.pneumaticcraft.common.block.entity.ProgrammableControllerBlockEntity",
        remap = false
)
public final class PncProgrammableControllerLeakMixin {
    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/eventbus/api/IEventBus;register(Ljava/lang/Object;)V"
            ),
            remap = false,
            require = 0
    )
    private void vha$skipPrematureEventBusRegister(IEventBus bus, Object listener) {
        ModLeakFixMetrics.recordPncControllerInitSkip();
    }

    @Inject(method = "onLoad()V", at = @At("TAIL"), remap = false, require = 0)
    private void vha$registerServerSideOnlyOnLoad(CallbackInfo ci) {
        if ((Object) this instanceof BlockEntity be) {
            Level level = be.getLevel();
            if (level != null && !level.isClientSide) {
                MinecraftForge.EVENT_BUS.register(this);
                ModLeakCleanup.trackPncControllerServerRegistration(be);
            }
        }
    }
}
