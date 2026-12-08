package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplateOptionalBridge;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplateStreamingAccess;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplateStreamingLoader;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics;
import iskallia.vault.core.world.data.entity.EntityPredicate;
import iskallia.vault.core.world.data.entity.PartialEntity;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.data.tile.TilePredicate;
import iskallia.vault.core.world.template.StructureTemplate;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces disk-backed {@link StructureTemplate} NBT loading with a streaming binary GZIP/NBT
 * decoder that avoids building per-block {@code CompoundTag} / {@code ListTag} trees.
 *
 * <p>Targets the public {@code initializeIfNot()} method (no synthetic lambda dependency) and
 * stays independent of both {@link StructureTemplateLazyLoadMixin} and
 * {@link StructureTemplatePrefetchMixin} so {@code compatibility.optimizeVaultStreamingNbtLoad}
 * toggles cleanly with any combination of the other vault-gen switches disabled.</p>
 */
@Mixin(value = StructureTemplate.class, remap = false)
public abstract class StructureTemplateStreamingLoadMixin implements StructureTemplateStreamingAccess {
    @Shadow
    private Map<TilePredicate, List<PartialTile>> tiles;

    @Shadow
    private Map<EntityPredicate, List<PartialEntity>> entities;

    @Shadow
    private StructureTemplate.IdPalette palette;

    @Shadow
    private Vec3i size;

    @Shadow
    private String path;

    @Shadow
    private TilePredicate filter;

    @Shadow
    private AtomicReference<CompletableFuture<Void>> initializationTask;

    @Shadow
    @Final
    private static ExecutorService LAZY_LOADING_EXECUTOR;

    @Shadow
    public abstract void deserializeNBT(CompoundTag nbt);

    @Override
    @Unique
    public boolean vha$loadStreamingFromDisk(String templatePath) throws IOException {
        StructureTemplateStreamingLoader.LoadResult result = StructureTemplateStreamingLoader.loadFromDisk(
                templatePath,
                this.filter,
                this.tiles,
                this.entities);
        if (result == null) {
            return false;
        }
        this.palette = result.idPalette;
        this.size = result.size;
        return true;
    }

    @Inject(method = "initializeIfNot", at = @At("HEAD"), cancellable = true, remap = false)
    private void vha$initializeStreaming(CallbackInfo ci) {
        CompletableFuture<Void> task = this.initializationTask.get();
        if (task == null) {
            CompletableFuture<Void> fresh = new CompletableFuture<>();
            if (StructureTemplateOptionalBridge.tryClaimInitializationTask(this, this.initializationTask, fresh)) {
                String templatePath = this.path;
                fresh.completeAsync(() -> this.vha$loadStreamingOrFallback(templatePath), LAZY_LOADING_EXECUTOR);
                task = fresh;
            } else {
                task = this.initializationTask.get();
            }
        }
        try {
            if (task != null) {
                task.get();
            }
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
        ci.cancel();
    }

    @Override
    @Unique
    public boolean vha$loadStreamingFromBytes(String templatePath, byte[] compressedBytes) throws IOException {
        StructureTemplateStreamingLoader.LoadResult result = StructureTemplateStreamingLoader.loadFromCompressedBytes(
                compressedBytes,
                templatePath,
                this.filter,
                this.tiles,
                this.entities);
        if (result == null) {
            return false;
        }
        this.palette = result.idPalette;
        this.size = result.size;
        return true;
    }

    @Unique
    private Void vha$loadStreamingOrFallback(String templatePath) {
        byte[] buffered = StructureTemplateOptionalBridge.consumeJigsawSource(this);
        if (buffered != null) {
            try {
                if (this.vha$loadStreamingFromBytes(templatePath, buffered)) {
                    return null;
                }
            } catch (IOException ignored) {
                VaultGenDiagnostics.recordStreamingLoadFallback(templatePath);
            }
            try (ByteArrayInputStream bais = new ByteArrayInputStream(buffered)) {
                this.deserializeNBT(NbtIo.readCompressed(bais));
                return null;
            } catch (IOException e) {
                throw new RuntimeException("Error loading structure template: " + templatePath, e);
            }
        }
        try {
            if (templatePath != null && !templatePath.isEmpty() && this.vha$loadStreamingFromDisk(templatePath)) {
                return null;
            }
        } catch (IOException ignored) {
            VaultGenDiagnostics.recordStreamingLoadFallback(templatePath);
        }
        try (FileInputStream fis = new FileInputStream(templatePath)) {
            this.deserializeNBT(NbtIo.readCompressed(fis));
            return null;
        } catch (IOException e) {
            throw new RuntimeException("Error loading structure template: " + templatePath, e);
        }
    }
}
