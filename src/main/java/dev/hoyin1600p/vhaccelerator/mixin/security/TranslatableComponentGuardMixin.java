package dev.hoyin1600p.vhaccelerator.mixin.security;

import dev.hoyin1600p.vhaccelerator.security.CrashHardeningGuards;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TranslatableComponent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops MC-251042 exponential {@link TranslatableComponent} amplification bombs and
 * unbounded recursive visits while allowing normal translations to run untouched.
 */
@Mixin(TranslatableComponent.class)
public abstract class TranslatableComponentGuardMixin {
    @Shadow
    @Final
    private Object[] args;

    @Inject(method = "decomposeTemplate", at = @At("HEAD"))
    private void vha$validateTemplate(String template, Consumer<FormattedText> consumer, CallbackInfo ci) {
        CrashHardeningGuards.validateTranslatableTemplate(
                (TranslatableComponent) (Object) this,
                template,
                this.args
        );
    }

    @Redirect(
            method = "visitSelf(Lnet/minecraft/network/chat/FormattedText$StyledContentConsumer;Lnet/minecraft/network/chat/Style;)Ljava/util/Optional;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/chat/FormattedText;visit(Lnet/minecraft/network/chat/FormattedText$StyledContentConsumer;Lnet/minecraft/network/chat/Style;)Ljava/util/Optional;"
            )
    )
    private <T> Optional<T> vha$guardStyledVisit(
            FormattedText part,
            FormattedText.StyledContentConsumer<T> consumer,
            Style style
    ) {
        return CrashHardeningGuards.guardedVisitStyled(part, consumer, style);
    }

    @Redirect(
            method = "visitSelf(Lnet/minecraft/network/chat/FormattedText$ContentConsumer;)Ljava/util/Optional;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/chat/FormattedText;visit(Lnet/minecraft/network/chat/FormattedText$ContentConsumer;)Ljava/util/Optional;"
            )
    )
    private <T> Optional<T> vha$guardPlainVisit(
            FormattedText part,
            FormattedText.ContentConsumer<T> consumer
    ) {
        return CrashHardeningGuards.guardedVisitPlain(part, consumer);
    }
}
