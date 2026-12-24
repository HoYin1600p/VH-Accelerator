package dev.hoyin1600p.vhaccelerator.mixin.compat.jei.v10;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.ClientWorkSession;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.AdaptiveJeiWorkScheduler;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.DeferredIngredientMutations;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.InitialJeiVisibilityFastPath;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.JeiIndexCompleteness;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.JeiRecoveryReload;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.JeiRuntimeEpoch;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.JeiSearchThreadSafety;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.ParallelJeiPrefixIndexer;
import dev.hoyin1600p.vhaccelerator.client.compat.jei.SlicedJeiTooltipIndexer;
import dev.hoyin1600p.vhaccelerator.client.profiling.PostLoginWorkTimer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.common.gui.ingredients.IListElement;
import mezz.jei.common.gui.overlay.IIngredientGridSource;
import mezz.jei.common.ingredients.IListElementInfo;
import mezz.jei.common.ingredients.IngredientFilter;
import mezz.jei.common.search.ElementPrefixParser;
import mezz.jei.common.search.ElementSearch;
import mezz.jei.common.search.IElementSearch;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PlayerHeadItem;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI 10 counterpart to the JEI 9 isolated search-index implementation.
 */
@Pseudo
@Mixin(value = IngredientFilter.class, remap = false)
public abstract class IngredientFilterMixin implements DeferredIngredientMutations {
    @Shadow
    @Final
    @Mutable
    private IElementSearch elementSearch;

    @Shadow
    @Final
    private ElementPrefixParser elementPrefixParser;

    @Shadow
    @Final
    private List<IIngredientGridSource.SourceListChangedListener> listeners;

    @Shadow
    @Final
    private IIngredientVisibility ingredientVisibility;

    @Shadow
    public abstract void invalidateCache();

    @Unique
    private final Object vhaccelerator$indexLock = new Object();
    @Unique
    private boolean vhaccelerator$constructing = true;
    @Unique
    private volatile boolean vhaccelerator$indexing;
    @Unique
    private List<IListElementInfo<?>> vhaccelerator$initialIngredients;
    @Unique
    private List<IListElementInfo<?>> vhaccelerator$runtimeAdditions;
    @Unique
    private List<Runnable> vhaccelerator$deferredMutations;
    @Unique
    private boolean vhaccelerator$visibilityStateChecked;
    @Unique
    private boolean vhaccelerator$initialItemsVisible;
    @Unique
    private int vhaccelerator$skippedVisibilityChecks;
    @Unique
    private boolean vhaccelerator$loggedVaultTooltipGuard;
    @Unique
    private boolean vhaccelerator$tooltipStageChecked;
    @Unique
    private SlicedJeiTooltipIndexer.Stage<IListElementInfo<?>> vhaccelerator$tooltipStage;

    @Override
    public boolean vhaccelerator$deferIngredientMutation(Runnable mutation) {
        synchronized (vhaccelerator$indexLock) {
            if (!vhaccelerator$indexing) {
                return false;
            }
            vhaccelerator$deferredMutations.add(mutation);
            return true;
        }
    }

    @Redirect(
            method = "addIngredient",
            at = @At(
                    value = "INVOKE",
                    target = "Lmezz/jei/common/search/IElementSearch;add(Lmezz/jei/common/ingredients/IListElementInfo;)V"
            )
    )
    private void vhaccelerator$journalSearchAddition(
            IElementSearch ignoredReceiver,
            IListElementInfo<?> info
    ) {
        if (vhaccelerator$constructing
                && vhaccelerator$optimizationsEnabled()
                && VHAcceleratorClientConfig.VALUES.asyncJeiSearchIndex.get()
                && ignoredReceiver instanceof ElementSearch) {
            if (!JeiSearchThreadSafety.offThreadSearchAllowed()) {
                if (!vhaccelerator$loggedVaultTooltipGuard) {
                    vhaccelerator$loggedVaultTooltipGuard = true;
                    VHAccelerator.LOGGER.info(
                            "Keeping JEI 10 search indexing on the render thread because "
                                    + "Vault Hunters (the_vault) tooltips require the render thread"
                    );
                }
                if (!vhaccelerator$tooltipStageChecked) {
                    vhaccelerator$tooltipStageChecked = true;
                    vhaccelerator$tooltipStage =
                            SlicedJeiTooltipIndexer.stage(elementSearch);
                }
                if (vhaccelerator$tooltipStage != null
                        && vhaccelerator$tooltipStage.add(info)) {
                    return;
                }
            } else {
                if (vhaccelerator$initialIngredients == null) {
                    vhaccelerator$initialIngredients = new ArrayList<>();
                }
                vhaccelerator$initialIngredients.add(info);
                return;
            }
        }

        synchronized (vhaccelerator$indexLock) {
            elementSearch.add(info);
            if (vhaccelerator$indexing) {
                vhaccelerator$runtimeAdditions.add(info);
            }
        }
    }

