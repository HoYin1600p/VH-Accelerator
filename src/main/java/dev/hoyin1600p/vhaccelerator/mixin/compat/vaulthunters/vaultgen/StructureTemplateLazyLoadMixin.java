package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.LegacySpawnerTileBridge;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplateFastLoader;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenExecutors;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.data.tile.TilePredicate;
import iskallia.vault.core.world.template.StructureTemplate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import net.minecraft.nbt.ListTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = StructureTemplate.class, remap = false)
public abstract class StructureTemplateLazyLoadMixin {
    @Shadow
    private Map<TilePredicate, List<PartialTile>> tiles;

    @Shadow
    private StructureTemplate.IdPalette palette;

    @Shadow
    private String path;

    @Shadow
    private TilePredicate filter;

    @Redirect(
            method = "<clinit>",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/Executors;newSingleThreadExecutor(Ljava/util/concurrent/ThreadFactory;)Ljava/util/concurrent/ExecutorService;"
            ),
            remap = false
    )
    private static ExecutorService vha$createLazyLoadingPool(ThreadFactory factory) {
        return VaultGenExecutors.createLazyLoadingPool(factory);
    }

    @Inject(method = "loadPalette", at = @At("HEAD"), cancellable = true, remap = false)
    private void vha$loadPaletteFast(ListTag paletteNBT, ListTag blocksNBT, CallbackInfo ci) {
        if (LegacySpawnerTileBridge.isFailClosed()) {
            return;
        }
        this.palette = new StructureTemplate.IdPalette();
        StructureTemplateFastLoader.loadPalette(
                this.palette,
                paletteNBT,
                blocksNBT,
                this.path,
                this.filter,
                this.tiles
        );
        ci.cancel();
    }
}
