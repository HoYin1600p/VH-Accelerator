package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collector;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.data.BuiltinRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ThreadingDetector;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

class VaultGenHotPathTest {
    private record SyntheticTile(int id, BlockPos pos) {
    }

    private record SyntheticEntity(int id, BlockPos blockPos) {
    }

    @BeforeAll
    static void initMinecraftBootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Field guard = Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
        if (Registry.REGISTRY.keySet().isEmpty()) {
            throw new IllegalStateException("Expected built-in registries");
        }
    }

    @Test
    void fastCollectorMatchesOriginalSemanticsInParallelAndSequential() {
        Random rng = new Random(0x5EED_CAFE_1234L);
        List<Object> elements = new ArrayList<>(20_500);
        for (int i = 0; i < 20_000; i++) {
            int x = rng.nextInt(256) - 128;
            int y = rng.nextInt(128) - 32;
            int z = rng.nextInt(256) - 128;
            BlockPos pos = new BlockPos(x, y, z);
            if ((i & 7) == 0) {
                elements.add(new SyntheticEntity(i, pos));
            } else {
                elements.add(new SyntheticTile(i, pos));
            }
        }
        // Include duplicate coordinates, null elements, and unknown object types.
        BlockPos dupPos = new BlockPos(-17, 33, 49);
        for (int i = 0; i < 16; i++) {
            elements.add(new SyntheticTile(100_000 + i, dupPos));
        }
        elements.add(null);
        elements.add("ignored-element");

        Function<Object, BlockPos> extractor = elem -> {
            if (elem instanceof SyntheticTile tile) {
                return Objects.requireNonNull(tile.pos(), "tile pos");
            }
            if (elem instanceof SyntheticEntity entity) {
                return Objects.requireNonNull(entity.blockPos(), "entity pos");
            }
            return null;
        };

        Map<SectionPos, List<Object>> expected = elements.stream().collect(referenceParallelTileCollector(extractor));
        Map<SectionPos, List<Object>> actualSequential =
                elements.stream().collect(SectionedTemplateFastCollector.create(extractor));
        Map<SectionPos, List<Object>> actualParallel =
                elements.parallelStream().collect(SectionedTemplateFastCollector.create(extractor));

        assertEquals(expected.keySet(), actualSequential.keySet(), "Sequential section keys must match");
        assertEquals(expected.keySet(), actualParallel.keySet(), "Parallel section keys must match");

        for (Map.Entry<SectionPos, List<Object>> entry : expected.entrySet()) {
            SectionPos sectionPos = entry.getKey();
            assertEquals(entry.getValue(), actualSequential.get(sectionPos),
                    "Sequential tile order mismatch for section " + sectionPos);
            assertEquals(entry.getValue(), actualParallel.get(sectionPos),
                    "Parallel tile order mismatch for section " + sectionPos);
        }
    }

    @Test
    void fastCollectorPropagatesNullPointerOnNullTilePositionMatchingVanilla() {
        Function<Object, BlockPos> extractor = elem -> {
            if (elem instanceof SyntheticTile tile) {
                return Objects.requireNonNull(tile.pos(), "PartialTile position");
            }
            if (elem instanceof SyntheticEntity entity) {
                return Objects.requireNonNull(entity.blockPos(), "PartialEntity blockPos");
            }
            return null;
        };

        assertThrows(NullPointerException.class, () ->
                Stream.<Object>of(new SyntheticTile(1, null))
                        .collect(SectionedTemplateFastCollector.create(extractor)));
        assertThrows(NullPointerException.class, () ->
                Stream.<Object>of(new SyntheticEntity(2, null))
                        .collect(SectionedTemplateFastCollector.create(extractor)));
    }

    @Test
    void fastCollectorHandlesEmptyAndIgnoredOnlyStreams() {
        Function<Object, BlockPos> extractor = elem -> elem instanceof SyntheticTile t ? t.pos() : null;

        Map<SectionPos, List<Object>> empty = Stream.empty()
                .parallel()
                .collect(SectionedTemplateFastCollector.create(extractor));
        assertTrue(empty.isEmpty());

        List<Object> ignoredOnly = new ArrayList<>();
        ignoredOnly.add(null);
        ignoredOnly.add("not-a-tile");
        Map<SectionPos, List<Object>> filtered = ignoredOnly.parallelStream()
                .collect(SectionedTemplateFastCollector.create(extractor));
        assertTrue(filtered.isEmpty());
    }

    @Test
    void fastCollectorCombinerPreservesOrderForUnbalancedMerges() {
        Function<SyntheticTile, BlockPos> extractor = SyntheticTile::pos;
        var collector = SectionedTemplateFastCollector.create(extractor);

        var left = collector.supplier().get();
        var right = collector.supplier().get();
        SyntheticTile firstShared = new SyntheticTile(1, new BlockPos(5, 5, 5));
        SyntheticTile secondShared = new SyntheticTile(2, new BlockPos(6, 5, 5));
        collector.accumulator().accept(left, firstShared);
        collector.accumulator().accept(right, secondShared);
        for (int s = 1; s <= 4; s++) {
            collector.accumulator().accept(right, new SyntheticTile(10 + s, new BlockPos(s * 16, 0, 0)));
        }

        var merged = collector.combiner().apply(left, right);
        Map<SectionPos, List<SyntheticTile>> finished = collector.finisher().apply(merged);
        assertEquals(5, finished.size());
        assertEquals(List.of(firstShared, secondShared), finished.get(SectionPos.of(0, 0, 0)));
    }

    @ParameterizedTest
    @EnumSource(Direction.class)
    void bedrockFillGeometryMatchesOriginalAcrossAllDirectionsNegativeCoordsAndNonStandardCellWidths(Direction facing) {
        int[][] cellWidths = {
                {47, 47},
                {31, 63},
                {16, 16}
        };
        List<BlockPos> testOffsets = List.of(
                new BlockPos(0, 16, 16),
                new BlockPos(16, 16, 16),
                new BlockPos(16, 32, 32),
                new BlockPos(32, 32, 16),
                new BlockPos(0, 32, 0),
                new BlockPos(32, 16, 32),
                new BlockPos(40, 16, 40),
                new BlockPos(-48, 0, -48),
                new BlockPos(-16, 16, -16),
                new BlockPos(-64, 48, 0),
                new BlockPos(0, -16, 0),
                new BlockPos(0, 64, 0)
        );

        for (int[] cw : cellWidths) {
            int cellWidthX = cw[0];
            int cellWidthZ = cw[1];
            ProtoSectionPlacer.BedrockFillGeometry.RoomBoundsLookup roomLookup = (rx, rz) ->
                    ((rx + rz) & 1) == 0
                            ? new BlockPos[]{
                                    new BlockPos(rx * cellWidthX, 55, rz * cellWidthZ),
                                    new BlockPos(rx * cellWidthX + cellWidthX - 1, 9, rz * cellWidthZ + cellWidthZ - 1)}
                            : null;

            for (BlockPos offset : testOffsets) {
                List<BlockPos> expected = referenceBedrockPositions(
                        offset, facing, true, cellWidthX, cellWidthZ, roomLookup);
                List<BlockPos> actual = collectViaForEach(
                        offset, facing, true, cellWidthX, cellWidthZ, roomLookup);
                assertEquals(expected, actual,
                        "Mismatch for facing=" + facing + " cw=" + cellWidthX + "x" + cellWidthZ
                                + " offset=" + offset);
            }
        }
    }

    @Test
    void bedrockFillClassicPresetFallbackFillsAll4096PositionsInOrder() {
        BlockPos offset = new BlockPos(16, 22, 26);
        ProtoSectionPlacer.BedrockFillGeometry.RoomBoundsLookup allRooms =
                ProtoSectionPlacer.BedrockFillGeometry::defaultRoomBoundingBox;

        List<BlockPos> expected = referenceBedrockPositions(offset, Direction.SOUTH, false, 47, 47, allRooms);
        List<BlockPos> actual = collectViaForEach(offset, Direction.SOUTH, false, 47, 47, allRooms);

        assertEquals(4096, actual.size());
        assertEquals(expected, actual);
        assertEquals(new BlockPos(16, 37, 26), actual.get(0));
        assertEquals(new BlockPos(31, 22, 41), actual.get(4095));
    }

    @Test
    void bedrockFillRoomMaskCachesRegionLookupsPerSection() {
        AtomicInteger lookupCalls = new AtomicInteger();
        ProtoSectionPlacer.BedrockFillGeometry.SectionRoomMask mask =
                ProtoSectionPlacer.BedrockFillGeometry.SectionRoomMask.compute(
                        40,
                        40,
                        47,
                        47,
                        (rx, rz) -> {
                            lookupCalls.incrementAndGet();
                            return ProtoSectionPlacer.BedrockFillGeometry.defaultRoomBoundingBox(rx, rz);
                        });
        assertEquals(4, lookupCalls.get());
        assertTrue(mask.hasAnyRoomColumn());
        assertTrue(mask.overlapsYRange(0, 15));
        assertTrue(mask.overlapsYRange(48, 63));
        assertFalse(mask.overlapsYRange(-16, 8));
        assertFalse(mask.overlapsYRange(56, 71));
    }

    @Test
    void setProtoSectionBlocksUpdatesStatesLightsBlockEntitiesHeightmapsAndPreservesThreadingDetectorPermits()
            throws Exception {
        ProtoChunk chunk = createProtoChunk(0, 0);
        BlockPos stonePos = new BlockPos(3, 20, 4);
        BlockPos glowPos = new BlockPos(5, 25, 6);
        BlockPos chestPos = new BlockPos(7, 22, 8);
        BlockPos replacedBePos = new BlockPos(9, 21, 10);
        BlockPos outOfBoundsPos = new BlockPos(20, 20, 4);

        // Pre-seed a pending BE at replacedBePos so we verify non-BE placement removes it.
        CompoundTag existingTag = new CompoundTag();
        existingTag.putInt("x", replacedBePos.getX());
        existingTag.putInt("y", replacedBePos.getY());
        existingTag.putInt("z", replacedBePos.getZ());
        existingTag.putString("id", "DUMMY");
        chunk.setBlockEntityNbt(existingTag);
        assertNotNull(chunk.getBlockEntityNbts().get(replacedBePos));

        BlockPos[] positions = {stonePos, glowPos, chestPos, replacedBePos, outOfBoundsPos};
        BlockState[] states = {
                Blocks.STONE.defaultBlockState(),
                Blocks.GLOWSTONE.defaultBlockState(),
                Blocks.CHEST.defaultBlockState(),
                Blocks.STONE.defaultBlockState(),
                Blocks.DIAMOND_BLOCK.defaultBlockState()
        };

        List<BlockPos> lights = ProtoSectionPlacer.setProtoSectionBlocks(
                chunk, 1, arraySource(positions, states), false);

        assertEquals(List.of(glowPos), lights);
        assertEquals(Blocks.STONE.defaultBlockState(), chunk.getBlockState(stonePos));
        assertEquals(Blocks.GLOWSTONE.defaultBlockState(), chunk.getBlockState(glowPos));
        assertEquals(Blocks.CHEST.defaultBlockState(), chunk.getBlockState(chestPos));
        assertEquals(Blocks.STONE.defaultBlockState(), chunk.getBlockState(replacedBePos));

        CompoundTag chestTag = chunk.getBlockEntityNbts().get(chestPos);
        assertNotNull(chestTag, "BlockEntity block must write DUMMY pending NBT");
        assertEquals("DUMMY", chestTag.getString("id"));
        assertEquals(chestPos.getX(), chestTag.getInt("x"));
        assertEquals(chestPos.getY(), chestTag.getInt("y"));
        assertEquals(chestPos.getZ(), chestTag.getInt("z"));
        assertNull(chunk.getBlockEntityNbts().get(replacedBePos),
                "Non-BE replacement must remove pre-existing pending BE");

        assertTrue(chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE));
        assertEquals(20, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 3, 4));
        assertEquals(25, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 5, 6));
        assertEquals(22, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 7, 8));

        // ThreadingDetector semaphore permits must remain balanced at 1 (no unpaired release leak).
        assertEquals(1, threadingDetectorPermits(chunk.getSection(1)),
                "LevelChunkSection ThreadingDetector permit count must stay balanced at 1");
    }

    @Test
    void setProtoSectionBlocksSkipsHeightmapsWhenRequestedAndMatchesVanillaNpeOnNullEntries() throws Exception {
        ProtoChunk chunk = createProtoChunk(0, 0);
        ProtoSectionPlacer.setProtoSectionBlocks(
                chunk,
                0,
                arraySource(new BlockPos[]{new BlockPos(1, 2, 3)}, new BlockState[]{Blocks.STONE.defaultBlockState()}),
                true);
        assertEquals(Blocks.STONE.defaultBlockState(), chunk.getBlockState(new BlockPos(1, 2, 3)));
        assertFalse(chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE));
        assertEquals(1, threadingDetectorPermits(chunk.getSection(0)));

        // Null BlockPos must throw NullPointerException (matching vanilla) and keep permits balanced.
        assertThrows(NullPointerException.class, () -> ProtoSectionPlacer.setProtoSectionBlocks(
                chunk, 0, arraySource(new BlockPos[]{null}, new BlockState[]{Blocks.STONE.defaultBlockState()}), false));
        assertEquals(1, threadingDetectorPermits(chunk.getSection(0)));
    }

    @Test
    void fillSectionDirectPlacesBedrockClearsBlockEntitiesAndPreservesPermits() throws Exception {
        ProtoChunk chunk = createProtoChunk(1, 1); // world X=[16..31], Z=[16..31]
        // Section 2 => world Y=[32..47]. For SOUTH facing, starter room is X=[13..33], Y=[22..42], Z=[26..46].
        BlockPos filledPos = new BlockPos(18, 45, 20); // above starter Y=42 => filled
        BlockPos starterExcludedPos = new BlockPos(20, 35, 28); // inside SOUTH starter room => excluded

        CompoundTag filledBe = new CompoundTag();
        filledBe.putInt("x", filledPos.getX());
        filledBe.putInt("y", filledPos.getY());
        filledBe.putInt("z", filledPos.getZ());
        filledBe.putString("id", "DUMMY");
        chunk.setBlockEntityNbt(filledBe);

        CompoundTag excludedBe = new CompoundTag();
        excludedBe.putInt("x", starterExcludedPos.getX());
        excludedBe.putInt("y", starterExcludedPos.getY());
        excludedBe.putInt("z", starterExcludedPos.getZ());
        excludedBe.putString("id", "DUMMY");
        chunk.setBlockEntityNbt(excludedBe);

        boolean ok = ProtoSectionPlacer.fillSectionDirect(
                chunk,
                2,
                new BlockPos(16, 32, 16),
                Blocks.BEDROCK.defaultBlockState(),
                Direction.SOUTH,
                true,
                47,
                47,
                (rx, rz) -> null);

        assertTrue(ok);
        assertEquals(Blocks.BEDROCK.defaultBlockState(), chunk.getBlockState(filledPos));
        assertEquals(Blocks.AIR.defaultBlockState(), chunk.getBlockState(starterExcludedPos));
        assertNull(chunk.getBlockEntityNbts().get(filledPos),
                "Filled bedrock coordinate must clear pre-existing BE");
        assertNotNull(chunk.getBlockEntityNbts().get(starterExcludedPos),
                "Excluded starter coordinate must keep pre-existing BE");
        assertEquals(1, threadingDetectorPermits(chunk.getSection(2)));
    }

    @Test
    void concurrentSectionWritesOnSameProtoChunkHaveNoCmeOrCorruptedHeightmaps() throws Exception {
        ProtoChunk chunk = createProtoChunk(0, 0);
        int sections = 4;
        ExecutorService pool = Executors.newFixedThreadPool(sections);
        CountDownLatch startGate = new CountDownLatch(sections);
        try {
            List<Future<List<BlockPos>>> futures = new ArrayList<>();
            for (int s = 0; s < sections; s++) {
                final int sectionIdx = s;
                futures.add(pool.submit(() -> {
                    BlockPos[] positions = new BlockPos[256];
                    BlockState[] states = new BlockState[256];
                    int baseY = sectionIdx * 16;
                    for (int i = 0; i < 256; i++) {
                        int x = i & 15;
                        int z = (i >> 4) & 15;
                        int y = baseY + ((x + z) & 15);
                        positions[i] = new BlockPos(x, y, z);
                        if ((i & 31) == 0) {
                            states[i] = Blocks.CHEST.defaultBlockState();
                        } else if ((i & 31) == 1) {
                            states[i] = Blocks.GLOWSTONE.defaultBlockState();
                        } else {
                            states[i] = Blocks.STONE.defaultBlockState();
                        }
                    }
                    startGate.countDown();
                    assertTrue(startGate.await(5L, TimeUnit.SECONDS));
                    return ProtoSectionPlacer.setProtoSectionBlocks(
                            chunk, sectionIdx, arraySource(positions, states), false);
                }));
            }

            int totalLights = 0;
            for (Future<List<BlockPos>> f : futures) {
                totalLights += f.get(10L, TimeUnit.SECONDS).size();
            }
            assertEquals(sections * 8, totalLights);
            assertEquals(sections * 8, chunk.getBlockEntityNbts().size());
            for (int s = 0; s < sections; s++) {
                assertEquals(1, threadingDetectorPermits(chunk.getSection(s)),
                        "Permits must stay balanced for section " + s);
            }
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int expectedTop = 3 * 16 + ((x + z) & 15);
                    assertEquals(expectedTop, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z),
                            "Heightmap mismatch at (" + x + "," + z + ")");
                }
            }
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5L, TimeUnit.SECONDS));
        }
    }

    @Test
    void zeroCapacityLinkedHashMapMatchesEmptyCopyBehavior() {
        LinkedHashMap<String, String> baseline = new LinkedHashMap<>(new HashMap<>(0));
        LinkedHashMap<String, String> zeroCap = new LinkedHashMap<>(0);

        assertTrue(zeroCap.isEmpty());
        assertEquals(0, zeroCap.size());
        assertTrue(zeroCap.entrySet().isEmpty());
        assertEquals(baseline, zeroCap);

        baseline.put("facing", "north");
        baseline.put("half", "bottom");
        zeroCap.put("facing", "north");
        zeroCap.put("half", "bottom");

        assertEquals(baseline, zeroCap);
        assertEquals(new ArrayList<>(baseline.keySet()), new ArrayList<>(zeroCap.keySet()));

        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("waterlogged", "false");
        extra.put("facing", "east");
        baseline.putAll(extra);
        zeroCap.putAll(extra);

        assertEquals(baseline, zeroCap);
        assertEquals(new ArrayList<>(baseline.entrySet()), new ArrayList<>(zeroCap.entrySet()));
    }

    @Test
    void bedrockFillDirectHonorsEmptyEntitySkipToggleAndStillClearsExistingPendingBlockEntities() {
        boolean previousSkip = ProtoSectionPlacer.isSkipEmptyBedrockEntityClearEnabled();
        boolean previousDiag = VaultGenDiagnostics.isEnabled();
        try {
            VaultGenDiagnostics.resetForTests();
            VaultGenDiagnostics.setEnabled(true);

            // 1. Fresh empty ProtoChunk with toggle ON -> skips Pass 2.
            ProtoSectionPlacer.setSkipEmptyBedrockEntityClear(true);
            ProtoChunk emptyChunkOn = createProtoChunk(0, 0);
            assertTrue(ProtoSectionPlacer.fillSectionDirect(
                    emptyChunkOn, 0, new BlockPos(0, 0, 0), Blocks.BEDROCK.defaultBlockState(),
                    Direction.SOUTH, false, 47, 47, (rx, rz) -> null));
            assertEquals(1L, VaultGenDiagnostics.snapshot().bedrockFillEmptySkips(),
                    "Empty ProtoChunk must skip Pass 2 when optimizeVaultBedrockEmptyEntitySkip is enabled");
            assertEquals(Blocks.BEDROCK.defaultBlockState(), emptyChunkOn.getBlockState(new BlockPos(0, 0, 0)));

            // 2. Fresh empty ProtoChunk with toggle OFF -> runs Pass 2 (no skip).
            ProtoSectionPlacer.setSkipEmptyBedrockEntityClear(false);
            ProtoChunk emptyChunkOff = createProtoChunk(0, 0);
            assertTrue(ProtoSectionPlacer.fillSectionDirect(
                    emptyChunkOff, 0, new BlockPos(0, 0, 0), Blocks.BEDROCK.defaultBlockState(),
                    Direction.SOUTH, false, 47, 47, (rx, rz) -> null));
            assertEquals(1L, VaultGenDiagnostics.snapshot().bedrockFillEmptySkips(),
                    "Disabled toggle must not skip Pass 2");
            assertEquals(Blocks.BEDROCK.defaultBlockState(), emptyChunkOff.getBlockState(new BlockPos(15, 15, 15)));

            // 3. ProtoChunk with a pending block entity NBT and toggle ON -> MUST NOT skip Pass 2.
            ProtoSectionPlacer.setSkipEmptyBedrockEntityClear(true);
            ProtoChunk populatedChunk = createProtoChunk(0, 0);
            BlockPos insidePos = new BlockPos(3, 5, 7);
            BlockPos outsideSectionPos = new BlockPos(3, 20, 7);
            CompoundTag insideTag = new CompoundTag();
            insideTag.putInt("x", insidePos.getX());
            insideTag.putInt("y", insidePos.getY());
            insideTag.putInt("z", insidePos.getZ());
            CompoundTag outsideTag = new CompoundTag();
            outsideTag.putInt("x", outsideSectionPos.getX());
            outsideTag.putInt("y", outsideSectionPos.getY());
            outsideTag.putInt("z", outsideSectionPos.getZ());
            populatedChunk.setBlockEntityNbt(insideTag);
            populatedChunk.setBlockEntityNbt(outsideTag);

            assertTrue(ProtoSectionPlacer.fillSectionDirect(
                    populatedChunk, 0, new BlockPos(0, 0, 0), Blocks.BEDROCK.defaultBlockState(),
                    Direction.SOUTH, false, 47, 47, (rx, rz) -> null));
            assertEquals(1L, VaultGenDiagnostics.snapshot().bedrockFillEmptySkips(),
                    "Populated ProtoChunk must still execute Pass 2");
            assertNull(populatedChunk.getBlockEntityNbt(insidePos),
                    "Pending block entity inside filled section must be cleared");
            assertNotNull(populatedChunk.getBlockEntityNbt(outsideSectionPos),
                    "Pending block entity outside filled section must remain intact");
        } finally {
            VaultGenDiagnostics.resetForTests();
            VaultGenDiagnostics.setEnabled(previousDiag);
            ProtoSectionPlacer.setSkipEmptyBedrockEntityClear(previousSkip);
        }
    }

    @Test
    void hotPathMixinTargetsAndDescriptorsMatchCompiledMixinsAndAllShippedVaultJars() throws Exception {
        ClassNode collectorMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/SectionedTemplateCollectorMixin.class");
        assertMixinTargets(collectorMixin, "iskallia/vault/core/world/template/configured/SectionedTemplate");
        assertRemapFalse(collectorMixin);
        assertTrue(hasInjectTargetMethod(collectorMixin, "createParallelTileCollector"));

        ClassNode blocksMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/BlocksToSectionFastMixin.class");
        assertMixinTargets(blocksMixin, "iskallia/vault/core/world/template/tasks/BlocksToSectionTask");
        assertRemapFalse(blocksMixin);
        assertTrue(hasInjectTargetMethod(blocksMixin, "setBlocks"));

        ClassNode bedrockMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/BedrockFillFastMixin.class");
        assertMixinTargets(bedrockMixin, "iskallia/vault/core/world/generator/BedrockFill");
        assertRemapFalse(bedrockMixin);
        assertTrue(hasInjectTargetMethod(bedrockMixin, "blocksToFill"));
        assertTrue(hasInjectTargetMethod(bedrockMixin, "fillSection"));

        ClassNode propsMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/PartialBlockPropertiesFastMixin.class");
        assertMixinTargets(propsMixin, "iskallia/vault/core/world/data/tile/PartialBlockProperties");
        assertRemapFalse(propsMixin);
        assertTrue(hasInjectTargetMethod(propsMixin, "apply"));
        assertTrue(hasInjectTargetMethod(propsMixin, "empty"));
        assertTrue(hasInjectTargetMethod(propsMixin,
                "copy()Liskallia/vault/core/world/data/tile/PartialBlockProperties;"));

        ClassNode stateMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/PartialBlockStateFastMixin.class");
        assertMixinTargets(stateMixin, "iskallia/vault/core/world/data/tile/PartialBlockState");
        assertRemapFalse(stateMixin);
        assertTrue(hasInjectTargetMethod(stateMixin, "rotate"));
        assertTrue(hasInjectTargetMethod(stateMixin, "mirror"));

        ClassNode prefetchTemplateMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/StructureTemplatePrefetchMixin.class");
        assertMixinTargets(prefetchTemplateMixin, "iskallia/vault/core/world/template/StructureTemplate");
        assertRemapFalse(prefetchTemplateMixin);

        ClassNode roomCachePrefetchMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/RoomCachePrefetchMixin.class");
        assertMixinTargets(roomCachePrefetchMixin, "iskallia/vault/core/vault/RoomCache");
        assertRemapFalse(roomCachePrefetchMixin);
        assertTrue(hasInjectTargetMethod(roomCachePrefetchMixin, "initServer"));

        ClassNode genPoolMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/GeneratorThreadingPoolMixin.class");
        assertMixinTargets(genPoolMixin, "iskallia/vault/core/world/generator/GeneratorThreading");
        assertRemapFalse(genPoolMixin);
        assertTrue(hasInjectTargetMethod(genPoolMixin, "createGeneratorExecutor"));

        List<Path> vaultJars = VaultGenColdStartTest.listShippedVaultJars();
        assertFalse(vaultJars.isEmpty(), "Expected shipped Vault jars in libs/");

        for (Path jarPath : vaultJars) {
            try (JarFile jar = new JarFile(jarPath.toFile())) {
                ClassNode sectionedTemplate = readClassFromJar(
                        jar, "iskallia/vault/core/world/template/configured/SectionedTemplate.class");
                assertTrue(hasMethod(sectionedTemplate, "createParallelTileCollector", "()Ljava/util/stream/Collector;"),
                        "createParallelTileCollector missing in " + jarPath.getFileName());

                ClassNode blocksToSection = readClassFromJar(
                        jar, "iskallia/vault/core/world/template/tasks/BlocksToSectionTask.class");
                assertTrue(hasField(blocksToSection, "chunk", "Lnet/minecraft/world/level/chunk/ChunkAccess;"));
                assertTrue(hasMethod(blocksToSection, "setBlocks", "(ILjava/util/List;Z)Ljava/util/List;"));

                ClassNode bedrockFill = readClassFromJar(
                        jar, "iskallia/vault/core/world/generator/BedrockFill.class");
                boolean hasBlocksToFill = hasMethod(bedrockFill, "blocksToFill",
                        "(Lnet/minecraft/core/BlockPos;Liskallia/vault/core/vault/Vault;)Ljava/util/List;");
                boolean hasFillSection = hasMethod(bedrockFill, "fillSection",
                        "(Lnet/minecraft/world/level/chunk/ProtoChunk;ILnet/minecraft/core/BlockPos;Liskallia/vault/core/vault/Vault;)V");
                assertTrue(hasBlocksToFill || hasFillSection,
                        "BedrockFill must declare either blocksToFill or fillSection in " + jarPath.getFileName());

                ClassNode partialProps = readClassFromJar(
                        jar, "iskallia/vault/core/world/data/tile/PartialBlockProperties.class");
                assertTrue(hasField(partialProps, "properties", "Ljava/util/LinkedHashMap;"));
                assertTrue(hasMethod(partialProps, "apply",
                        "(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;"));
                assertTrue(hasMethod(partialProps, "empty",
                        "()Liskallia/vault/core/world/data/tile/PartialBlockProperties;"));
                assertTrue(hasMethod(partialProps, "copy",
                        "()Liskallia/vault/core/world/data/tile/PartialBlockProperties;"));

                ClassNode partialState = readClassFromJar(
                        jar, "iskallia/vault/core/world/data/tile/PartialBlockState.class");
                assertTrue(hasField(partialState, "block", "Liskallia/vault/core/world/data/tile/PartialBlock;"));
                assertTrue(hasField(partialState, "properties",
                        "Liskallia/vault/core/world/data/tile/PartialBlockProperties;"));
                assertTrue(hasMethod(partialState, "rotate", "(Lnet/minecraft/world/level/block/Rotation;)V"));
                assertTrue(hasMethod(partialState, "mirror", "(Lnet/minecraft/world/level/block/Mirror;)V"));
            }
        }
    }

    private static ProtoChunk createProtoChunk(int chunkX, int chunkZ) {
        ProtoChunk chunk = new ProtoChunk(
                new ChunkPos(chunkX, chunkZ),
                UpgradeData.EMPTY,
                LevelHeightAccessor.create(0, 128),
                BuiltinRegistries.BIOME,
                null);
        chunk.setStatus(ChunkStatus.FEATURES);
        return chunk;
    }

    private static ProtoSectionPlacer.BlockPlacementSource arraySource(BlockPos[] positions, BlockState[] states) {
        return new ProtoSectionPlacer.BlockPlacementSource() {
            @Override
            public int size() {
                return positions.length;
            }

            @Override
            public BlockPos pos(int index) {
                return positions[index];
            }

            @Override
            public BlockState state(int index) {
                return states[index];
            }
        };
    }

    private static int threadingDetectorPermits(LevelChunkSection section) throws ReflectiveOperationException {
        PalettedContainer<BlockState> states = section.getStates();
        Field detectorField = PalettedContainer.class.getDeclaredField("threadingDetector");
        detectorField.setAccessible(true);
        ThreadingDetector detector = (ThreadingDetector) detectorField.get(states);
        Field lockField = ThreadingDetector.class.getDeclaredField("lock");
        lockField.setAccessible(true);
        Semaphore semaphore = (Semaphore) lockField.get(detector);
        return semaphore.availablePermits();
    }

    private static List<BlockPos> collectViaForEach(
            BlockPos offset,
            Direction facing,
            boolean applyLayoutExclusions,
            int cellWidthX,
            int cellWidthZ,
            ProtoSectionPlacer.BedrockFillGeometry.RoomBoundsLookup lookup) {
        List<BlockPos> out = new ArrayList<>(4096);
        ProtoSectionPlacer.BedrockFillGeometry.forEachFilledPosition(
                offset, facing, applyLayoutExclusions, cellWidthX, cellWidthZ, lookup,
                (x, y, z) -> out.add(new BlockPos(x, y, z)));
        return out;
    }

    private static <T> Collector<T, Map<SectionPos, List<T>>, Map<SectionPos, List<T>>> referenceParallelTileCollector(
            Function<? super T, BlockPos> extractor) {
        return Collector.of(
                ConcurrentHashMap::new,
                (sectionMap, tileElement) -> {
                    BlockPos pos = extractor.apply(tileElement);
                    if (pos != null) {
                        SectionPos sectionPosition = SectionPos.of(pos);
                        synchronized (sectionMap) {
                            sectionMap.computeIfAbsent(sectionPosition, key -> new ArrayList<>(4096)).add(tileElement);
                        }
                    }
                },
                (firstMap, secondMap) -> {
                    secondMap.forEach((sectionPosition, elementList) -> firstMap.merge(
                            sectionPosition,
                            elementList,
                            (firstList, secondList) -> {
                                firstList.addAll(secondList);
                                return firstList;
                            }));
                    return firstMap;
                },
                Function.identity(),
                Collector.Characteristics.IDENTITY_FINISH);
    }

    private static List<BlockPos> referenceBedrockPositions(
            BlockPos offset,
            Direction facing,
            boolean applyLayoutExclusions,
            int cellWidthX,
            int cellWidthZ,
            ProtoSectionPlacer.BedrockFillGeometry.RoomBoundsLookup lookup) {
        List<BlockPos> results = new ArrayList<>(4096);
        int minY = 22;
        int maxY = 42;
        int minX;
        int minZ;
        int maxX;
        int maxZ;
        switch (facing) {
            case WEST:
                minX = 0;
                minZ = 13;
                maxX = 20;
                maxZ = 33;
                break;
            case NORTH:
                minX = 13;
                minZ = 0;
                maxX = 33;
                maxZ = 20;
                break;
            case EAST:
                minX = 26;
                minZ = 13;
                maxX = 46;
                maxZ = 33;
                break;
            default:
                minX = 13;
                minZ = 26;
                maxX = 33;
                maxZ = 46;
                break;
        }

        int baseX = offset.getX();
        int baseY = offset.getY();
        int baseZ = offset.getZ();

        if (!applyLayoutExclusions) {
            for (int y = 15; y >= 0; y--) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        results.add(new BlockPos(baseX + x, baseY + y, baseZ + z));
                    }
                }
            }
            return results;
        }

        for (int y = 15; y >= 0; y--) {
            int posY = baseY + y;
            boolean insideStarterY = posY >= minY && posY <= maxY;
            for (int z = 0; z < 16; z++) {
                int posZ = baseZ + z;
                boolean insideStarterZ = posZ >= minZ && posZ <= maxZ;
                for (int x = 0; x < 16; x++) {
                    int posX = baseX + x;
                    if (!insideStarterY || !insideStarterZ || posX < minX || posX > maxX) {
                        int regionX = (posX < 0 ? posX - cellWidthX + 1 : posX) / cellWidthX;
                        int regionZ = (posZ < 0 ? posZ - cellWidthZ + 1 : posZ) / cellWidthZ;
                        BlockPos[] roomBox = lookup.getRoomBoxOrNull(regionX, regionZ);
                        if (roomBox != null) {
                            BlockPos topLeft = roomBox[0];
                            BlockPos bottomRight = roomBox[1];
                            if (posX >= topLeft.getX()
                                    && posX <= bottomRight.getX()
                                    && posY >= bottomRight.getY()
                                    && posY <= topLeft.getY()
                                    && posZ >= topLeft.getZ()
                                    && posZ <= bottomRight.getZ()) {
                                continue;
                            }
                        }
                        results.add(new BlockPos(posX, posY, posZ));
                    }
                }
            }
        }
        return results;
    }

    private static ClassNode readClassFromClasspath(String resource) throws IOException {
        try (InputStream in = VaultGenHotPathTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static ClassNode readClassFromJar(JarFile jar, String entryName) throws IOException {
        JarEntry entry = jar.getJarEntry(entryName);
        assertNotNull(entry, "Missing entry in Vault jar: " + entryName);
        try (InputStream in = jar.getInputStream(entry)) {
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        for (FieldNode field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return true;
            }
        }
        return false;
    }

    private static void assertMixinTargets(ClassNode node, String expectedInternalName) {
        AnnotationNode mixin = findAnnotation(node.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixin, "Missing @Mixin on " + node.name);
        Object value = annotationValue(mixin, "value");
        assertNotNull(value, "Missing @Mixin value on " + node.name);
        @SuppressWarnings("unchecked")
        List<Type> targets = (List<Type>) value;
        assertTrue(targets.stream().anyMatch(t -> expectedInternalName.equals(t.getInternalName())),
                node.name + " must target " + expectedInternalName);
    }

    private static void assertRemapFalse(ClassNode node) {
        AnnotationNode mixin = findAnnotation(node.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixin);
        Object remap = annotationValue(mixin, "remap");
        assertEquals(Boolean.FALSE, remap, node.name + " must specify remap = false");
    }

    private static boolean hasInjectTargetMethod(ClassNode node, String targetMethod) {
        for (MethodNode method : node.methods) {
            AnnotationNode inject = findAnnotation(method.invisibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/Inject;");
            if (inject == null) {
                inject = findAnnotation(method.visibleAnnotations,
                        "Lorg/spongepowered/asm/mixin/injection/Inject;");
            }
            if (inject != null) {
                Object methods = annotationValue(inject, "method");
                if (methods instanceof List<?> list && list.contains(targetMethod)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations, String desc) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (desc.equals(ann.desc)) {
                return ann;
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }
}
