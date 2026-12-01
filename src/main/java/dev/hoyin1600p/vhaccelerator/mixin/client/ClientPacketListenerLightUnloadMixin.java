package dev.hoyin1600p.vhaccelerator.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Aligns {@code ClientPacketListener.queueLightUpdate(ClientboundForgetLevelChunkPacket)}
 * with Minecraft 1.20's {@code queueLightRemoval}: disables light sources first,
 * clears any stale {@code queuedSections} entries across the chunk's full light
 * section range, and marks every section empty so light maps are freed cleanly.
 *
 * <p>Skipped when ForgetMeChunk, Debugify, Starlight, Phosphor, Radon, or
 * Alfheim is installed.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerLightUnloadMixin {
    @Shadow
    private ClientLevel level;

    @Inject(
            method = "queueLightUpdate(Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void vhaccelerator$queueCleanLightRemoval(
            ClientboundForgetLevelChunkPacket packet,
            CallbackInfo ci
    ) {
        int chunkX = packet.getX();
        int chunkZ = packet.getZ();
        this.level.queueLightUpdate(() -> {
            LevelLightEngine lightEngine = this.level.getLightEngine();
            ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
            lightEngine.enableLightSources(chunkPos, false);

            for (int y = lightEngine.getMinLightSection(); y < lightEngine.getMaxLightSection(); ++y) {
                SectionPos sectionPos = SectionPos.of(chunkPos, y);
                lightEngine.queueSectionData(LightLayer.BLOCK, sectionPos, null, true);
                lightEngine.queueSectionData(LightLayer.SKY, sectionPos, null, true);
            }

            for (int y = this.level.getMinSection(); y < this.level.getMaxSection(); ++y) {
                lightEngine.updateSectionStatus(SectionPos.of(chunkPos, y), true);
            }

            this.level.setLightReady(chunkX, chunkZ);
        });
        ci.cancel();
    }
}
