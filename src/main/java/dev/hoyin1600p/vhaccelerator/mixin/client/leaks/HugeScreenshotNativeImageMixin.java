package dev.hoyin1600p.vhaccelerator.mixin.client.leaks;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.File;
import java.io.IOException;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Frees a screenshot's off-heap {@link NativeImage} when reading back or saving it fails.
 * {@link NativeImage#close} is idempotent, so a later vanilla close stays safe.
 */
@Mixin(Screenshot.class)
public abstract class HugeScreenshotNativeImageMixin {
    @Redirect(
            method = "takeScreenshot",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/NativeImage;downloadTexture(IZ)V"
            ),
            require = 0
    )
    private static void vhaccelerator$closeImageOnFailedReadback(NativeImage image, int level, boolean opaque) {
        boolean completed = false;
        try {
            image.downloadTexture(level, opaque);
            completed = true;
        } finally {
            if (!completed) {
                image.close();
            }
        }
    }

    @Redirect(
            method = "lambda$_grab$2",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/NativeImage;writeToFile(Ljava/io/File;)V"
            ),
            require = 0
    )
    private static void vhaccelerator$closeImageOnFailedSave(NativeImage image, File file) throws IOException {
        boolean completed = false;
        try {
            image.writeToFile(file);
            completed = true;
        } finally {
            if (!completed) {
                image.close();
            }
        }
    }
}
