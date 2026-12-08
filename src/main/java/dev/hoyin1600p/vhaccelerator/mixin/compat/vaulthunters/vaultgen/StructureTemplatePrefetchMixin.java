package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplateOptionalBridge;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplatePrefetchAccess;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.StructureTemplateStreamingAccess;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.data.tile.TilePredicate;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Exposes a non-blocking {@link StructureTemplatePrefetchAccess#vha$prefetchAsync()} method on
 * {@link StructureTemplate} using the same {@code initializationTask} contract as
 * {@code initializeIfNot()} (lock-free CAS on stock Vault builds, lock-aware on custom builds that
 * declare {@code initializationLock}), without waiting on {@code CompletableFuture.get()}.
 *
 * <p>Automatically delegates to {@link StructureTemplateStreamingAccess} when
 * {@code compatibility.optimizeVaultStreamingNbtLoad} is also enabled, consumes any buffered
 * {@code jigsawTask} bytes when present, and falls back to vanilla {@link NbtIo#readCompressed}
 * otherwise.</p>
 */
@Mixin(value = StructureTemplate.class, remap = false)
public abstract class StructureTemplatePrefetchMixin implements StructureTemplatePrefetchAccess {
    @Shadow
    private String path;

    @Shadow
    private Map<TilePredicate, List<PartialTile>> tiles;

    @Shadow
    private AtomicReference<CompletableFuture<Void>> initializationTask;

    @Shadow
    @Final
    private static ExecutorService LAZY_LOADING_EXECUTOR;

    @Shadow
    public abstract void deserializeNBT(CompoundTag nbt);

    @Override
    @Unique
    public CompletableFuture<Void> vha$prefetchAsync() {
        CompletableFuture<Void> existing = this.initializationTask.get();
        if (existing != null) {
            return existing;
        }
        String templatePath = this.path;
        if (templatePath == null || templatePath.isEmpty() || !StructureTemplateOptionalBridge.canSafelyPrefetch()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Void> fresh = new CompletableFuture<>();
        if (StructureTemplateOptionalBridge.tryClaimInitializationTask(this, this.initializationTask, fresh)) {
            fresh.completeAsync(() -> this.vha$loadTemplateFromDisk(templatePath), LAZY_LOADING_EXECUTOR);
            return fresh;
        }
        CompletableFuture<Void> winner = this.initializationTask.get();
        return winner != null ? winner : CompletableFuture.completedFuture(null);
    }

    @Override
    @Unique
    public boolean vha$isInitializationStarted() {
        return this.initializationTask.get() != null;
    }

    @Override
    @Unique
    public List<PartialTile> vha$getLoadedJigsawTiles() {
        CompletableFuture<Void> task = this.initializationTask.get();
        if (task == null || !task.isDone() || task.isCompletedExceptionally()) {
            return Collections.emptyList();
        }
        List<PartialTile> jigsaws = this.tiles.get(Template.JIGSAWS);
        return jigsaws != null ? jigsaws : Collections.emptyList();
    }

    @Unique
    private Void vha$loadTemplateFromDisk(String templatePath) {
        byte[] buffered = StructureTemplateOptionalBridge.consumeJigsawSource(this);
        if (buffered != null) {
            if (this instanceof StructureTemplateStreamingAccess streaming) {
                try {
                    if (streaming.vha$loadStreamingFromBytes(templatePath, buffered)) {
                        return null;
                    }
                } catch (IOException ignored) {
                    VaultGenDiagnostics.recordStreamingLoadFallback(templatePath);
                }
            }
            try (ByteArrayInputStream bais = new ByteArrayInputStream(buffered)) {
                this.deserializeNBT(NbtIo.readCompressed(bais));
                return null;
            } catch (IOException e) {
                throw new RuntimeException("Error loading structure template: " + templatePath, e);
            }
        }
        if (this instanceof StructureTemplateStreamingAccess streaming) {
            try {
                if (streaming.vha$loadStreamingFromDisk(templatePath)) {
                    return null;
                }
            } catch (IOException ignored) {
                VaultGenDiagnostics.recordStreamingLoadFallback(templatePath);
            }
        }
        try (FileInputStream fis = new FileInputStream(templatePath)) {
            this.deserializeNBT(NbtIo.readCompressed(fis));
            return null;
        } catch (IOException e) {
            throw new RuntimeException("Error loading structure template: " + templatePath, e);
        }
    }
}
