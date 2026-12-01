package dev.hoyin1600p.vhaccelerator.mixin.lighting;

import dev.hoyin1600p.vhaccelerator.lighting.LightDataLayers;
import dev.hoyin1600p.vhaccelerator.lighting.LightSectionStorageAccess;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightEngine;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates the redundant sky-light source flood-fills in
 * {@link SkyLightSectionStorage} that cause MC-162253 chunk-border lag spikes
 * without skipping section unloads or leaking light maps:
 *
 * <ul>
 *   <li>Fixes the vanilla 1.18.2 leak where unloading a disabled column leaves
 *       its old top section in {@code sectionsWithSources}.</li>
 *   <li>When removing halo sections above an adjacent loaded chunk promotes
 *       a {@code LIGHT_ONLY} section whose {@link DataLayer} is already all
 *       sky-light 15 ({@code 0xFF}), registers it in {@code sectionsWithSources}
 *       without repeating {@code copyDataLayer}, {@code Arrays.fill}, and
 *       1,280 {@code SkyLightEngine.checkEdge} calls.</li>
 *   <li>On clients, initializes newly created above-top sky sections in active
 *       columns with full sky light ({@code 0xFF}, matching MC 1.20) and skips
 *       redundant top-face darkness teardown when the section directly above
 *       is already all {@code 0xFF}. Server worldgen keeps vanilla
 *       initialization so overhangs next to freshly generated chunks still
 *       receive horizontal sky light identically.</li>
 * </ul>
 */
@Mixin(SkyLightSectionStorage.class)
@SuppressWarnings("rawtypes")
public abstract class SkyLightSectionStorageMixin
        extends LayerLightSectionStorage {
    @Shadow
    @Final
    private LongSet sectionsWithSources;

    @Shadow
    @Final
    private LongSet sectionsToAddSourcesTo;

    @Shadow
    @Final
    private LongSet sectionsToRemoveSourcesFrom;

    @Shadow
    @Final
    private LongSet columnsWithSkySources;

    @Shadow
    protected abstract boolean lightOnInSection(long sectionPos);

    @Shadow
    protected abstract boolean isAboveData(long sectionPos);

    @Unique
    private final LongSet vhaccelerator$removedTopPromotions = new LongOpenHashSet();

    @Unique
    private boolean vhaccelerator$inOnNodeRemoved;

    protected SkyLightSectionStorageMixin() {
        super(null, null, null);
    }

    @Inject(method = "onNodeRemoved", at = @At("HEAD"))
    private void vhaccelerator$enterOnNodeRemoved(long sectionPos, CallbackInfo ci) {
        this.vhaccelerator$inOnNodeRemoved = true;
        long column = SectionPos.getZeroNode(sectionPos);
        if (!this.columnsWithSkySources.contains(column)) {
            // Vanilla 1.18.2 skips queueRemoveSource when the column was
            // disabled first, leaking sectionPos in sectionsWithSources.
            this.sectionsWithSources.remove(sectionPos);
            this.sectionsToAddSourcesTo.remove(sectionPos);
            this.vhaccelerator$removedTopPromotions.remove(sectionPos);
        }
    }

    @Inject(method = "onNodeRemoved", at = @At("RETURN"))
    private void vhaccelerator$exitOnNodeRemoved(long sectionPos, CallbackInfo ci) {
        this.vhaccelerator$inOnNodeRemoved = false;
    }

    @Inject(method = "queueAddSource", at = @At("HEAD"))
    private void vhaccelerator$trackAddSourceOrigin(long sectionPos, CallbackInfo ci) {
        if (this.vhaccelerator$inOnNodeRemoved) {
            this.vhaccelerator$removedTopPromotions.add(sectionPos);
        } else {
            this.vhaccelerator$removedTopPromotions.remove(sectionPos);
        }
    }

    @Inject(method = "queueRemoveSource", at = @At("HEAD"))
    private void vhaccelerator$untrackRemovedSource(long sectionPos, CallbackInfo ci) {
        this.vhaccelerator$removedTopPromotions.remove(sectionPos);
    }

    @Inject(method = "createDataLayer", at = @At("RETURN"), cancellable = true)
    private void vhaccelerator$initClientAboveTopLayerFullSky(
            long sectionPos,
            CallbackInfoReturnable<DataLayer> cir
    ) {
        DataLayer returned = cir.getReturnValue();
        if (returned == null || !returned.isEmpty()) {
            return;
        }
        if (!((LightSectionStorageAccess) this).vhaccelerator$isClientLightStorage()) {
            return;
        }
        if (this.queuedSections.get(sectionPos) != null) {
            return;
        }
        if (!this.lightOnInSection(sectionPos)) {
            return;
        }
        long above = SectionPos.offset(sectionPos, Direction.UP);
        if (this.isAboveData(above)) {
            cir.setReturnValue(LightDataLayers.fullLightLayer());
        }
    }

    @Inject(
            method = "markNewInconsistencies",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/lighting/LayerLightSectionStorage;"
                            + "markNewInconsistencies("
                            + "Lnet/minecraft/world/level/lighting/LayerLightEngine;ZZ)V",
                    shift = At.Shift.AFTER
            )
    )
    private void vhaccelerator$skipRedundantSkySourceWork(
            LayerLightEngine<?, ?> engine,
            boolean doSkylight,
            boolean skipEdgeLightPropagation,
            CallbackInfo ci
    ) {
        if (!doSkylight) {
            return;
        }
        boolean isClient = ((LightSectionStorageAccess) this).vhaccelerator$isClientLightStorage();
        if (!this.sectionsToAddSourcesTo.isEmpty()) {
            LongIterator it = this.sectionsToAddSourcesTo.iterator();
            while (it.hasNext()) {
                long sectionPos = it.nextLong();
                boolean promotedByUnload =
                        this.vhaccelerator$removedTopPromotions.contains(sectionPos);
                if (!promotedByUnload && !isClient) {
                    continue;
                }
                if (this.getLevel(sectionPos) == 1
                        && !this.sectionsToRemoveSourcesFrom.contains(sectionPos)) {
                    DataLayer existing = this.getDataLayer(sectionPos, true);
                    if (LightDataLayers.isAllFullLight(existing)) {
                        if (this.sectionsWithSources.add(sectionPos)) {
                            this.clearQueuedSectionBlocks(engine, sectionPos);
                        }
                        it.remove();
                    }
                }
            }
        }
        this.vhaccelerator$removedTopPromotions.clear();

        if (isClient && !this.sectionsToRemoveSourcesFrom.isEmpty()) {
            LongIterator it = this.sectionsToRemoveSourcesFrom.iterator();
            while (it.hasNext()) {
                long sectionPos = it.nextLong();
                if (this.storingLightForSection(sectionPos)) {
                    long abovePos = SectionPos.offset(sectionPos, Direction.UP);
                    DataLayer above = this.getDataLayer(abovePos, true);
                    if (LightDataLayers.isAllFullLight(above)) {
                        this.sectionsWithSources.remove(sectionPos);
                        it.remove();
                    }
                }
            }
        }
    }
}
