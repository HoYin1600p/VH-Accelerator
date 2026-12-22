package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.VaultMod;
import iskallia.vault.core.data.adapter.Adapters;
import iskallia.vault.core.world.data.entity.EntityPredicate;
import iskallia.vault.core.world.data.entity.PartialCompoundNbt;
import iskallia.vault.core.world.data.entity.PartialEntity;
import iskallia.vault.core.world.data.tile.PartialBlockState;
import iskallia.vault.core.world.data.tile.PartialTile;
import iskallia.vault.core.world.data.tile.TilePredicate;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import iskallia.vault.init.ModBlocks;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Vault Hunters bridge that streams a compressed {@code .nbt} file through
 * {@link StreamingNbtStructureParser} and populates {@link StructureTemplate}'s palette, tile
 * buckets, size, and entities without building per-block {@link CompoundTag} trees.
 */
public final class StructureTemplateStreamingLoader {
    private StructureTemplateStreamingLoader() {
    }

    public static final class LoadResult {
        public final StructureTemplate.IdPalette idPalette;
        public final Vec3i size;

        LoadResult(StructureTemplate.IdPalette idPalette, Vec3i size) {
            this.idPalette = idPalette;
            this.size = size;
        }
    }

    /**
     * Attempts a streaming load from {@code templatePath}.
     *
     * @return populated {@link LoadResult} on success, or {@code null} if an unexpected NBT layout
     *     triggered fallback to vanilla {@code NbtIo.readCompressed}.
     */
    public static LoadResult loadFromDisk(
            String templatePath,
            TilePredicate filter,
            Map<TilePredicate, List<PartialTile>> tiles,
            Map<EntityPredicate, List<PartialEntity>> entities) throws IOException {
        try (FileInputStream fis = new FileInputStream(templatePath)) {
            return loadFromCompressedStream(fis, templatePath, filter, tiles, entities);
        }
    }

