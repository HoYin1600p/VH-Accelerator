package dev.hoyin1600p.vhaccelerator.mixin.client;

import dev.hoyin1600p.vhaccelerator.client.resource.FastLanguageReloadSupport;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LanguageSelectScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The language screen's Done button; see {@link FastLanguageReloadSupport}. */
@Mixin(LanguageSelectScreen.class)
public abstract class LanguageReloadOnlyMixin {
    @Redirect(
            method = "m_96098_(Lnet/minecraft/client/gui/components/Button;)V",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;m_91391_()Ljava/util/concurrent/CompletableFuture;",
                    remap = false
            ),
            require = 0
    )
    private CompletableFuture<Void> vhaccelerator$reloadLanguageOnly(Minecraft minecraft) {
        return FastLanguageReloadSupport.reload(minecraft);
    }
}
