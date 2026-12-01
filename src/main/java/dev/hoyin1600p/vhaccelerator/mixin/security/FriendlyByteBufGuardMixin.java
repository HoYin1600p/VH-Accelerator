package dev.hoyin1600p.vhaccelerator.mixin.security;

import dev.hoyin1600p.vhaccelerator.security.CrashHardeningGuards;
import java.util.function.IntFunction;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards {@link FriendlyByteBuf} collection, map, and primitive-array decoders against
 * negative lengths and forged multi-gigabyte pre-allocations from truncated packets.
 */
@Mixin(FriendlyByteBuf.class)
public abstract class FriendlyByteBufGuardMixin {
    @Shadow
    public abstract int readableBytes();

    @Redirect(
            method = "readCollection",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/function/IntFunction;apply(I)Ljava/lang/Object;"
            )
    )
    private Object vha$guardCollectionCapacity(IntFunction<?> factory, int count) {
        return CrashHardeningGuards.guardContainerFactory(
                "readCollection",
                factory,
                count,
                this.readableBytes()
        );
    }

    @Redirect(
            method = "readMap(Ljava/util/function/IntFunction;Ljava/util/function/Function;Ljava/util/function/Function;)Ljava/util/Map;",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/function/IntFunction;apply(I)Ljava/lang/Object;"
            )
    )
    private Object vha$guardMapCapacity(IntFunction<?> factory, int count) {
        return CrashHardeningGuards.guardContainerFactory(
                "readMap",
                factory,
                count,
                this.readableBytes()
        );
    }

    @Redirect(
            method = "readIntIdList",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/FriendlyByteBuf;readVarInt()I",
                    ordinal = 0
            )
    )
    private int vha$guardIntIdListLength(FriendlyByteBuf self) {
        int count = self.readVarInt();
        return CrashHardeningGuards.validateMinimumByteLength(
                "readIntIdList",
                count,
                self.readableBytes(),
                1
        );
    }

    @Redirect(
            method = "readByteArray(I)[B",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/FriendlyByteBuf;readVarInt()I",
                    ordinal = 0
            )
    )
    private int vha$guardByteArrayLength(FriendlyByteBuf self) {
        int count = self.readVarInt();
        return CrashHardeningGuards.validateMinimumByteLength(
                "readByteArray",
                count,
                self.readableBytes(),
                1
        );
    }

    @Redirect(
            method = "readVarIntArray(I)[I",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/FriendlyByteBuf;readVarInt()I",
                    ordinal = 0
            )
    )
    private int vha$guardVarIntArrayLength(FriendlyByteBuf self) {
        int count = self.readVarInt();
        return CrashHardeningGuards.validateMinimumByteLength(
                "readVarIntArray",
                count,
                self.readableBytes(),
                1
        );
    }

    @Redirect(
            method = "readLongArray([JI)[J",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/FriendlyByteBuf;readVarInt()I",
                    ordinal = 0
            )
    )
    private int vha$guardLongArrayLength(FriendlyByteBuf self) {
        int count = self.readVarInt();
        return CrashHardeningGuards.validateMinimumByteLength(
                "readLongArray",
                count,
                self.readableBytes(),
                Long.BYTES
        );
    }
}
