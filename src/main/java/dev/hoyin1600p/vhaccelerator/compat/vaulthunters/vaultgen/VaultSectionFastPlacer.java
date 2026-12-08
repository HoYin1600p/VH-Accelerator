package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.core.util.RegionPos;
import iskallia.vault.core.vault.Vault;
import iskallia.vault.core.vault.WorldManager;
import iskallia.vault.core.world.generator.BedrockFill;
import iskallia.vault.core.world.generator.GridGenerator;
import iskallia.vault.core.world.generator.layout.ClassicPresetLayout;
import iskallia.vault.core.world.generator.layout.VaultGridLayout;
import iskallia.vault.core.world.generator.layout.VaultLayout;
import iskallia.vault.core.world.template.tasks.Pair;
import iskallia.vault.init.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;

/**
 * Vault Hunters bridge for {@link ProtoSectionPlacer}, adapting Vault {@link Pair} lists and
 * {@link BedrockFill} layouts onto the pure-Minecraft two-pass section placer.
 */
public final class VaultSectionFastPlacer {
    private VaultSectionFastPlacer() {
    }

    public static List<BlockPos> setProtoSectionBlocks(
            ProtoChunk chunk,
            int sectionIdx,
            List<Pair<BlockPos, BlockState>> blocks,
            boolean skipHeightmaps) {
        return ProtoSectionPlacer.setProtoSectionBlocks(chunk, sectionIdx, new PairListSource(blocks), skipHeightmaps);
    }

    public static List<Pair<BlockPos, BlockState>> blocksToFill(BlockPos offset, Vault vault) {
        long startNanos = VaultGenDiagnostics.isEnabled() ? System.nanoTime() : 0L;
        List<Pair<BlockPos, BlockState>> results = new ArrayList<>(4096);
        BlockState bedrock = ModBlocks.VAULT_BEDROCK.defaultBlockState();
        WorldManager worldManager = (WorldManager) vault.get(Vault.WORLD);
        Direction facing = (Direction) worldManager.get(WorldManager.FACING);

        if (worldManager.get(WorldManager.GENERATOR) instanceof GridGenerator generator
                && generator.get(GridGenerator.LAYOUT) instanceof VaultGridLayout layout
                && !(layout instanceof ClassicPresetLayout)) {
            int cellWidthX = (Integer) generator.get(GridGenerator.CELL_X);
            int cellWidthZ = (Integer) generator.get(GridGenerator.CELL_Z);
            ProtoSectionPlacer.BedrockFillGeometry.forEachFilledPosition(
                    offset,
                    facing,
                    true,
                    cellWidthX,
                    cellWidthZ,
                    (regionX, regionZ) -> layout.getType(vault, RegionPos.of(regionX, regionZ, cellWidthX, cellWidthZ))
                            == VaultLayout.PieceType.ROOM
                            ? BedrockFill.getRoomBoundingBox(regionX, regionZ)
                            : null,
                    (posX, posY, posZ) -> results.add(new Pair<>(new BlockPos(posX, posY, posZ), bedrock)));
            if (startNanos != 0L) {
                VaultGenDiagnostics.recordBedrockFill(results.size(), System.nanoTime() - startNanos);
            }
            return results;
        }

        ProtoSectionPlacer.BedrockFillGeometry.forEachFilledPosition(
                offset,
                facing,
                false,
                47,
                47,
                null,
                (posX, posY, posZ) -> results.add(new Pair<>(new BlockPos(posX, posY, posZ), bedrock)));
        if (startNanos != 0L) {
            VaultGenDiagnostics.recordBedrockFill(results.size(), System.nanoTime() - startNanos);
        }
        return results;
    }

    public static boolean fillBedrockSectionDirect(
            ProtoChunk chunk,
            int sectionIndex,
            BlockPos sectionOrigin,
            Vault vault) {
        BlockState bedrock = ModBlocks.VAULT_BEDROCK.defaultBlockState();
        if (bedrock.hasBlockEntity() || bedrock.getLightEmission(chunk, sectionOrigin) > 0) {
            return false;
        }

        WorldManager worldManager = (WorldManager) vault.get(Vault.WORLD);
        Direction facing = (Direction) worldManager.get(WorldManager.FACING);
        boolean applyLayoutExclusions = false;
        int cellWidthX = 47;
        int cellWidthZ = 47;
        ProtoSectionPlacer.BedrockFillGeometry.RoomBoundsLookup lookup = null;
        if (worldManager.get(WorldManager.GENERATOR) instanceof GridGenerator generator
                && generator.get(GridGenerator.LAYOUT) instanceof VaultGridLayout layout
                && !(layout instanceof ClassicPresetLayout)) {
            applyLayoutExclusions = true;
            cellWidthX = (Integer) generator.get(GridGenerator.CELL_X);
            cellWidthZ = (Integer) generator.get(GridGenerator.CELL_Z);
            int cwX = cellWidthX;
            int cwZ = cellWidthZ;
            lookup = (regionX, regionZ) -> layout.getType(vault, RegionPos.of(regionX, regionZ, cwX, cwZ))
                    == VaultLayout.PieceType.ROOM
                    ? BedrockFill.getRoomBoundingBox(regionX, regionZ)
                    : null;
        }

        return ProtoSectionPlacer.fillSectionDirect(
                chunk, sectionIndex, sectionOrigin, bedrock, facing, applyLayoutExclusions, cellWidthX, cellWidthZ, lookup);
    }

    private static final class PairListSource implements ProtoSectionPlacer.BlockPlacementSource {
        private final List<Pair<BlockPos, BlockState>> blocks;

        PairListSource(List<Pair<BlockPos, BlockState>> blocks) {
            this.blocks = blocks;
        }

        @Override
        public int size() {
            return this.blocks.size();
        }

        @Override
        public BlockPos pos(int index) {
            return this.blocks.get(index).getFirst();
        }

        @Override
        public BlockState state(int index) {
            return this.blocks.get(index).getSecond();
        }
    }
}
