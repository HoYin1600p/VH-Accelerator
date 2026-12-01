package dev.hoyin1600p.vhaccelerator.mixin.lighting;

import dev.hoyin1600p.vhaccelerator.lighting.LightSectionState;
import dev.hoyin1600p.vhaccelerator.lighting.LightSectionStorageAccess;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import javax.annotation.Nullable;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightEngine;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces 1.18.2's {@code SectionTracker} graph pass in
 * {@link LayerLightSectionStorage} with Minecraft 1.20's O(27) packed
 * {@code SectionState} neighbor counter, batches queued-block eviction during
 * bulk section unloads, and ensures removed sections are published to
 * {@code visibleSectionData} so unloaded {@link DataLayer}s are released
 * immediately rather than pinned until an unrelated light edit.
 */
@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin<M extends DataLayerStorageMap<M>>
        implements LightSectionStorageAccess {
    @Shadow
    @Final
    private LightChunkGetter chunkSource;

    @Shadow
    @Final
    protected LongSet dataSectionSet;

    @Shadow
    @Final
    protected M updatingSectionData;

    @Shadow
    @Final
    protected LongSet changedSections;

    @Shadow
    @Final
    protected LongSet sectionsAffectedByLightUpdates;

    @Shadow
    @Final
    protected Long2ObjectMap<DataLayer> queuedSections;

    @Shadow
    @Final
    private LongSet toRemove;

    @Shadow
    protected volatile boolean hasToRemove;

    @Shadow
    protected abstract DataLayer createDataLayer(long sectionPos);

    @Shadow
    protected abstract void onNodeAdded(long sectionPos);

    @Unique
    private final Long2ByteOpenHashMap vhaccelerator$sectionStates =
            vhaccelerator$createSectionStates();

    @Unique
    private volatile boolean vhaccelerator$hasPendingSectionChanges;

    @Unique
    private boolean vhaccelerator$batchClearedQueue;

    @Unique
    private static Long2ByteOpenHashMap vhaccelerator$createSectionStates() {
        Long2ByteOpenHashMap map = new Long2ByteOpenHashMap();
        map.defaultReturnValue(LightSectionState.EMPTY);
        return map;
    }

    @Override
    public boolean vhaccelerator$isClientLightStorage() {
        return this.chunkSource.getLevel() instanceof Level level && level.isClientSide();
    }

    @Inject(method = "updateSectionStatus", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$updateSectionStatusPacked(
            long sectionPos,
            boolean isEmpty,
            CallbackInfo ci
    ) {
        byte prev = this.vhaccelerator$sectionStates.get(sectionPos);
        byte next = LightSectionState.withHasData(prev, !isEmpty);
        if (prev != next) {
            if (isEmpty) {
                this.dataSectionSet.remove(sectionPos);
            } else {
                this.dataSectionSet.add(sectionPos);
            }
            this.vhaccelerator$putSectionState(sectionPos, next);
            int delta = isEmpty ? -1 : 1;
            for (int dx = -1; dx <= 1; ++dx) {
                for (int dy = -1; dy <= 1; ++dy) {
                    for (int dz = -1; dz <= 1; ++dz) {
                        if (dx != 0 || dy != 0 || dz != 0) {
                            long neighbor = SectionPos.offset(sectionPos, dx, dy, dz);
                            byte neighborPrev = this.vhaccelerator$sectionStates.get(neighbor);
                            int nextCount = LightSectionState.neighborCount(neighborPrev) + delta;
                            this.vhaccelerator$putSectionState(
                                    neighbor,
                                    LightSectionState.withNeighborCount(neighborPrev, nextCount)
                            );
                        }
                    }
                }
            }
        }
        ci.cancel();
    }

    @Unique
    private void vhaccelerator$putSectionState(long sectionPos, byte state) {
        if (state != LightSectionState.EMPTY) {
            if (this.vhaccelerator$sectionStates.put(sectionPos, state)
                    == LightSectionState.EMPTY) {
                this.vhaccelerator$initializeSection(sectionPos);
            }
        } else if (this.vhaccelerator$sectionStates.remove(sectionPos)
                != LightSectionState.EMPTY) {
            this.vhaccelerator$removeSection(sectionPos);
        }
    }

    @Unique
    private void vhaccelerator$initializeSection(long sectionPos) {
        if (this.toRemove.remove(sectionPos)) {
            this.hasToRemove = !this.toRemove.isEmpty();
            return;
        }
        this.updatingSectionData.setLayer(sectionPos, this.createDataLayer(sectionPos));
        this.changedSections.add(sectionPos);
        this.onNodeAdded(sectionPos);
        int sx = SectionPos.x(sectionPos);
        int sy = SectionPos.y(sectionPos);
        int sz = SectionPos.z(sectionPos);
        for (int dz = -1; dz <= 1; ++dz) {
            for (int dx = -1; dx <= 1; ++dx) {
                for (int dy = -1; dy <= 1; ++dy) {
                    this.sectionsAffectedByLightUpdates.add(
                            SectionPos.asLong(sx + dx, sy + dy, sz + dz)
                    );
                }
            }
        }
        this.vhaccelerator$hasPendingSectionChanges = true;
    }

    @Unique
    private void vhaccelerator$removeSection(long sectionPos) {
        this.toRemove.add(sectionPos);
        this.hasToRemove = true;
        this.vhaccelerator$hasPendingSectionChanges = true;
    }

    @Inject(method = "getLevel", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$getPackedLevel(long sectionPos, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(
                LightSectionState.toLegacyLevel(this.vhaccelerator$sectionStates.get(sectionPos))
        );
    }

    @Inject(method = "queueSectionData", at = @At("HEAD"))
    private void vhaccelerator$markQueuedSectionPending(
            long sectionPos,
            @Nullable DataLayer layer,
            boolean trustEdges,
            CallbackInfo ci
    ) {
        if (layer != null) {
            this.vhaccelerator$hasPendingSectionChanges = true;
        }
    }

    @Inject(method = "hasInconsistencies", at = @At("RETURN"), cancellable = true)
    private void vhaccelerator$includePendingSectionChanges(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && this.vhaccelerator$hasPendingSectionChanges) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "markNewInconsistencies", at = @At("HEAD"))
    private void vhaccelerator$prepareBulkRemovals(
            LayerLightEngine<M, ?> engine,
            boolean doSkylight,
            boolean skipEdgeLightPropagation,
            CallbackInfo ci
    ) {
        this.vhaccelerator$batchClearedQueue = false;
        if (this.toRemove.isEmpty()) {
            return;
        }
        // Publish removals to visibleSectionData on the next swapSectionMap()
        // so unloaded DataLayers are eligible for GC immediately (MC 1.20 fix).
        this.changedSections.addAll(this.toRemove);

        int queueSize = engine.getQueueSize();
        if (queueSize > 0
                && this.toRemove.size() > 1
                && (long) queueSize <= (long) this.toRemove.size() * 4096L) {
            engine.removeIf(
                    blockPos -> this.toRemove.contains(SectionPos.blockToSection(blockPos))
            );
            this.vhaccelerator$batchClearedQueue = true;
        }
    }

    @Inject(method = "clearQueuedSectionBlocks", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$skipAlreadyBatchCleared(
            LayerLightEngine<?, ?> engine,
            long sectionPos,
            CallbackInfo ci
    ) {
        if (this.vhaccelerator$batchClearedQueue) {
            ci.cancel();
        }
    }

    @Inject(
            method = "markNewInconsistencies",
            at = @At(
                    value = "INVOKE",
                    target = "Lit/unimi/dsi/fastutil/longs/LongSet;clear()V",
                    ordinal = 0,
                    remap = false
            )
    )
    private void vhaccelerator$finishBulkRemovalBatch(
            LayerLightEngine<M, ?> engine,
            boolean doSkylight,
            boolean skipEdgeLightPropagation,
            CallbackInfo ci
    ) {
        this.vhaccelerator$batchClearedQueue = false;
    }

    @Inject(method = "markNewInconsistencies", at = @At("RETURN"))
    private void vhaccelerator$resetBatchFlagOnReturn(
            LayerLightEngine<M, ?> engine,
            boolean doSkylight,
            boolean skipEdgeLightPropagation,
            CallbackInfo ci
    ) {
        this.vhaccelerator$batchClearedQueue = false;
    }

    @Inject(method = "swapSectionMap", at = @At("TAIL"))
    private void vhaccelerator$clearPendingFlagAfterSwap(CallbackInfo ci) {
        this.vhaccelerator$hasPendingSectionChanges =
                this.hasToRemove || !this.queuedSections.isEmpty();
    }
}
