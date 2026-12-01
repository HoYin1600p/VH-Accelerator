package dev.hoyin1600p.vhaccelerator.mixin.client.leaks;

import com.mojang.blaze3d.platform.TextureUtil;
import dev.hoyin1600p.vhaccelerator.leaks.CoreLeakFixMetrics;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.ReadableByteChannel;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes MC-226729: frees the native off-heap {@link ByteBuffer} allocated by
 * {@link TextureUtil#readResource} if reading from the underlying channel throws,
 * preventing native memory leaks during broken texture or resource-pack reloads.
 */
@Mixin(TextureUtil.class)
public abstract class TextureUtilBufferLeakMixin {
    @Redirect(
            method = "readResource",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/nio/channels/FileChannel;read(Ljava/nio/ByteBuffer;)I",
                    remap = false
            )
    )
    private static int vhaccelerator$readFileChannelSafely(FileChannel channel, ByteBuffer buffer)
            throws IOException {
        try {
            return channel.read(buffer);
        } catch (Throwable throwable) {
            MemoryUtil.memFree(buffer);
            CoreLeakFixMetrics.recordTextureBufferFreed();
            throw throwable;
        }
    }

    @Redirect(
            method = "readResource",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/nio/channels/ReadableByteChannel;read(Ljava/nio/ByteBuffer;)I",
                    remap = false
            )
    )
    private static int vhaccelerator$readByteChannelSafely(ReadableByteChannel channel, ByteBuffer buffer)
            throws IOException {
        try {
            return channel.read(buffer);
        } catch (Throwable throwable) {
            MemoryUtil.memFree(buffer);
            CoreLeakFixMetrics.recordTextureBufferFreed();
            throw throwable;
        }
    }
}