    @Redirect(
            method = "addIngredient",
            at = @At(
                    value = "INVOKE",
                    target = "Lmezz/jei/common/ingredients/IngredientFilter;updateHiddenState(Lmezz/jei/common/gui/ingredients/IListElement;)Z"
            )
    )
    private boolean vhaccelerator$skipRedundantInitialVisibility(
            IngredientFilter instance,
            IListElement<?> element
    ) {
        if (vhaccelerator$constructing
                && vhaccelerator$optimizationsEnabled()
                && VHAcceleratorClientConfig.VALUES
                        .optimizeJeiIngredientFilterConstruction
                        .get()
                && element.getTypedIngredient().getIngredient()
                        instanceof ItemStack
                && vhaccelerator$initialItemsAreVisible()) {
            vhaccelerator$skippedVisibilityChecks++;
            return false;
        }
        return instance.updateHiddenState(element);
    }

    @Redirect(
            method = "addIngredient",
            at = @At(
                    value = "INVOKE",
                    target = "Lmezz/jei/common/ingredients/IngredientFilter;invalidateCache()V"
            )
    )
    private void vhaccelerator$batchInitialInvalidation(
            IngredientFilter instance
    ) {
        if (vhaccelerator$constructing
                && vhaccelerator$optimizationsEnabled()
                && VHAcceleratorClientConfig.VALUES
                        .optimizeJeiIngredientFilterConstruction
                        .get()) {
            return;
        }
        instance.invalidateCache();
    }

