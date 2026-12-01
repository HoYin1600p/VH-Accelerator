package dev.hoyin1600p.vhaccelerator.mixin.security;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.hoyin1600p.vhaccelerator.security.CrashHardeningGuards;
import dev.hoyin1600p.vhaccelerator.security.CrashHardeningMetrics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds Minecraft 1.20.2+'s 512-level nesting depth limit to 1.18.2's {@link TagParser}
 * so deeply nested SNBT payloads fail cleanly with {@link CommandSyntaxException}
 * instead of throwing {@link StackOverflowError}.
 */
@Mixin(TagParser.class)
public abstract class TagParserDepthLimitMixin {
    @Shadow
    @Final
    private StringReader reader;

    @Unique
    private int vha$snbtDepth;

    @Inject(method = "readStruct", at = @At("HEAD"))
    private void vha$enterStructDepth(CallbackInfoReturnable<CompoundTag> cir) throws CommandSyntaxException {
        CrashHardeningMetrics.markTagParserActive();
        if (this.vha$snbtDepth >= CrashHardeningGuards.MAX_SNBT_DEPTH) {
            throw CrashHardeningGuards.snbtDepthExceeded(this.reader);
        }
        this.vha$snbtDepth++;
    }

    @Inject(method = "readStruct", at = @At("RETURN"))
    private void vha$exitStructDepth(CallbackInfoReturnable<CompoundTag> cir) {
        if (this.vha$snbtDepth > 0) {
            this.vha$snbtDepth--;
        }
    }

    @Inject(method = "readListTag", at = @At("HEAD"))
    private void vha$enterListDepth(CallbackInfoReturnable<Tag> cir) throws CommandSyntaxException {
        CrashHardeningMetrics.markTagParserActive();
        if (this.vha$snbtDepth >= CrashHardeningGuards.MAX_SNBT_DEPTH) {
            throw CrashHardeningGuards.snbtDepthExceeded(this.reader);
        }
        this.vha$snbtDepth++;
    }

    @Inject(method = "readListTag", at = @At("RETURN"))
    private void vha$exitListDepth(CallbackInfoReturnable<Tag> cir) {
        if (this.vha$snbtDepth > 0) {
            this.vha$snbtDepth--;
        }
    }
}
