package dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakCleanup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes Spark 1.10.38's {@code ForgeServerSparkPlugin.disable()} leaving its
 * strong references to {@code MinecraftServer}, {@code SparkPlatform}, and
 * {@code registeredPermissions} populated after server shutdown.
 */
@Pseudo
@Mixin(targets = "me.lucko.spark.forge.plugin.ForgeServerSparkPlugin", remap = false)
public final class SparkServerPluginLeakMixin {
    @Inject(method = "disable()V", at = @At("TAIL"), remap = false, require = 0)
    private void vha$releaseServerReferences(CallbackInfo ci) {
        ModLeakCleanup.clearSparkServerPlugin(this);
    }
}
