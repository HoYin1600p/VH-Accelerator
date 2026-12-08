package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCommonConfig;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import dev.hoyin1600p.vhaccelerator.worldgen.UncheckedSectionWriter;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Pure-Minecraft section placement and bedrock exclusion geometry engine used by
 * {@link VaultSectionFastPlacer}.
 *
 * <p>Kept free of {@code iskallia.vault.*} bytecode references so unit tests can execute the exact
 * production two-pass lock-free-nesting {@link ProtoChunk} placement code without Vault Hunters on
 * the test runtime classpath.</p>
 */
public final class ProtoSectionPlacer {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final Heightmap[] EMPTY_HEIGHTMAPS = new Heightmap[0];
    private static volatile boolean skipEmptyBedrockEntityClear =
            !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                    && BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneration", true)
                    && BootstrapCommonConfig.bool("compatibility", "optimizeVaultBedrockEmptyEntitySkip", true);

    private static volatile boolean uniformBedrockFill =
            !BootstrapCompareMode.enabled()
                    && BootstrapCommonConfig.bool("optimizations", "enableCommonOptimizations", true)
                    && BootstrapCommonConfig.bool("compatibility", "optimizeVaultGeneration", true)
                    && BootstrapCommonConfig.bool("compatibility", "optimizeVaultUniformBedrockFill", true);

    private ProtoSectionPlacer() {
    }

    public static boolean isSkipEmptyBedrockEntityClearEnabled() {
        return skipEmptyBedrockEntityClear;
    }

    public static void setSkipEmptyBedrockEntityClear(boolean enabled) {
        skipEmptyBedrockEntityClear = enabled;
        if (VaultGenDiagnostics.isEnabled() || BootstrapDebugDiagnostics.enabled()) {
            LOGGER.info("VHA_VAULTGEN_BEDROCK_SKIP enabled={}", enabled);
        }
    }

    public static boolean isUniformBedrockFillEnabled() {
        return uniformBedrockFill;
    }

