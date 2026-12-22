package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.VaultMod;
import iskallia.vault.block.HeraldControllerBlock;
import iskallia.vault.block.PlaceholderBlock;
import iskallia.vault.core.data.adapter.Adapters;
import iskallia.vault.core.world.data.BlockRegistry;
import iskallia.vault.core.world.data.entity.PartialCompoundNbt;
import iskallia.vault.core.world.data.tile.PartialBlockState;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.data.tile.TilePredicate;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import iskallia.vault.init.ModBlocks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Allocation-light, behavior-equivalent replacement for {@code StructureTemplate.loadPalette}.
 * Pre-resolves palette block states and full-cube shape checks once per palette entry instead of
 * once per block, and classifies the four standard tile buckets via cached block registry indices.
 */
public final class StructureTemplateFastLoader {
    static final String HERALD_START_PATH =
            "config/the_vault/gen/1.0/structures/vault/starts/herald.nbt";

    /**
     * Inline primitive equivalent of {@code StructureTemplate.SORTER} ({@code Y -> X -> Z}),
     * avoiding 3-level boxed {@code Comparator.comparingInt} lambda dispatch per comparison.
     */
    static final Comparator<PartialTile> FAST_SORTER = (a, b) -> {
        BlockPos pa = a.getPos();
        BlockPos pb = b.getPos();
        int cmp = Integer.compare(pa.getY(), pb.getY());
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(pa.getX(), pb.getX());
        if (cmp != 0) {
            return cmp;
        }
        return Integer.compare(pa.getZ(), pb.getZ());
    };

    private StructureTemplateFastLoader() {
    }

    public static void loadPalette(
            StructureTemplate.IdPalette idPalette,
            ListTag paletteNBT,
            ListTag blocksNBT,
            String path,
            TilePredicate filter,
            Map<TilePredicate, List<PartialTile>> tiles
    ) {
        long startNanos = VaultGenDiagnostics.isEnabled() ? System.nanoTime() : 0L;
        int paletteSize = paletteNBT.size();
        PartialBlockState[] partialStates = new PartialBlockState[paletteSize];
        BlockState[] resolvedStates = new BlockState[paletteSize];
        boolean[] isNormalShape = new boolean[paletteSize];
        boolean legacySpawnerActive = LegacySpawnerTileBridge.isActive();
        boolean[] mayUpgradeLegacySpawner = legacySpawnerActive ? new boolean[paletteSize] : null;

        for (int i = 0; i < paletteSize; i++) {
            PartialBlockState state = Adapters.PARTIAL_BLOCK_STATE.readNbt(paletteNBT.getCompound(i)).orElse(null);
            if (state != null) {
                idPalette.addMapping(state, i);
                partialStates[i] = state;
                if (legacySpawnerActive) {
                    mayUpgradeLegacySpawner[i] = LegacySpawnerTileBridge.mayUpgradeState(state);
                }
                BlockState resolved = state.asWhole().orElse(null);
                if (resolved != null) {
                    resolvedStates[i] = resolved;
                    isNormalShape[i] = !resolved.getBlock().hasDynamicShape()
                            && resolved.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                }
            }
        }

        int blockCount = blocksNBT.size();
        List<PartialTile> normal = new ArrayList<>(blockCount);
        List<PartialTile> withNBT = new ArrayList<>();
        List<PartialTile> withSpecialShape = new ArrayList<>();
        boolean skipFilter = filter == TilePredicate.FALSE;

        for (int j = 0; j < blockCount; j++) {
            CompoundTag blockNBT = blocksNBT.getCompound(j);
            PartialBlockState pState;
            boolean hasCachedState = false;
            boolean normalShape = false;
            boolean checkLegacySpawner = legacySpawnerActive;

            if (blockNBT.contains("state", 3)) {
                int stateIdx = blockNBT.getInt("state");
                if (stateIdx >= 0 && stateIdx < paletteSize && partialStates[stateIdx] != null) {
                    pState = partialStates[stateIdx];
                    checkLegacySpawner = legacySpawnerActive && mayUpgradeLegacySpawner[stateIdx];
                    if (resolvedStates[stateIdx] != null) {
                        hasCachedState = true;
                        normalShape = isNormalShape[stateIdx];
                    }
                } else {
                    pState = idPalette.getStateFor(stateIdx);
                }
            } else {
                pState = PartialBlockState.of(ModBlocks.ERROR_BLOCK.defaultBlockState());
                checkLegacySpawner = false;
            }

            BlockPos pos = null;
            if (blockNBT.contains("pos", 9)) {
                ListTag posNBT = blockNBT.getList("pos", 3);
                pos = SharedBlockPosTable.get(posNBT.getInt(0), posNBT.getInt(1), posNBT.getInt(2));
            }

            boolean hasEntity = blockNBT.contains("nbt", 10);
            PartialCompoundNbt nbt = hasEntity
                    ? PartialCompoundNbt.of(blockNBT.getCompound("nbt"))
                    : PartialCompoundNbt.empty();

            PartialTile rawTile = PartialTile.of(pState, nbt, pos);
            final PartialTile tile;
            if (checkLegacySpawner) {
                PartialTile upgraded = LegacySpawnerTileBridge.upgrade(rawTile);
                if (upgraded != rawTile) {
                    tile = upgraded;
                    hasCachedState = false;
                    hasEntity = tile.getEntity().asWhole().isPresent();
                } else {
                    tile = rawTile;
                }
            } else {
                tile = rawTile;
            }

            if (!hasCachedState) {
                BlockState fallbackState = tile.getState().asWhole().orElseGet(() -> {
                    if (FMLEnvironment.production) {
                        VaultMod.LOGGER.error(
                                "Placing ERROR Block! Missing block '{}' in template '{}' at position {} (palette index: {})",
                                tile.getState().getBlock(),
                                path,
                                tile.getPos(),
                                blockNBT.getInt("state")
                        );
                    }
                    return ModBlocks.ERROR_BLOCK.defaultBlockState();
                });
                normalShape = !fallbackState.getBlock().hasDynamicShape()
                        && fallbackState.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            }

            if (skipFilter || !filter.test(tile)) {
                if (hasEntity) {
                    withNBT.add(tile);
                } else if (normalShape) {
                    normal.add(tile);
                } else {
                    withSpecialShape.add(tile);
                }
            }
        }

        if (HERALD_START_PATH.equals(path)) {
            applyHeraldStartPatch(withNBT, normal, withSpecialShape);
        }

        sortIfNeeded(normal);
        sortIfNeeded(withSpecialShape);
        sortIfNeeded(withNBT);

        populateTileBuckets(normal, withSpecialShape, withNBT, tiles);
        if (startNanos != 0L) {
            VaultGenDiagnostics.recordLoadPalette(blockCount, System.nanoTime() - startNanos);
        }
    }

