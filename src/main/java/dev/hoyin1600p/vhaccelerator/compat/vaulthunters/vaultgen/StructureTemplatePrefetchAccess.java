package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.core.world.data.tile.PartialTile;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Duck interface exposed on {@code iskallia.vault.core.world.template.StructureTemplate}
 * to trigger non-blocking asynchronous loading on {@code LAZY_LOADING_EXECUTOR} using the
 * exact same {@code initializationTask} CAS contract as {@code initializeIfNot()}, and to
 * inspect already-loaded jigsaw tiles without blocking or copying.
 */
public interface StructureTemplatePrefetchAccess {
    /**
     * Submits template disk loading to {@code StructureTemplate.LAZY_LOADING_EXECUTOR} if not
     * already started, and returns the in-flight or completed task without blocking the caller.
     */
    CompletableFuture<Void> vha$prefetchAsync();

    /**
     * Returns {@code true} if initialization has already been started or completed.
     */
    boolean vha$isInitializationStarted();

    /**
     * Returns the template's raw loaded {@code Template.JIGSAWS} list if initialization has
     * completed normally, or an empty list otherwise. Never blocks and never copies tiles.
     */
    List<PartialTile> vha$getLoadedJigsawTiles();
}