    public static void setUniformBedrockFill(boolean enabled) {
        uniformBedrockFill = enabled;
        if (VaultGenDiagnostics.isEnabled() || BootstrapDebugDiagnostics.enabled()) {
            LOGGER.info("VHA_VAULTGEN_UNIFORM_BEDROCK enabled={}", enabled);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<BlockPos> setProtoSectionBlocks(
            ProtoChunk chunk,
            int sectionIdx,
            BlockPlacementSource blocks,
            boolean skipHeightmaps) {
        int minY = chunk.getMinBuildHeight() + 16 * sectionIdx;
        int maxY = minY + 16;
        int minX = chunk.getPos().x * 16;
        int maxX = minX + 16;
        int minZ = chunk.getPos().z * 16;
        int maxZ = minZ + 16;

        LevelChunkSection section = chunk.getSection(sectionIdx);
        PalettedContainer<BlockState> states = section.getStates();
        UncheckedSectionWriter<BlockState> uncheckedWriter =
                states instanceof UncheckedSectionWriter<?> writer ? (UncheckedSectionWriter<BlockState>) writer : null;
        List<BlockPos> lights = new ArrayList<>();
        int count = blocks.size();
        int placedCount = 0;
        boolean timing = VaultGenDiagnostics.isEnabled();
        long pass1Start = timing ? System.nanoTime() : 0L;
        long pass1Nanos = 0L;

        // Pass 1: write all in-bounds block states under the section's PalettedContainer monitor
        // with paired acquire()/release(), and recalculate block counts before releasing.
        synchronized (states) {
            boolean wroteDirect = false;
            section.acquire();
            try {
                for (int i = 0; i < count; i++) {
                    BlockPos position = blocks.pos(i);
                    int x = position.getX();
                    int y = position.getY();
                    int z = position.getZ();
                    if (x < minX || x >= maxX || z < minZ || z >= maxZ || y < minY || y >= maxY) {
                        continue;
                    }
                    BlockState newState = blocks.state(i);
                    if (newState.getLightEmission(chunk, position) > 0) {
                        lights.add(new BlockPos(x, y, z));
                    }

                    int lx = x & 15;
                    int ly = y & 15;
                    int lz = z & 15;
                    if (uncheckedWriter != null) {
                        uncheckedWriter.vha$setUnchecked(lx, ly, lz, newState);
                        wroteDirect = true;
                    } else {
                        section.setBlockState(lx, ly, lz, newState, false);
                    }
                    placedCount++;
                }
            } finally {
                try {
                    if (wroteDirect) {
                        section.recalcBlockCounts();
                    }
                } finally {
                    section.release();
                }
            }
        }
        if (timing) {
            pass1Nanos = System.nanoTime() - pass1Start;
        }

        // Pass 2: after releasing the section lock (and after recalcBlockCounts() made
        // section.hasOnlyAir() accurate), update ProtoChunk BE maps and heightmaps under
        // synchronized (chunk) with zero lock nesting.
        long pass2Nanos = 0L;
        if (placedCount > 0) {
            long pass2Start = timing ? System.nanoTime() : 0L;
            synchronized (chunk) {
                Heightmap[] cachedHeightmaps = null;
                boolean heightmapsResolved = skipHeightmaps;
                for (int i = 0; i < count; i++) {
                    BlockPos position = blocks.pos(i);
                    int x = position.getX();
                    int y = position.getY();
                    int z = position.getZ();
                    if (x < minX || x >= maxX || z < minZ || z >= maxZ || y < minY || y >= maxY) {
                        continue;
                    }
                    BlockState newState = blocks.state(i);

                    if (newState.hasBlockEntity()) {
                        CompoundTag compoundTag = new CompoundTag();
                        compoundTag.putInt("x", x);
                        compoundTag.putInt("y", y);
                        compoundTag.putInt("z", z);
                        compoundTag.putString("id", "DUMMY");
                        chunk.setBlockEntityNbt(compoundTag);
                    } else {
                        chunk.removeBlockEntity(position);
                    }

                    if (!heightmapsResolved) {
                        try {
                            cachedHeightmaps = resolveHeightmapsLocked(chunk);
                            heightmapsResolved = true;
                        } catch (Exception e) {
                            LOGGER.error("Error updating heightmaps at {}", position, e);
                        }
                    }
                    if (cachedHeightmaps != null && cachedHeightmaps.length > 0) {
                        int lx = x & 15;
                        int lz = z & 15;
                        try {
                            for (Heightmap heightmap : cachedHeightmaps) {
                                heightmap.update(lx, y, lz, newState);
                            }
                        } catch (Exception e) {
                            LOGGER.error("Error updating heightmaps at {}", position, e);
                        }
                    }
                }
            }
            if (timing) {
                pass2Nanos = System.nanoTime() - pass2Start;
            }
        }
        if (timing) {
            VaultGenDiagnostics.recordSectionSet(placedCount, pass1Nanos, pass2Nanos);
        }

        return lights;
    }

    private static Heightmap[] resolveHeightmapsLocked(ProtoChunk chunk) {
        EnumSet<Heightmap.Types> required = chunk.getStatus().heightmapsAfter();
        if (required == null || required.isEmpty()) {
            return EMPTY_HEIGHTMAPS;
        }

        EnumSet<Heightmap.Types> missing = null;
        for (Heightmap.Types type : required) {
            if (!chunk.hasPrimedHeightmap(type)) {
                if (missing == null) {
                    missing = EnumSet.noneOf(Heightmap.Types.class);
                }
                missing.add(type);
            }
        }

        if (missing != null) {
            Heightmap.primeHeightmaps(chunk, missing);
        }

        List<Heightmap> maps = new ArrayList<>(required.size());
        for (Map.Entry<Heightmap.Types, Heightmap> entry : chunk.getHeightmaps()) {
            if (required.contains(entry.getKey()) && entry.getValue() != null) {
                maps.add(entry.getValue());
            }
        }
        return maps.isEmpty() ? EMPTY_HEIGHTMAPS : maps.toArray(Heightmap[]::new);
    }

    @SuppressWarnings("unchecked")
    public static boolean fillSectionDirect(
            ProtoChunk chunk,
            int sectionIndex,
            BlockPos sectionOrigin,
            BlockState fillState,
            Direction facing,
            boolean applyLayoutExclusions,
            int cellWidthX,
            int cellWidthZ,
            BedrockFillGeometry.RoomBoundsLookup lookup) {
        if (fillState.hasBlockEntity() || fillState.getLightEmission(chunk, sectionOrigin) > 0) {
            return false;
        }
        long startNanos = VaultGenDiagnostics.isEnabled() ? System.nanoTime() : 0L;

        BedrockFillGeometry.StarterRoomBounds starter = BedrockFillGeometry.StarterRoomBounds.forFacing(facing);
        int baseX = sectionOrigin.getX();
        int baseY = sectionOrigin.getY();
        int baseZ = sectionOrigin.getZ();

        BedrockFillGeometry.SectionRoomMask roomMask = null;
        boolean checkStarter = false;
        boolean checkRooms = false;
        if (applyLayoutExclusions) {
            roomMask = BedrockFillGeometry.SectionRoomMask.compute(baseX, baseZ, cellWidthX, cellWidthZ, lookup);
            checkStarter = starter.overlapsSection(baseX, baseY, baseZ);
            checkRooms = roomMask.overlapsYRange(baseY, baseY + 15);
        }

        int minY = chunk.getMinBuildHeight() + 16 * sectionIndex;
        int maxY = minY + 16;
        int minX = chunk.getPos().x * 16;
        int maxX = minX + 16;
        int minZ = chunk.getPos().z * 16;
        int maxZ = minZ + 16;

        LevelChunkSection section = chunk.getSection(sectionIndex);
        PalettedContainer<BlockState> states = section.getStates();
        UncheckedSectionWriter<BlockState> uncheckedWriter =
                states instanceof UncheckedSectionWriter<?> writer ? (UncheckedSectionWriter<BlockState>) writer : null;

        int starterMinX = starter.minX();
        int starterMaxX = starter.maxX();
        int starterMinZ = starter.minZ();
        int starterMaxZ = starter.maxZ();

        int filledCount = 0;
        boolean usedUniformFill = false;

        boolean canUniformFill = uniformBedrockFill
                && !checkStarter
                && !checkRooms
                && baseX == minX
                && baseY == minY
                && baseZ == minZ
                && states instanceof UniformSectionFiller<?>
                && section instanceof UniformSectionCounts
                && !fillState.isAir()
                && !fillState.isRandomlyTicking()
                && fillState.getFluidState().isEmpty();

        // Pass 1: write fillState directly into section under synchronized (states) + paired acquire/release.
        synchronized (states) {
            boolean wroteDirect = false;
            section.acquire();
            try {
                if (canUniformFill) {
                    ((UniformSectionFiller<BlockState>) states).vha$fillUniform(fillState);
                    ((UniformSectionCounts) section).vha$setUniformCounts((short) 4096, (short) 0, (short) 0);
                    filledCount = 4096;
                    usedUniformFill = true;
                } else {
                    for (int y = 15; y >= 0; y--) {
                        int worldY = baseY + y;
                        if (worldY < minY || worldY >= maxY) {
                            continue;
                        }
                        int ly = worldY & 15;
                        boolean insideStarterY = checkStarter
                                && worldY >= BedrockFillGeometry.STARTER_ROOM_MIN_Y
                                && worldY <= BedrockFillGeometry.STARTER_ROOM_MAX_Y;

                        for (int z = 0; z < 16; z++) {
                            int worldZ = baseZ + z;
                            if (worldZ < minZ || worldZ >= maxZ) {
                                continue;
                            }
                            int lz = worldZ & 15;
                            boolean insideStarterYZ = insideStarterY && worldZ >= starterMinZ && worldZ <= starterMaxZ;

                            for (int x = 0; x < 16; x++) {
                                int worldX = baseX + x;
                                if (worldX < minX || worldX >= maxX) {
                                    continue;
                                }
                                if (insideStarterYZ && worldX >= starterMinX && worldX <= starterMaxX) {
                                    continue;
                                }
                                if (checkRooms && roomMask.isExcluded(x, z, worldY)) {
                                    continue;
                                }
                                if (uncheckedWriter != null) {
                                    uncheckedWriter.vha$setUnchecked(worldX & 15, ly, lz, fillState);
                                    wroteDirect = true;
                                } else {
                                    section.setBlockState(worldX & 15, ly, lz, fillState, false);
                                }
                                filledCount++;
                            }
                        }
                    }
                }
            } finally {
                try {
                    if (wroteDirect) {
                        section.recalcBlockCounts();
                    }
                } finally {
                    section.release();
                }
            }
        }

        // Pass 2: clear any existing block entities at filled coordinates under synchronized (chunk)
        // without calling getBlockEntitiesPos() (which allocates a HashSet copy) or nesting locks.
        // When both blockEntities and pendingBlockEntities are empty on a fresh ProtoChunk, every
        // removeBlockEntity() call is a guaranteed no-op and can be skipped in O(1).
        boolean skippedEmptyClear = false;
        if (filledCount > 0) {
            synchronized (chunk) {
                if (skipEmptyBedrockEntityClear
                        && chunk.getBlockEntities().isEmpty()
                        && chunk.getBlockEntityNbts().isEmpty()) {
                    skippedEmptyClear = true;
                } else {
                    BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
                    for (int y = 15; y >= 0; y--) {
                        int worldY = baseY + y;
                        if (worldY < minY || worldY >= maxY) {
                            continue;
                        }
                        boolean insideStarterY = checkStarter
                                && worldY >= BedrockFillGeometry.STARTER_ROOM_MIN_Y
                                && worldY <= BedrockFillGeometry.STARTER_ROOM_MAX_Y;

                        for (int z = 0; z < 16; z++) {
                            int worldZ = baseZ + z;
                            if (worldZ < minZ || worldZ >= maxZ) {
                                continue;
                            }
                            boolean insideStarterYZ = insideStarterY && worldZ >= starterMinZ && worldZ <= starterMaxZ;

                            for (int x = 0; x < 16; x++) {
                                int worldX = baseX + x;
                                if (worldX < minX || worldX >= maxX) {
                                    continue;
                                }
                                if (insideStarterYZ && worldX >= starterMinX && worldX <= starterMaxX) {
                                    continue;
                                }
                                if (checkRooms && roomMask.isExcluded(x, z, worldY)) {
                                    continue;
                                }
                                chunk.removeBlockEntity(mutablePos.set(worldX, worldY, worldZ));
                            }
                        }
                    }
                }
            }
        }

        if (startNanos != 0L) {
            VaultGenDiagnostics.recordBedrockFill(
                    filledCount,
                    System.nanoTime() - startNanos,
                    skippedEmptyClear,
                    usedUniformFill);
        }
        return true;
    }

    public interface BlockPlacementSource {
        int size();

        BlockPos pos(int index);

        BlockState state(int index);
    }

    /**
     * Pure Minecraft/Java bedrock exclusion geometry shared by both Vault variants and testable
     * without Vault classes on the test runtime classpath.
     */
    public static final class BedrockFillGeometry {
        public static final int STARTER_ROOM_MIN_Y = 22;
        public static final int STARTER_ROOM_MAX_Y = 42;
        private static final BlockPos[] NOT_A_ROOM = new BlockPos[0];

        private BedrockFillGeometry() {
        }

        public static int regionCoord(int worldCoord, int cellWidth) {
            return (worldCoord < 0 ? worldCoord - cellWidth + 1 : worldCoord) / cellWidth;
        }

        public static BlockPos[] defaultRoomBoundingBox(int cellX, int cellZ) {
            BlockPos topLeft = new BlockPos(cellX * 47, 55, cellZ * 47);
            BlockPos bottomRight = new BlockPos(cellX * 47 + 46, 9, cellZ * 47 + 46);
            return new BlockPos[]{topLeft, bottomRight};
        }

        @FunctionalInterface
        public interface RoomBoundsLookup {
            BlockPos[] getRoomBoxOrNull(int regionX, int regionZ);
        }

        @FunctionalInterface
        public interface PositionConsumer {
            void accept(int x, int y, int z);
        }

        public record StarterRoomBounds(int minX, int minZ, int maxX, int maxZ) {
            public static StarterRoomBounds forFacing(Direction facing) {
                return switch (facing) {
                    case WEST -> new StarterRoomBounds(0, 13, 20, 33);
                    case NORTH -> new StarterRoomBounds(13, 0, 33, 20);
                    case EAST -> new StarterRoomBounds(26, 13, 46, 33);
                    default -> new StarterRoomBounds(13, 26, 33, 46);
                };
            }

            public boolean contains(int x, int y, int z) {
                return y >= STARTER_ROOM_MIN_Y
                        && y <= STARTER_ROOM_MAX_Y
                        && z >= this.minZ
                        && z <= this.maxZ
                        && x >= this.minX
                        && x <= this.maxX;
            }

            public boolean overlapsSection(int baseX, int baseY, int baseZ) {
                return baseY <= STARTER_ROOM_MAX_Y
                        && baseY + 15 >= STARTER_ROOM_MIN_Y
                        && baseX <= this.maxX
                        && baseX + 15 >= this.minX
                        && baseZ <= this.maxZ
                        && baseZ + 15 >= this.minZ;
            }
        }

        public static final class SectionRoomMask {
            private final int[] roomMinY;
            private final int[] roomMaxY;
            private final boolean anyRoomColumn;
            private final int lowestRoomY;
            private final int highestRoomY;

            private SectionRoomMask(
                    int[] roomMinY,
                    int[] roomMaxY,
                    boolean anyRoomColumn,
                    int lowestRoomY,
                    int highestRoomY) {
                this.roomMinY = roomMinY;
                this.roomMaxY = roomMaxY;
                this.anyRoomColumn = anyRoomColumn;
                this.lowestRoomY = lowestRoomY;
                this.highestRoomY = highestRoomY;
            }

            public static SectionRoomMask compute(
                    int baseX,
                    int baseZ,
                    int cellWidthX,
                    int cellWidthZ,
                    RoomBoundsLookup lookup) {
                int[] roomMinY = new int[256];
                int[] roomMaxY = new int[256];
                Arrays.fill(roomMinY, Integer.MAX_VALUE);
                Arrays.fill(roomMaxY, Integer.MIN_VALUE);

                Long2ObjectOpenHashMap<BlockPos[]> regionBoxCache = new Long2ObjectOpenHashMap<>(4);
                boolean anyRoom = false;
                int lowestY = Integer.MAX_VALUE;
                int highestY = Integer.MIN_VALUE;

                for (int localZ = 0; localZ < 16; localZ++) {
                    int worldZ = baseZ + localZ;
                    int regionZ = regionCoord(worldZ, cellWidthZ);

                    for (int localX = 0; localX < 16; localX++) {
                        int worldX = baseX + localX;
                        int regionX = regionCoord(worldX, cellWidthX);
                        long regionKey = (((long) regionX) << 32) | (regionZ & 0xFFFFFFFFL);

                        BlockPos[] roomBox = regionBoxCache.get(regionKey);
                        if (roomBox == null) {
                            BlockPos[] fetched = lookup.getRoomBoxOrNull(regionX, regionZ);
                            roomBox = fetched != null ? fetched : NOT_A_ROOM;
                            regionBoxCache.put(regionKey, roomBox);
                        }

                        if (roomBox.length >= 2) {
                            BlockPos topLeft = roomBox[0];
                            BlockPos bottomRight = roomBox[1];
                            if (worldX >= topLeft.getX()
                                    && worldX <= bottomRight.getX()
                                    && worldZ >= topLeft.getZ()
                                    && worldZ <= bottomRight.getZ()) {
                                int column = (localZ << 4) | localX;
                                int minY = bottomRight.getY();
                                int maxY = topLeft.getY();
                                roomMinY[column] = minY;
                                roomMaxY[column] = maxY;
                                anyRoom = true;
                                if (minY < lowestY) {
                                    lowestY = minY;
                                }
                                if (maxY > highestY) {
                                    highestY = maxY;
                                }
                            }
                        }
                    }
                }

                return new SectionRoomMask(roomMinY, roomMaxY, anyRoom, lowestY, highestY);
            }

            public boolean hasAnyRoomColumn() {
                return this.anyRoomColumn;
            }

            public boolean overlapsYRange(int minY, int maxY) {
                return this.anyRoomColumn && minY <= this.highestRoomY && maxY >= this.lowestRoomY;
            }

            public boolean isExcluded(int localX, int localZ, int worldY) {
                if (!this.anyRoomColumn) {
                    return false;
                }
                int column = (localZ << 4) | localX;
                return worldY >= this.roomMinY[column] && worldY <= this.roomMaxY[column];
            }
        }

        public static void forEachFilledPosition(
                BlockPos offset,
                Direction facing,
                boolean applyLayoutExclusions,
                int cellWidthX,
                int cellWidthZ,
                RoomBoundsLookup lookup,
                PositionConsumer consumer) {
            StarterRoomBounds starter = StarterRoomBounds.forFacing(facing);
            int baseX = offset.getX();
            int baseY = offset.getY();
            int baseZ = offset.getZ();

            if (!applyLayoutExclusions) {
                for (int y = 15; y >= 0; y--) {
                    int posY = baseY + y;
                    for (int z = 0; z < 16; z++) {
                        int posZ = baseZ + z;
                        for (int x = 0; x < 16; x++) {
                            consumer.accept(baseX + x, posY, posZ);
                        }
                    }
                }
                return;
            }

            SectionRoomMask roomMask = SectionRoomMask.compute(baseX, baseZ, cellWidthX, cellWidthZ, lookup);
            boolean checkStarter = starter.overlapsSection(baseX, baseY, baseZ);
            boolean checkRooms = roomMask.overlapsYRange(baseY, baseY + 15);
            if (!checkStarter && !checkRooms) {
                for (int y = 15; y >= 0; y--) {
                    int posY = baseY + y;
                    for (int z = 0; z < 16; z++) {
                        int posZ = baseZ + z;
                        for (int x = 0; x < 16; x++) {
                            consumer.accept(baseX + x, posY, posZ);
                        }
                    }
                }
                return;
            }

            int starterMinX = starter.minX();
            int starterMaxX = starter.maxX();
            int starterMinZ = starter.minZ();
            int starterMaxZ = starter.maxZ();

            for (int y = 15; y >= 0; y--) {
                int posY = baseY + y;
                boolean insideStarterY = checkStarter && posY >= STARTER_ROOM_MIN_Y && posY <= STARTER_ROOM_MAX_Y;
                for (int z = 0; z < 16; z++) {
                    int posZ = baseZ + z;
                    boolean insideStarterYZ = insideStarterY && posZ >= starterMinZ && posZ <= starterMaxZ;
                    for (int x = 0; x < 16; x++) {
                        int posX = baseX + x;
                        if (insideStarterYZ && posX >= starterMinX && posX <= starterMaxX) {
                            continue;
                        }
                        if (checkRooms && roomMask.isExcluded(x, z, posY)) {
                            continue;
                        }
                        consumer.accept(posX, posY, posZ);
                    }
                }
            }
        }
    }
}