    static void sortIfNeeded(List<PartialTile> list) {
        int n = list.size();
        if (n <= 1) {
            return;
        }
        boolean sorted = true;
        BlockPos prev = list.get(0).getPos();
        int py = prev.getY();
        int px = prev.getX();
        int pz = prev.getZ();
        for (int i = 1; i < n; i++) {
            BlockPos cur = list.get(i).getPos();
            int cy = cur.getY();
            int cx = cur.getX();
            int cz = cur.getZ();
            if (cy < py || (cy == py && (cx < px || (cx == px && cz < pz)))) {
                sorted = false;
                break;
            }
            py = cy;
            px = cx;
            pz = cz;
        }
        if (!sorted) {
            list.sort(FAST_SORTER);
        }
    }

    static void applyHeraldStartPatch(
            List<PartialTile> withNBT,
            List<PartialTile> normal,
            List<PartialTile> withSpecialShape
    ) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(0, 0, 0);
        boolean found = false;
        Direction facing = Direction.SOUTH;
        List<PartialTile> allTiles = new ArrayList<>(withNBT.size() + normal.size() + withSpecialShape.size());
        allTiles.addAll(withNBT);
        allTiles.addAll(normal);
        allTiles.addAll(withSpecialShape);

        for (PartialTile tile : allTiles) {
            if (tile.getState().is(ModBlocks.PLACEHOLDER)) {
                facing = tile.getState().getProperties().get(PlaceholderBlock.FACING);
                tile.setState(
                        PartialBlockState.of(
                                ModBlocks.HERALD_CONTROLLER.defaultBlockState()
                                        .setValue(HeraldControllerBlock.HALF, DoubleBlockHalf.LOWER)
                                        .setValue(HeraldControllerBlock.FACING, facing)
                        )
                );
                tile.setEntity(PartialCompoundNbt.of(new CompoundTag()));
                pos.set(tile.getPos()).move(Direction.UP);
                break;
            }
        }

