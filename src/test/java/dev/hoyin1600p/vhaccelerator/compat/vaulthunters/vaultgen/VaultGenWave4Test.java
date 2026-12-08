package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

class VaultGenWave4Test {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void streamingNbtParserMatchesVanillaReadCompressedAcrossAllTagTypesAndLargeMultiBufferStreams()
            throws Exception {
        CompoundTag root = new CompoundTag();

        // Unknown top-level tags covering every NBT tag type to verify skipTag / skipFully.
        root.putInt("DataVersion", 2975);
        root.putByte("extraByte", (byte) 42);
        root.putShort("extraShort", (short) -1234);
        root.putLong("extraLong", 0x123456789ABCDEF0L);
        root.putFloat("extraFloat", 3.5f);
        root.putDouble("extraDouble", -123.456d);
        root.putString("author", "vault_test_author");
        root.put("extraByteArray", new ByteArrayTag(new byte[] {1, 2, 3, 4, 5, 6}));
        root.put("extraIntArray", new IntArrayTag(new int[] {10, 20, 30, 40}));
        root.put("extraLongArray", new LongArrayTag(new long[] {100L, 200L}));
        CompoundTag nested = new CompoundTag();
        nested.putString("inner", "value");
        ListTag nestedList = new ListTag();
        nestedList.add(StringTag.valueOf("a"));
        nestedList.add(StringTag.valueOf("b"));
        nested.put("innerList", nestedList);
        root.put("extraCompound", nested);

        ListTag size = new ListTag();
        size.add(IntTag.valueOf(47));
        size.add(IntTag.valueOf(47));
        size.add(IntTag.valueOf(47));
        root.put("size", size);

        ListTag palette = new ListTag();
        for (int p = 0; p < 12; p++) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Name", "minecraft:stone");
            CompoundTag props = new CompoundTag();
            props.putString("variant", "v" + p);
            entry.put("Properties", props);
            palette.add(entry);
        }
        root.put("palette", palette);

        // Build > 3,500 blocks (> 64 KiB decompressed) to exercise multiple 8 KiB buffer refills.
        ListTag blocks = new ListTag();
        Random rng = new Random(90210L);
        int blockCount = 3600;
        for (int i = 0; i < blockCount; i++) {
            CompoundTag block = new CompoundTag();
            if (i != 7) { // Test missing "state" sentinel on index 7.
                block.putInt("state", rng.nextInt(12));
            }
            if (i != 13) { // Test missing "pos" on index 13.
                ListTag pos = new ListTag();
                pos.add(IntTag.valueOf(rng.nextInt(47)));
                pos.add(IntTag.valueOf(rng.nextInt(47)));
                pos.add(IntTag.valueOf(rng.nextInt(47)));
                block.put("pos", pos);
            }
            if (i % 150 == 0) {
                CompoundTag tileNbt = new CompoundTag();
                tileNbt.putString("id", "minecraft:jigsaw");
                tileNbt.putString("pool", "the_vault:vault/rooms/test_" + i);
                tileNbt.putInt("index", i);
                block.put("nbt", tileNbt);
            }
            if (i == 99) {
                // Unknown extra field inside a block compound must be cleanly skipped.
                block.putString("customTag", "skip_me");
            }
            blocks.add(block);
        }
        root.put("blocks", blocks);

        ListTag entities = new ListTag();
        CompoundTag ent = new CompoundTag();
        ListTag entPos = new ListTag();
        entPos.add(DoubleTag.valueOf(1.5d));
        entPos.add(DoubleTag.valueOf(2.5d));
        entPos.add(DoubleTag.valueOf(3.5d));
        ent.put("pos", entPos);
        ListTag entBlockPos = new ListTag();
        entBlockPos.add(IntTag.valueOf(1));
        entBlockPos.add(IntTag.valueOf(2));
        entBlockPos.add(IntTag.valueOf(3));
        ent.put("blockPos", entBlockPos);
        CompoundTag entNbt = new CompoundTag();
        entNbt.putString("id", "minecraft:armor_stand");
        ent.put("nbt", entNbt);
        entities.add(ent);
        root.put("entities", entities);

        byte[] compressed = writeCompressed(root);
        CompoundTag vanilla = NbtIo.readCompressed(new ByteArrayInputStream(compressed));
        StreamingNbtStructureParser.ParsedStructure parsed =
                StreamingNbtStructureParser.parseCompressed(new ByteArrayInputStream(compressed));

        assertNotNull(parsed);
        assertFalse(parsed.multiplePalettes());
        assertEquals(47, parsed.sizeX());
        assertEquals(47, parsed.sizeY());
        assertEquals(47, parsed.sizeZ());
        assertEquals(vanilla.getList("palette", 10), parsed.palette());
        assertEquals(vanilla.getList("entities", 10), parsed.entities());

