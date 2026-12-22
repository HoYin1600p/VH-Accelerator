package dev.hoyin1600p.vhaccelerator.mixin.client;

import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.concurrent.SharedWorkers;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Runs each sprite's load and mipmap generation on VHA's shared workers.
 * Vanilla 1.18.2 already runs these per-sprite tasks in parallel on its
 * background executor; this only changes which pool runs them.
 */
@Mixin(TextureAtlas.class)
public abstract class SpriteMipmapParallelMixin {
    @ModifyArg(
            method = "m_174698_(ILjava/util/Queue;Ljava/util/List;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite$Info;IIII)V",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;"
                            + "Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;",
                    remap = false
            ),
            index = 1,
            require = 0
    )
    private Executor vhaccelerator$useSharedWorkers(Executor original) {
        if (!VHAcceleratorClientConfig.optimizationsEnabled()
                || SharedWorkers.budget().compute() == 0) {
            return original;
        }
        return SharedWorkers.compute();
    }
}