        for (PartialTile tile : allTiles) {
            if (pos.equals(tile.getPos())) {
                tile.setState(
                        PartialBlockState.of(
                                ModBlocks.HERALD_CONTROLLER.defaultBlockState()
                                        .setValue(HeraldControllerBlock.HALF, DoubleBlockHalf.UPPER)
                                        .setValue(HeraldControllerBlock.FACING, facing)
                        )
                );
                tile.setEntity(PartialCompoundNbt.of(new CompoundTag()));
                found = true;
                break;
            }
        }

        if (!found) {
            withNBT.add(
                    PartialTile.of(
                            PartialBlockState.of(
                                    ModBlocks.HERALD_CONTROLLER.defaultBlockState()
                                            .setValue(HeraldControllerBlock.HALF, DoubleBlockHalf.UPPER)
                                            .setValue(HeraldControllerBlock.FACING, facing)
                            ),
                            PartialCompoundNbt.of(new CompoundTag()),
                            pos.immutable()
                    )
            );
        }
    }

    static void populateTileBuckets(
            List<PartialTile> normal,
            List<PartialTile> withSpecialShape,
            List<PartialTile> withNBT,
            Map<TilePredicate, List<PartialTile>> tiles
    ) {
        int totalSize = normal.size() + withSpecialShape.size() + withNBT.size();
        List<PartialTile> allTiles = tiles.get(Template.ALL_TILES);
        List<PartialTile> jigsaws = tiles.get(Template.JIGSAWS);
        List<PartialTile> placeholders = tiles.get(Template.PLACEHOLDERS);
        List<PartialTile> vaultPortals = tiles.get(Template.VAULT_PORTALS);

        if (tiles.size() == 4
                && allTiles != null
                && jigsaws != null
                && placeholders != null
                && vaultPortals != null) {
            int jigsawId = BlockRegistry.getIdForBlock(Blocks.JIGSAW);
            int placeholderId = BlockRegistry.getIdForBlock(ModBlocks.PLACEHOLDER);
            int vaultPortalId = BlockRegistry.getIdForBlock(ModBlocks.VAULT_PORTAL);
            if (jigsawId >= 0 && placeholderId >= 0 && vaultPortalId >= 0) {
                if (allTiles instanceof ArrayList<PartialTile> arrayList) {
                    arrayList.ensureCapacity(arrayList.size() + totalSize);
                }
                classifyOrderedBucket(
                        normal, allTiles, jigsaws, placeholders, vaultPortals,
                        jigsawId, placeholderId, vaultPortalId
                );
                classifyOrderedBucket(
                        withSpecialShape, allTiles, jigsaws, placeholders, vaultPortals,
                        jigsawId, placeholderId, vaultPortalId
                );
                classifyOrderedBucket(
                        withNBT, allTiles, jigsaws, placeholders, vaultPortals,
                        jigsawId, placeholderId, vaultPortalId
                );
                return;
            }
        }

        classifyFallbackBucket(normal, tiles);
        classifyFallbackBucket(withSpecialShape, tiles);
        classifyFallbackBucket(withNBT, tiles);
    }

    private static void classifyOrderedBucket(
            List<PartialTile> bucket,
            List<PartialTile> allTiles,
            List<PartialTile> jigsaws,
            List<PartialTile> placeholders,
            List<PartialTile> vaultPortals,
            int jigsawId,
            int placeholderId,
            int vaultPortalId
    ) {
        for (int i = 0, n = bucket.size(); i < n; i++) {
            PartialTile tile = bucket.get(i);
            allTiles.add(tile);
            int blockId = tile.getState().getBlock().getRegistryIndex();
            if (blockId < 0) {
                if (Template.JIGSAWS.test(tile)) {
                    jigsaws.add(tile);
                }
                if (Template.PLACEHOLDERS.test(tile)) {
                    placeholders.add(tile);
                }
                if (Template.VAULT_PORTALS.test(tile)) {
                    vaultPortals.add(tile);
                }
            } else if (blockId == jigsawId) {
                jigsaws.add(tile);
                if (Template.VAULT_PORTALS.test(tile)) {
                    vaultPortals.add(tile);
                }
            } else if (blockId == placeholderId) {
                placeholders.add(tile);
            } else if (blockId == vaultPortalId) {
                vaultPortals.add(tile);
            }
        }
    }

    private static void classifyFallbackBucket(
            List<PartialTile> bucket,
            Map<TilePredicate, List<PartialTile>> tiles
    ) {
        for (int i = 0, n = bucket.size(); i < n; i++) {
            PartialTile tile = bucket.get(i);
            tiles.forEach((predicate, list) -> {
                if (predicate.test(tile)) {
                    list.add(tile);
                }
            });
        }
    }
}