    @Unique
    private boolean vhaccelerator$initialItemsAreVisible() {
        if (!vhaccelerator$visibilityStateChecked) {
            vhaccelerator$visibilityStateChecked = true;
            vhaccelerator$initialItemsVisible =
                    ingredientVisibility
                            instanceof InitialJeiVisibilityFastPath fastPath
                            && fastPath.vhaccelerator$hasNoHiddenIngredients();
        }
        return vhaccelerator$initialItemsVisible;
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void vhaccelerator$startIsolatedIndexBuild(CallbackInfo ci) {
        if (vhaccelerator$optimizationsEnabled()
                && VHAcceleratorClientConfig.VALUES
                        .optimizeJeiIngredientFilterConstruction
                        .get()) {
            invalidateCache();
            if (vhaccelerator$skippedVisibilityChecks > 0) {
                VHAccelerator.LOGGER.info(
                        "Skipped {} redundant JEI 10 initial item-visibility "
                                + "UID checks and batched filter invalidation",
                        vhaccelerator$skippedVisibilityChecks
                );
            }
        }
        vhaccelerator$constructing = false;
        if (vhaccelerator$tooltipStage != null) {
            SlicedJeiTooltipIndexer.start(
                    vhaccelerator$tooltipStage,
                    "JEI 10 sliced tooltip index",
                    () -> {
                        invalidateCache();
                        listeners.forEach(
                                IIngredientGridSource.SourceListChangedListener::onSourceListChanged
                        );
                    }
            );
            vhaccelerator$tooltipStage = null;
        }
        if (vhaccelerator$initialIngredients == null
                || vhaccelerator$initialIngredients.isEmpty()) {
            return;
        }

        List<IListElementInfo<?>> initial =
                List.copyOf(vhaccelerator$initialIngredients);
        List<IListElementInfo<?>> workerSafe = new ArrayList<>(initial.size());
        List<IListElementInfo<?>> dynamicPlayerHeads = new ArrayList<>();
        for (IListElementInfo<?> info : initial) {
            if (vhaccelerator$isDynamicPlayerHead(info)) {
                dynamicPlayerHeads.add(info);
            } else {
                workerSafe.add(info);
            }
        }
        vhaccelerator$initialIngredients = null;
        vhaccelerator$runtimeAdditions = new ArrayList<>();
        vhaccelerator$deferredMutations = new ArrayList<>();
        vhaccelerator$indexing = true;
        long sessionGeneration = ClientWorkSession.current();
        long runtimeGeneration = JeiRuntimeEpoch.current();
        long workToken = PostLoginWorkTimer.markWorkStarted(
                sessionGeneration,
                "JEI 10 search index"
        );

        VHAccelerator.LOGGER.info(
                "Building an isolated JEI 10 search index for {} ingredients "
                        + "({} dynamic player-head ingredient(s) reserved for "
                        + "the client thread)",
                workerSafe.size(),
                dynamicPlayerHeads.size()
        );
        AdaptiveJeiWorkScheduler.submitIsolated(() -> {
            IElementSearch privateIndex = new ElementSearch(elementPrefixParser);
            if (JeiSearchThreadSafety.parallelSearchPrefixesEffective(
                    VHAcceleratorClientConfig.VALUES.parallelJeiSearchPrefixes.get())
                    && AdaptiveJeiWorkScheduler.currentParallelism() > 1
                    && !workerSafe.isEmpty()) {
                ParallelJeiPrefixIndexer.populate(privateIndex, workerSafe);
            } else {
                workerSafe.forEach(privateIndex::add);
            }
            int indexedCount = privateIndex.getAllIngredients().size();
            int expectedCount = JeiIndexCompleteness.expectedIndexed(
                    IListElementInfo::getName,
                    workerSafe
            );
            if (indexedCount != expectedCount) {
                throw new IllegalStateException(
                        "JEI 10 private index contains "
                                + indexedCount
                                + " of "
                                + expectedCount
                                + " worker-safe ingredients"
                );
            }
            return privateIndex;
        }).whenComplete((privateIndex, failure) -> {
            if (!ClientWorkSession.isCurrent(sessionGeneration)
                    || !JeiRuntimeEpoch.isCurrent(runtimeGeneration)) {
                vhaccelerator$cancelStaleBuild(workToken, sessionGeneration);
                return;
            }
            Minecraft.getInstance().execute(() ->
                    vhaccelerator$publishOrRecover(
                            initial,
                            dynamicPlayerHeads,
                            privateIndex,
                            failure,
                            workToken,
                            sessionGeneration,
                            runtimeGeneration
                    )
            );
        });
    }

    @Unique
    private void vhaccelerator$publishOrRecover(
            List<IListElementInfo<?>> initial,
            List<IListElementInfo<?>> dynamicPlayerHeads,
            IElementSearch privateIndex,
            Throwable failure,
            long workToken,
            long sessionGeneration,
            long runtimeGeneration
    ) {
        List<Runnable> deferredMutations;
        RuntimeException sequentialFailure = null;
        synchronized (vhaccelerator$indexLock) {
            if (!vhaccelerator$indexing
                    || !ClientWorkSession.isCurrent(sessionGeneration)
                    || !JeiRuntimeEpoch.isCurrent(runtimeGeneration)) {
                vhaccelerator$indexing = false;
                vhaccelerator$runtimeAdditions.clear();
                vhaccelerator$deferredMutations.clear();
                PostLoginWorkTimer.cancel(workToken);
                return;
            }

            try {
                if (failure == null && privateIndex != null) {
                    try {
                        dynamicPlayerHeads.forEach(privateIndex::add);
                        vhaccelerator$runtimeAdditions.forEach(privateIndex::add);
                        int indexedCount = privateIndex.getAllIngredients().size();
                        int expectedCount = JeiIndexCompleteness.expectedIndexed(
                                IListElementInfo::getName,
                                initial,
                                vhaccelerator$runtimeAdditions
                        );
                        if (indexedCount != expectedCount) {
                            failure = new IllegalStateException(
                                    "JEI 10 completed index contains "
                                            + indexedCount
                                            + " of "
                                            + expectedCount
                                            + " ingredients"
                            );
                        }
                    } catch (RuntimeException completionFailure) {
                        failure = completionFailure;
                    }
                }

                if (failure == null && privateIndex != null) {
                    elementSearch = privateIndex;
                    VHAccelerator.LOGGER.info(
                            "Published the complete JEI 10 search index with {} "
                                    + "client-thread player head(s) and {} runtime "
                                    + "addition(s)",
                            dynamicPlayerHeads.size(),
                            vhaccelerator$runtimeAdditions.size()
                    );
                } else {
                    VHAccelerator.LOGGER.warn(
                            "Isolated JEI 10 search indexing failed; rebuilding sequentially",
                            failure
                    );
                    initial.forEach(elementSearch::add);
                }
            } catch (RuntimeException fallbackFailure) {
                // Surface it as JEI would, but never leave indexing latched:
                // queued runtime changes and listeners must still run.
                sequentialFailure = fallbackFailure;
            } finally {
                vhaccelerator$indexing = false;
                vhaccelerator$runtimeAdditions.clear();
                deferredMutations = List.copyOf(vhaccelerator$deferredMutations);
                vhaccelerator$deferredMutations.clear();
            }
        }

        vhaccelerator$replayMutations(deferredMutations);
        invalidateCache();
        listeners.forEach(IIngredientGridSource.SourceListChangedListener::onSourceListChanged);
        PostLoginWorkTimer.markWorkCompleted(workToken);
        if (sequentialFailure != null) {
            throw sequentialFailure;
        }
    }

    @Unique
    private void vhaccelerator$cancelStaleBuild(
            long workToken,
            long sessionGeneration
    ) {
        synchronized (vhaccelerator$indexLock) {
            vhaccelerator$indexing = false;
            vhaccelerator$runtimeAdditions.clear();
            vhaccelerator$deferredMutations.clear();
        }
        PostLoginWorkTimer.cancel(workToken);
        VHAccelerator.LOGGER.info(
                "Discarded stale JEI 10 search-index callback for client "
                        + "session {}",
                sessionGeneration
        );
    }

    @Unique
    private static boolean vhaccelerator$isDynamicPlayerHead(
            IListElementInfo<?> info
    ) {
        Object ingredient = info.getTypedIngredient().getIngredient();
        if (!(ingredient instanceof ItemStack stack)) {
            return false;
        }
        return stack.getItem() instanceof PlayerHeadItem
                || stack.hasTag()
                && (stack.getTag().contains("SkullOwner")
                || stack.getTag().contains("ExtraType"));
    }

    @Unique
    private void vhaccelerator$replayMutations(List<Runnable> mutations) {
        for (Runnable mutation : mutations) {
            try {
                mutation.run();
            } catch (Throwable failure) {
                VHAccelerator.LOGGER.error(
                        "A deferred JEI 10 ingredient mutation failed",
                        failure
                );
            }
        }
        if (!mutations.isEmpty()) {
            VHAccelerator.LOGGER.info(
                    "Replayed {} deferred JEI 10 ingredient mutations",
                    mutations.size()
            );
        }
    }

    @Inject(
            method = "getIngredientListPreSort",
            at = @At("HEAD"),
            cancellable = true
    )
    private void vhaccelerator$sortOnAdaptivePool(
            Comparator<IListElementInfo<?>> comparator,
            CallbackInfoReturnable<List<IListElementInfo<?>>> cir
    ) {
        if (!vhaccelerator$optimizationsEnabled()
                || !VHAcceleratorClientConfig.VALUES.parallelJeiIngredientSorting.get()
                || vhaccelerator$indexing) {
            return;
        }

        Collection<IListElementInfo<?>> ingredients = elementSearch.getAllIngredients();
        if (ingredients.size() < 512
                || AdaptiveJeiWorkScheduler.currentParallelism() <= 1) {
            return;
        }

        try {
            VHAccelerator.LOGGER.info(
                    "Sorting {} JEI 10 ingredients with {} adaptive workers",
                    ingredients.size(),
                    AdaptiveJeiWorkScheduler.currentParallelism()
            );
            List<IListElementInfo<?>> sorted =
                    AdaptiveJeiWorkScheduler.invokeParallel(
                            () -> AdaptiveJeiWorkScheduler.stream(ingredients).sorted(comparator).toList()
                    );
            cir.setReturnValue(sorted);
        } catch (RuntimeException exception) {
            VHAccelerator.LOGGER.warn(
                    "Adaptive JEI 10 ingredient sorting failed; retrying sequentially",
                    exception
            );
        }
    }

    @Unique
    private static boolean vhaccelerator$optimizationsEnabled() {
        return JeiRecoveryReload.optimizationsAllowed()
                && VHAcceleratorClientConfig.optimizationsEnabled();
    }
}