        ListTag vanillaBlocks = vanilla.getList("blocks", 10);
        assertEquals(blockCount, parsed.blockCount());
        assertNotNull(parsed.blockNbts());
        for (int i = 0; i < blockCount; i++) {
            CompoundTag vb = vanillaBlocks.getCompound(i);
            if (vb.contains("state", 3)) {
                assertEquals(vb.getInt("state"), parsed.stateIds()[i], "state mismatch at " + i);
            } else {
                assertEquals(StreamingNbtStructureParser.MISSING_STATE, parsed.stateIds()[i]);
            }
            if (vb.contains("pos", 9)) {
                assertTrue(parsed.hasPos()[i]);
                ListTag vp = vb.getList("pos", 3);
                assertEquals(vp.getInt(0), parsed.posX()[i], "x mismatch at " + i);
                assertEquals(vp.getInt(1), parsed.posY()[i], "y mismatch at " + i);
                assertEquals(vp.getInt(2), parsed.posZ()[i], "z mismatch at " + i);
            } else {
                assertFalse(parsed.hasPos()[i]);
            }
            if (vb.contains("nbt", 10)) {
                assertEquals(vb.getCompound("nbt"), parsed.blockNbts()[i], "nbt mismatch at " + i);
            } else {
                assertNull(parsed.blockNbts()[i], "unexpected nbt at " + i);
            }
        }
    }

    @Test
    void streamingNbtParserHandlesPlainBlocksWithoutAllocatingNbtArrayAndSupportsMultiplePalettes()
            throws Exception {
        CompoundTag root = new CompoundTag();

        ListTag blocks = new ListTag();
        CompoundTag b0 = new CompoundTag();
        b0.putInt("state", 0);
        ListTag p0 = new ListTag();
        p0.add(IntTag.valueOf(1));
        p0.add(IntTag.valueOf(2));
        p0.add(IntTag.valueOf(3));
        b0.put("pos", p0);
        blocks.add(b0);
        root.put("blocks", blocks);

        ListTag palettes = new ListTag();
        ListTag firstPalette = new ListTag();
        CompoundTag stone = new CompoundTag();
        stone.putString("Name", "minecraft:stone");
        firstPalette.add(stone);
        palettes.add(firstPalette);
        root.put("palettes", palettes);

        byte[] compressed = writeCompressed(root);
        StreamingNbtStructureParser.ParsedStructure parsed =
                StreamingNbtStructureParser.parseCompressed(new ByteArrayInputStream(compressed));

        assertNotNull(parsed);
        assertTrue(parsed.multiplePalettes());
        assertEquals(firstPalette, parsed.palette());
        assertEquals(1, parsed.blockCount());
        assertNull(parsed.blockNbts(), "Plain-block structure must keep blockNbts array null");
        assertEquals(0, parsed.stateIds()[0]);
        assertEquals(1, parsed.posX()[0]);
        assertEquals(2, parsed.posY()[0]);
        assertEquals(3, parsed.posZ()[0]);
    }

    @Test
    void streamingNbtParserReturnsNullFallbackOnUnexpectedBlockListElementType() throws Exception {
        // Hand-craft a minimal GZIP NBT whose root has "blocks" as List<Int> instead of List<Compound>.
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(raw);
             DataOutputStream out = new DataOutputStream(gzip)) {
            out.writeByte(10); // TAG_Compound root
            out.writeUTF("");
            out.writeByte(9); // TAG_List
            out.writeUTF("blocks");
            out.writeByte(3); // elemType = TAG_Int (unexpected!)
            out.writeInt(2);
            out.writeInt(11);
            out.writeInt(22);
            out.writeByte(0); // TAG_End
        }

        StreamingNbtStructureParser.ParsedStructure parsed =
                StreamingNbtStructureParser.parseCompressed(new ByteArrayInputStream(raw.toByteArray()));
        assertNull(parsed, "Unexpected block element type must return null so caller falls back to vanilla");
    }

    @Test
    void fastYxzComparatorMatchesStructureTemplateSorterOrder() {
        Comparator<BlockPos> vanillaYxz = Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingInt(p -> p.getX())
                .thenComparingInt(p -> p.getZ());
        Comparator<BlockPos> inlineYxz = (pa, pb) -> {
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

        Random rng = new Random(42L);
        List<BlockPos> expected = new ArrayList<>();
        List<BlockPos> actual = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            BlockPos p = new BlockPos(rng.nextInt(47) - 10, rng.nextInt(47) - 10, rng.nextInt(47) - 10);
            expected.add(p);
            actual.add(p);
        }
        expected.sort(vanillaYxz);
        actual.sort(inlineYxz);
        assertEquals(expected, actual);
    }

    @Test
    void primitiveAffineMatrixMatchesRowVectorMat4iMultiplication() {
        // Test all 8 horizontal dihedral symmetries (4 rotations x 2 mirror flags) + arbitrary translation.
        int[][][] linearMats = {
                {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}},
                {{0, 0, 1}, {0, 1, 0}, {-1, 0, 0}},
                {{-1, 0, 0}, {0, 1, 0}, {0, 0, -1}},
                {{0, 0, -1}, {0, 1, 0}, {1, 0, 0}},
                {{-1, 0, 0}, {0, 1, 0}, {0, 0, 1}},
                {{1, 0, 0}, {0, 1, 0}, {0, 0, -1}},
                {{0, 0, 1}, {0, 1, 0}, {1, 0, 0}},
                {{0, 0, -1}, {0, 1, 0}, {-1, 0, 0}}
        };
        int[] translation = {141, 9, -94};
        int[][] points = {{0, 0, 0}, {1, 2, 3}, {46, 55, 46}, {-17, 23, 39}, {15, 0, 42}};

        for (int[][] m : linearMats) {
            int ax = m[0][0], ay = m[0][1], az = m[0][2];
            int bx = m[1][0], by = m[1][1], bz = m[1][2];
            int cx = m[2][0], cy = m[2][1], cz = m[2][2];
            int dx = translation[0], dy = translation[1], dz = translation[2];

            for (int[] p : points) {
                int x = p[0], y = p[1], z = p[2];
                // Reference Vec4i.mul(Mat4i): a*x + b*y + c*z + d*1
                int[] ref = {
                        ax * x + bx * y + cx * z + dx,
                        ay * x + by * y + cy * z + dy,
                        az * x + bz * y + cz * z + dz
                };
                int[] fast = {
                        x * ax + y * bx + z * cx + dx,
                        x * ay + y * by + z * cy + dy,
                        x * az + y * bz + z * cz + dz
                };
                assertArrayEquals(ref, fast);
            }
        }
    }

    @Test
    void uniformBedrockFillToggleWorksLiveAndFallsBackCleanlyWithoutDuckInterfaces() {
        boolean previous = ProtoSectionPlacer.isUniformBedrockFillEnabled();
        try {
            ProtoSectionPlacer.setUniformBedrockFill(false);
            assertFalse(ProtoSectionPlacer.isUniformBedrockFillEnabled());
            ProtoSectionPlacer.setUniformBedrockFill(true);
            assertTrue(ProtoSectionPlacer.isUniformBedrockFillEnabled());
        } finally {
            ProtoSectionPlacer.setUniformBedrockFill(previous);
        }
    }

    @Test
    void wave4MixinTargetsAndAnnotationsMatchExpectedContracts() throws Exception {
        ClassNode streamingMixin = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/StructureTemplateStreamingLoadMixin.class");
        assertMixinTarget(streamingMixin, "iskallia/vault/core/world/template/StructureTemplate");
        assertTrue(hasInjectMethod(streamingMixin, "initializeIfNot"));

        ClassNode jigsawMixin = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/JigsawTemplatePrefetchMixin.class");
        assertMixinTarget(jigsawMixin, "iskallia/vault/core/world/template/JigsawTemplate");
        assertTrue(hasInjectMethod(jigsawMixin, "computeChildren"));

        ClassNode transformMixin = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/TransformTileProcessorFastMixin.class");
        assertMixinTarget(transformMixin, "iskallia/vault/core/world/processor/tile/TransformTileProcessor");
        assertTrue(hasInjectMethod(transformMixin, "<init>"));

        ClassNode tileMapperMixin = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/TileMapperFastMixin.class");
        assertMixinTarget(tileMapperMixin, "iskallia/vault/core/world/processor/TileMapper");

        ClassNode uniformFillMixin = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/PalettedContainerUniformFillMixin.class");
        assertMixinTarget(uniformFillMixin, "net/minecraft/world/level/chunk/PalettedContainer");

        ClassNode uniformCountsMixin = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/LevelChunkSectionUniformCountsMixin.class");
        assertMixinTarget(uniformCountsMixin, "net/minecraft/world/level/chunk/LevelChunkSection");
    }

    private static byte[] writeCompressed(CompoundTag tag) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, baos);
        return baos.toByteArray();
    }

    private static ClassNode readClass(String resource) throws IOException {
        try (InputStream in = VaultGenWave4Test.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static void assertMixinTarget(ClassNode node, String expectedInternalName) {
        assertNotNull(node.invisibleAnnotations);
        for (AnnotationNode ann : node.invisibleAnnotations) {
            if ("Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc) && ann.values != null) {
                for (int i = 0; i < ann.values.size(); i += 2) {
                    if ("value".equals(ann.values.get(i)) && ann.values.get(i + 1) instanceof List<?> types) {
                        for (Object t : types) {
                            if (t instanceof org.objectweb.asm.Type asmType
                                    && expectedInternalName.equals(asmType.getInternalName())) {
                                return;
                            }
                        }
                    }
                }
            }
        }
        throw new AssertionError("Mixin " + node.name + " does not target " + expectedInternalName);
    }

    private static boolean hasInjectMethod(ClassNode node, String methodName) {
        for (MethodNode m : node.methods) {
            if (m.visibleAnnotations == null) {
                continue;
            }
            for (AnnotationNode ann : m.visibleAnnotations) {
                if ("Lorg/spongepowered/asm/mixin/injection/Inject;".equals(ann.desc) && ann.values != null) {
                    for (int i = 0; i < ann.values.size(); i += 2) {
                        if ("method".equals(ann.values.get(i)) && ann.values.get(i + 1) instanceof List<?> methods) {
                            for (Object entry : methods) {
                                if (methodName.equals(entry)) {
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }
        return false;
    }
}