    /**
     * Attempts a streaming load from in-memory compressed {@code .nbt} bytes (for example,
     * pre-read bytes from custom Vault builds that cache jigsaw metadata before full load).
     */
    public static LoadResult loadFromCompressedBytes(
            byte[] compressedBytes,
            String templatePath,
            TilePredicate filter,
            Map<TilePredicate, List<PartialTile>> tiles,
            Map<EntityPredicate, List<PartialEntity>> entities) throws IOException {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(compressedBytes)) {
            return loadFromCompressedStream(bais, templatePath, filter, tiles, entities);
        }
    }

    private static LoadResult loadFromCompressedStream(
            InputStream compressedStream,
            String templatePath,
            TilePredicate filter,
            Map<TilePredicate, List<PartialTile>> tiles,
            Map<EntityPredicate, List<PartialEntity>> entities) throws IOException {
        if (LegacySpawnerTileBridge.isFailClosed()) {
            VaultGenDiagnostics.recordStreamingLoadFallback(templatePath);
            return null;
        }

        boolean timing = VaultGenDiagnostics.isEnabled();
        long startNanos = timing ? System.nanoTime() : 0L;

        StreamingNbtStructureParser.ParsedStructure parsed =
                StreamingNbtStructureParser.parseCompressed(compressedStream);
        if (parsed == null) {
            VaultGenDiagnostics.recordStreamingLoadFallback(templatePath);
            return null;
        }

        // Initialize standard tile & entity buckets identically to StructureTemplate.deserializeNBT.
        tiles.put(Template.ALL_TILES, new ArrayList<>());
        tiles.put(Template.JIGSAWS, new ArrayList<>());
        tiles.put(Template.PLACEHOLDERS, new ArrayList<>());
        tiles.put(Template.VAULT_PORTALS, new ArrayList<>());
        entities.put(Template.ALL_ENTITIES, new ArrayList<>());

        Vec3i size = new Vec3i(parsed.sizeX(), parsed.sizeY(), parsed.sizeZ());
        StructureTemplate.IdPalette idPalette = new StructureTemplate.IdPalette();

        ListTag paletteNBT = parsed.palette();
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

        int blockCount = parsed.blockCount();
        int[] stateIds = parsed.stateIds();
        int[] posX = parsed.posX();
        int[] posY = parsed.posY();
        int[] posZ = parsed.posZ();
        boolean[] hasPos = parsed.hasPos();
        CompoundTag[] blockNbts = parsed.blockNbts();

        List<PartialTile> normal = new ArrayList<>(blockCount);
        List<PartialTile> withNBT = new ArrayList<>();
        List<PartialTile> withSpecialShape = new ArrayList<>();
        boolean skipFilter = filter == TilePredicate.FALSE;
        PartialBlockState errorPartialState = null;

        for (int j = 0; j < blockCount; j++) {
            int stateIdx = stateIds[j];
            PartialBlockState pState;
            boolean hasCachedState = false;
            boolean normalShape = false;
            boolean checkLegacySpawner = legacySpawnerActive;

            if (stateIdx != StreamingNbtStructureParser.MISSING_STATE) {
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
                if (errorPartialState == null) {
                    errorPartialState = PartialBlockState.of(ModBlocks.ERROR_BLOCK.defaultBlockState());
                }
                pState = errorPartialState;
                checkLegacySpawner = false;
            }

            BlockPos pos = hasPos[j] ? SharedBlockPosTable.get(posX[j], posY[j], posZ[j]) : null;
            CompoundTag rawNbt = blockNbts != null ? blockNbts[j] : null;
            boolean hasEntity = rawNbt != null;
            PartialCompoundNbt nbt = hasEntity ? PartialCompoundNbt.of(rawNbt) : PartialCompoundNbt.empty();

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
                int loggedStateIdx = stateIdx == StreamingNbtStructureParser.MISSING_STATE ? 0 : stateIdx;
                BlockState fallbackState = tile.getState().asWhole().orElseGet(() -> {
                    if (FMLEnvironment.production) {
                        VaultMod.LOGGER.error(
                                "Placing ERROR Block! Missing block '{}' in template '{}' at position {} (palette index: {})",
                                tile.getState().getBlock(),
                                templatePath,
                                tile.getPos(),
                                loggedStateIdx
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

        if (StructureTemplateFastLoader.HERALD_START_PATH.equals(templatePath)) {
            StructureTemplateFastLoader.applyHeraldStartPatch(withNBT, normal, withSpecialShape);
        }

        StructureTemplateFastLoader.sortIfNeeded(normal);
        StructureTemplateFastLoader.sortIfNeeded(withSpecialShape);
        StructureTemplateFastLoader.sortIfNeeded(withNBT);

        StructureTemplateFastLoader.populateTileBuckets(normal, withSpecialShape, withNBT, tiles);

        if (parsed.multiplePalettes()) {
            VaultMod.LOGGER.error("Template does not support multiple palettes, using the first one instead");
        }

        ListTag entitiesNBT = parsed.entities();
        for (int i = 0, n = entitiesNBT.size(); i < n; i++) {
            CompoundTag entityNBT = entitiesNBT.getCompound(i);
            ListTag posNBT = entityNBT.getList("pos", 6);
            Vec3 pos = new Vec3(posNBT.getDouble(0), posNBT.getDouble(1), posNBT.getDouble(2));
            ListTag blockPosNBT = entityNBT.getList("blockPos", 3);
            BlockPos blockPos = new BlockPos(blockPosNBT.getInt(0), blockPosNBT.getInt(1), blockPosNBT.getInt(2));
            if (entityNBT.contains("nbt")) {
                PartialEntity entity = PartialEntity.of(pos, blockPos, PartialCompoundNbt.of(entityNBT.getCompound("nbt")));
                entities.forEach((predicate, list) -> {
                    if (predicate.test(entity)) {
                        list.add(entity);
                    }
                });
            }
        }

        if (timing) {
            VaultGenDiagnostics.recordStreamingLoad(blockCount, System.nanoTime() - startNanos);
        }
        return new LoadResult(idPalette, size);
    }
}
