package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import iskallia.vault.core.util.IndexedValue;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.processor.ProcessorContext;
import iskallia.vault.core.world.processor.TileMapper;
import iskallia.vault.core.world.processor.tile.TileProcessor;
import iskallia.vault.core.world.processor.tile.TransformTileProcessor;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allocation-light fast dispatch for {@link TileMapper#mapBlock(PartialTile, ProcessorContext, int)}.
 *
 * <p>Avoids {@code List.of()} indirection on empty conditional slots, skips both
 * {@code findStartIndex} scans when {@code startIndex == Integer.MIN_VALUE}, and short-circuits
 * the common 0-list and single-list cases without redundant tail calls while preserving exact
 * processor ordering and block-change recursion.</p>
 */
@Mixin(value = TileMapper.class, remap = false)
public abstract class TileMapperFastMixin {
    @Shadow
    @Final
    private List<IndexedValue<TileProcessor>> universalProcessor;

    @Shadow
    private TransformTileProcessor transformProcessor;

    @Shadow
    @Final
    private List<IndexedValue<TileProcessor>>[][] conditionalProcessorsTiered;

    @Shadow
    public abstract PartialTile mapBlock(PartialTile tile, ProcessorContext context, int startIndex);

    @Shadow
    private PartialTile runUnconditional(PartialTile tile, ProcessorContext context, int startIndex, int blockIndex) {
        throw new AssertionError();
    }

    @Inject(
            method = "mapBlock(Liskallia/vault/core/world/data/tile/PartialTile;Liskallia/vault/core/world/processor/ProcessorContext;I)Liskallia/vault/core/world/data/tile/PartialTile;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void vha$mapBlockFast(
            PartialTile tile,
            ProcessorContext context,
            int startIndex,
            CallbackInfoReturnable<PartialTile> cir) {
        if (tile == null) {
            cir.setReturnValue(null);
            return;
        }

        PartialTile result = (startIndex == Integer.MIN_VALUE)
                ? this.transformProcessor.process(tile, context)
                : tile;
        if (result == null) {
            cir.setReturnValue(null);
            return;
        }

        int blockIdx = result.getState().getBlock().getRegistryIndex();
        if (blockIdx < 0) {
            cir.setReturnValue(this.runUnconditional(result, context, startIndex, blockIdx));
            return;
        }

        List<IndexedValue<TileProcessor>> conditional = null;
        int tierIdx = blockIdx >>> 8;
        List<IndexedValue<TileProcessor>>[][] tiers = this.conditionalProcessorsTiered;
        if (tierIdx < tiers.length) {
            List<IndexedValue<TileProcessor>>[] tier = tiers[tierIdx];
            if (tier != null) {
                conditional = tier[blockIdx & 255];
            }
        }

        List<IndexedValue<TileProcessor>> universal = this.universalProcessor;
        int condSize = conditional != null ? conditional.size() : 0;
        int univSize = universal.size();

        if (condSize == 0) {
            if (univSize == 0) {
                cir.setReturnValue(result);
                return;
            }
            int uIdx = (startIndex == Integer.MIN_VALUE) ? 0 : vha$findStartIndex(universal, univSize, startIndex);
            cir.setReturnValue(this.vha$runSingleList(universal, uIdx, univSize, blockIdx, result, context));
            return;
        }

        if (univSize == 0) {
            int cIdx = (startIndex == Integer.MIN_VALUE) ? 0 : vha$findStartIndex(conditional, condSize, startIndex);
            cir.setReturnValue(this.vha$runSingleList(conditional, cIdx, condSize, blockIdx, result, context));
            return;
        }

        int uIdx = (startIndex == Integer.MIN_VALUE) ? 0 : vha$findStartIndex(universal, univSize, startIndex);
        int cIdx = (startIndex == Integer.MIN_VALUE) ? 0 : vha$findStartIndex(conditional, condSize, startIndex);

        while (uIdx < univSize && cIdx < condSize) {
            IndexedValue<TileProcessor> uEntry = universal.get(uIdx);
            IndexedValue<TileProcessor> cEntry = conditional.get(cIdx);
            IndexedValue<TileProcessor> next;
            if (uEntry.index < cEntry.index) {
                next = uEntry;
                uIdx++;
            } else {
                next = cEntry;
                cIdx++;
            }

            result = next.value.process(result, context);
            if (result == null) {
                cir.setReturnValue(null);
                return;
            }
            int newBlockIdx = result.getState().getBlock().getRegistryIndex();
            if (newBlockIdx != blockIdx) {
                cir.setReturnValue(this.mapBlock(result, context, next.index));
                return;
            }
        }

        if (cIdx < condSize) {
            cir.setReturnValue(this.vha$runSingleList(conditional, cIdx, condSize, blockIdx, result, context));
            return;
        }
        if (uIdx < univSize) {
            cir.setReturnValue(this.vha$runSingleList(universal, uIdx, univSize, blockIdx, result, context));
            return;
        }
        cir.setReturnValue(result);
    }

    @Unique
    private PartialTile vha$runSingleList(
            List<IndexedValue<TileProcessor>> list,
            int start,
            int size,
            int blockIdx,
            PartialTile tile,
            ProcessorContext context) {
        PartialTile current = tile;
        for (int i = start; i < size; i++) {
            IndexedValue<TileProcessor> entry = list.get(i);
            current = entry.value.process(current, context);
            if (current == null) {
                return null;
            }
            int newBlockIdx = current.getState().getBlock().getRegistryIndex();
            if (newBlockIdx != blockIdx) {
                return this.mapBlock(current, context, entry.index);
            }
        }
        return current;
    }

    @Unique
    private static int vha$findStartIndex(List<IndexedValue<TileProcessor>> list, int size, int startIndex) {
        int i = 0;
        while (i < size && list.get(i).index < startIndex) {
            i++;
        }
        return i;
    }
}
