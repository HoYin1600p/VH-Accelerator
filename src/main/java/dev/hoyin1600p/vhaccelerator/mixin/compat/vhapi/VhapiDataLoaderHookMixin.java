package dev.hoyin1600p.vhaccelerator.mixin.compat.vhapi;

import dev.hoyin1600p.vhaccelerator.compat.vhapi.VhapiServerLoadState;
import java.util.Map;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks VHAPI server configs as loaded in this JVM once
 * {@code VHAPIDataLoader#apply} finishes so singleplayer client sync can safely
 * skip redoing the same config processor rebuilds.
 */
@Pseudo
@Mixin(targets = "xyz.iwolfking.vhapi.api.loaders.lib.VHAPIDataLoader", remap = false)
public abstract class VhapiDataLoaderHookMixin {
    @Inject(
            method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void vhaccelerator$markServerLoaded(
            Map<?, ?> jsonData,
            ResourceManager resourceManager,
            ProfilerFiller profiler,
            CallbackInfo callback
    ) {
        VhapiServerLoadState.markServerConfigsLoaded();
    }
}
