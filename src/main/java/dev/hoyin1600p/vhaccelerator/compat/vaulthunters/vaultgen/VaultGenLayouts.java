package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Exact bytecode-shape and helper-linkage preflight for the {@code vaulthunters.vaultgen}
 * compatibility subgroups.
 *
 * <p>Evaluates each Vault-Gen subsystem independently so a modified Vault method only skips its
 * own subgroup. Guards every replaced or intercepted Vault Hunters method with a normalized
 * instruction-level SHA-256 fingerprint (ignoring line numbers and stack-map frames), accepts
 * reviewed stock and Paradise 3.21.77 shapes (including {@code BlocksToProtoSectionTask.setBlocks}
 * heightmap caching and {@code StructureTemplate.initializeIfNot} lock + {@code jigsawTask}
 * descriptors), requires {@code BedrockFill} to match either the reviewed {@code blocksToFill} or
 * {@code fillSection} variant, and verifies every {@code iskallia/vault/*} class, field, and
 * method referenced by our vaultgen helpers.</p>
 */
public final class VaultGenLayouts {
    public static final String GROUP = "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen";
    public static final String SUBGROUP_TEMPLATE_LOADING = GROUP + ".template_loading";
    public static final String SUBGROUP_STREAMING_NBT = GROUP + ".streaming_nbt";
    public static final String SUBGROUP_PREFETCH = GROUP + ".prefetch";
    public static final String SUBGROUP_GENERATOR_POOL = GROUP + ".generator_pool";
    public static final String SUBGROUP_SECTION_SLICING = GROUP + ".section_slicing";
    public static final String SUBGROUP_SECTION_EVICTION = GROUP + ".section_eviction";
    public static final String SUBGROUP_SECTION_PLACEMENT = GROUP + ".section_placement";
    public static final String SUBGROUP_PARTIAL_BLOCK_STATE = GROUP + ".partial_block_state";
    public static final String SUBGROUP_TILE_MAPPER = GROUP + ".tile_mapper";

    private static final String VAULT_PREFIX = "iskallia/vault/";

    private static final String STRUCTURE_TEMPLATE = "iskallia/vault/core/world/template/StructureTemplate";
    private static final String JIGSAW_METADATA =
            "iskallia/vault/core/world/template/StructureTemplate$JigsawMetadata";
    private static final String LEGACY_SPAWNER_TILES =
            "iskallia/vault/core/vault/wave/LegacySpawnerTiles";
    private static final String MOD_CONFIGS = "iskallia/vault/init/ModConfigs";
    private static final String SECTIONED_TEMPLATE = "iskallia/vault/core/world/template/configured/SectionedTemplate";
    private static final String BLOCKS_TO_SECTION = "iskallia/vault/core/world/template/tasks/BlocksToSectionTask";
    private static final String BLOCKS_TO_PROTO_SECTION =
            "iskallia/vault/core/world/template/tasks/BlocksToProtoSectionTask";
    private static final String BEDROCK_FILL = "iskallia/vault/core/world/generator/BedrockFill";
    private static final String PARTIAL_BLOCK_PROPERTIES =
            "iskallia/vault/core/world/data/tile/PartialBlockProperties";
    private static final String PARTIAL_BLOCK_STATE = "iskallia/vault/core/world/data/tile/PartialBlockState";
    private static final String ROOM_CACHE = "iskallia/vault/core/vault/RoomCache";
    private static final String JIGSAW_TEMPLATE = "iskallia/vault/core/world/template/JigsawTemplate";
    private static final String GENERATOR_THREADING = "iskallia/vault/core/world/generator/GeneratorThreading";
    private static final String OVERFLOW_EXECUTOR = "iskallia/vault/core/world/generator/OverflowExecutor";
    private static final String TRANSFORM_TILE_PROCESSOR =
            "iskallia/vault/core/world/processor/tile/TransformTileProcessor";
    private static final String TILE_MAPPER = "iskallia/vault/core/world/processor/TileMapper";

    private static final Set<String> FP_LOAD_PALETTE_LEGACY = Set.of(
            "3846a9b293cdd4106ba5bd2158d6919bf2b319616266086c89089fa33c3a5c48",
            "3d07d8ab3843421d0fb50d9189d029aa1dbb3e9d6e08ae1d9dcd7269bc335a1b");
    private static final Set<String> FP_LOAD_PALETTE_WITH_LEGACY_SPAWNER = Set.of(
            "fd3f055ec9d2bad75814cc218238e4f433862204c797c9685e297d90fe80a253");
    private static final Set<String> FP_LOAD_PALETTE = union(
            FP_LOAD_PALETTE_LEGACY, FP_LOAD_PALETTE_WITH_LEGACY_SPAWNER);
    private static final Set<String> FP_LEGACY_SPAWNER_UPGRADE = Set.of(
            "3417431391ac6303cf6cc1ffdf87e8f1e85032bc120e9150914996f57c1803c3");
    private static final Set<String> FP_FROM_PALETTE_NBT = Set.of(
            "992364aa428429f7d5f83d925cde17acfe4bf0153d8323bb5544d7765462d616");
    private static final Set<String> FP_DESERIALIZE_NBT = Set.of(
            "7979a9be031db2b41896c9d69d93a8198356084358ab2899dd01ce6912cc30a4",
            "cc4996d072f935c995fc7818673aa15f3fd0127dd2e325a03139b2da2b977b38");
    private static final Set<String> FP_INITIALIZE_IF_NOT = Set.of(
            "de0cb5c8575fcca996f11187977325b3c925dc4ab4000b2d56e85c1c11fc3309",
            "9f9c7ff6e2c480d31969e76c177a30b20728f197c619a7f3ef7eeaff011ad448");
    private static final Set<String> FP_CACHE_TEMPLATES = Set.of(
            "5c6b05491c1866db1b9ccfbfbd14389740cfd13115dbb122832a7682b6a82b2c");
    private static final Set<String> FP_PARALLEL_TILE_COLLECTOR = Set.of(
            "8bad95d45afdb672755b5f16ef934d21197ead7905c9f955d076c4af5150b965",
            "2c3468da83fa6a81cbe12f019f6ae17a68bf909cbad11dc48d9d31fc0c080611");
    private static final Set<String> FP_SECTIONED_PLACE = Set.of(
            "97f806e72417e148a51f29e506a1abb0675c7179b1828c5df28c4a1e364b58a8");
    private static final Set<String> FP_SET_BLOCKS = Set.of(
            "82bad330ba45c2ee294f48a536e8348b61d6eb55f3b02ca58467fac86e2066c2");
    private static final Set<String> FP_PROTO_SET_BLOCKS_ALLOWED = Set.of(
            "65828129eecf9161ba733abb5d8c35b6d261502cdcbda9fbc3fd38f4a9b8ab75");
    private static final Set<String> FP_PROTO_TYPE_SPECIFIC = Set.of(
            "70192a8d98428fcaa9b6ec88f1b00a9c7d5b92bfd04cd917cf0059381d156bfd");
    private static final Set<String> FP_PROTO_UPDATE_HEIGHTMAPS = Set.of(
            "e8e6ed0b420232505d3c5bafe87c9b4d8d10fecf6c353b0a6c5761a11335a3c7",
            "5e813abf116d1860ca1f365aae165d66f347bfbe79a7df96bfab51004f3b0458");
    private static final Set<String> FP_BEDROCK_BLOCKS_TO_FILL = Set.of(
            "1231e87bfef2f5f7c7112c444cccfbc09eb1ba3340a1d5afecbf91cb48f0d189",
            "30634e0ee5fb087808886421aa805e3eec8d587a9aff09e15eed957aad5fb9f7");
    private static final Set<String> FP_BEDROCK_FILL_SECTION = Set.of(
            "38c89278254fec14c9a0a70714114802147c4033fb679e797950474c4c507ffb");
    private static final Set<String> FP_PROPS_APPLY = Set.of(
            "f1058bdf7bb748abfd688da7906a2ce772a8634d104a9efad2addd3473ad024c");
    private static final Set<String> FP_PROPS_EMPTY = Set.of(
            "e8c31701bd235a36de8c2fc242ea4fc073037cddba2715c40daebc4df372d6c6");
    private static final Set<String> FP_PROPS_COPY = Set.of(
            "cd5c2fd39697e63ff7ee8658b3e542524880979a45427e45707efec59fce2953");
    private static final Set<String> FP_STATE_ROTATE = Set.of(
            "677b8e114ac31837d1d40b310f46469ae0bc4264bd50904021c9f93ebf45cd59");
    private static final Set<String> FP_STATE_MIRROR = Set.of(
            "afaacfd35a037235a5ea08de96cd512a3b033ba4e0d5b7ccbf4524bceeb41547");

    private static final List<String> HELPERS_TEMPLATE_LOADING = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/VaultGenExecutors",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/StructureTemplateFastLoader",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/LegacySpawnerTileBridge");
    private static final List<String> HELPERS_STREAMING_NBT = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/StructureTemplateStreamingLoader",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/StructureTemplateOptionalBridge",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/LegacySpawnerTileBridge");
    private static final List<String> HELPERS_PREFETCH = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/RoomCachePrefetcher",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/JigsawTemplatePrefetcher",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/StructureTemplateOptionalBridge");
    private static final List<String> HELPERS_GENERATOR_POOL = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/VaultGenExecutors");
    private static final List<String> HELPERS_SECTION_SLICING = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/SectionedTemplateFastCollector",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/SectionedTemplateFastCollector$VaultPositionExtractor");
    private static final List<String> HELPERS_SECTION_EVICTION = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/SectionedTemplateSectionEvictor");
    private static final List<String> HELPERS_SECTION_PLACEMENT = List.of(
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/VaultSectionFastPlacer",
            "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/vaultgen/VaultSectionFastPlacer$PairListSource");
    private static final List<String> HELPERS_PARTIAL_BLOCK_STATE = List.of(
            "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/PartialBlockStateFastMixin");
    private static final List<String> HELPERS_TILE_MAPPER = List.of(
            "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/TransformTileProcessorFastMixin",
            "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/vaultgen/TileMapperFastMixin");

    private VaultGenLayouts() {
    }

    public static boolean isGroup(String group) {
        return GROUP.equals(group) || (group != null && group.startsWith(GROUP + "."));
    }

    public static List<String> problems(MixinTargetPreflight.ClassLookup lookup) {
        return problems(GROUP, lookup);
    }

    public static List<String> problems(String group, MixinTargetPreflight.ClassLookup lookup) {
        List<String> problems = new ArrayList<>();
        Map<String, ClassNode> cache = new HashMap<>();
        Set<String> checkedMembers = new HashSet<>();
        boolean all = GROUP.equals(group);

        if (all || SUBGROUP_TEMPLATE_LOADING.equals(group)) {
            verifyLoadPaletteShape(lookup, cache, problems, checkedMembers);
            requireSingleCall(lookup, cache, problems,
                    STRUCTURE_TEMPLATE, "<clinit>", "()V",
                    "java/util/concurrent/Executors", "newSingleThreadExecutor",
                    "(Ljava/util/concurrent/ThreadFactory;)Ljava/util/concurrent/ExecutorService;");
            requireMethodFingerprint(lookup, cache, problems,
                    MOD_CONFIGS, "cacheTemplates", "()V",
                    FP_CACHE_TEMPLATES);
            checkVaultField(lookup, cache, problems, checkedMembers, STRUCTURE_TEMPLATE, "path", "Ljava/lang/String;");
            checkVaultField(lookup, cache, problems, checkedMembers, STRUCTURE_TEMPLATE, "tiles", "Ljava/util/Map;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "palette", "Liskallia/vault/core/world/template/StructureTemplate$IdPalette;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "filter", "Liskallia/vault/core/world/data/tile/TilePredicate;");
            verifyHelperVaultReferences(HELPERS_TEMPLATE_LOADING, lookup, cache, problems);
        }

        if (all || SUBGROUP_STREAMING_NBT.equals(group)) {
            verifyLoadPaletteShape(lookup, cache, problems, checkedMembers);
            checkVaultField(lookup, cache, problems, checkedMembers, STRUCTURE_TEMPLATE, "path", "Ljava/lang/String;");
            checkVaultField(lookup, cache, problems, checkedMembers, STRUCTURE_TEMPLATE, "tiles", "Ljava/util/Map;");
            checkVaultField(lookup, cache, problems, checkedMembers, STRUCTURE_TEMPLATE, "entities", "Ljava/util/Map;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "palette", "Liskallia/vault/core/world/template/StructureTemplate$IdPalette;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "size", "Lnet/minecraft/core/Vec3i;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "filter", "Liskallia/vault/core/world/data/tile/TilePredicate;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "initializationTask", "Ljava/util/concurrent/atomic/AtomicReference;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "LAZY_LOADING_EXECUTOR", "Ljava/util/concurrent/ExecutorService;");
            verifyStructureTemplateInitShape(lookup, cache, problems, checkedMembers);
            requireMethodFingerprint(lookup, cache, problems,
                    STRUCTURE_TEMPLATE, "deserializeNBT", "(Lnet/minecraft/nbt/CompoundTag;)V",
                    FP_DESERIALIZE_NBT);
            verifyHelperVaultReferences(HELPERS_STREAMING_NBT, lookup, cache, problems);
        }

        if (all || SUBGROUP_PREFETCH.equals(group)) {
            checkVaultMethod(lookup, cache, problems, checkedMembers,
                    ROOM_CACHE, "initServer",
                    "(Liskallia/vault/core/world/storage/VirtualWorld;Liskallia/vault/core/vault/Vault;)V");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "initializationTask", "Ljava/util/concurrent/atomic/AtomicReference;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "LAZY_LOADING_EXECUTOR", "Ljava/util/concurrent/ExecutorService;");
            verifyStructureTemplateInitShape(lookup, cache, problems, checkedMembers);
            checkVaultField(lookup, cache, problems, checkedMembers,
                    JIGSAW_TEMPLATE, "root", "Liskallia/vault/core/world/template/Template;");
            checkVaultMethod(lookup, cache, problems, checkedMembers,
                    JIGSAW_TEMPLATE, "computeChildren",
                    "(Liskallia/vault/core/Version;ILiskallia/vault/core/random/RandomSource;"
                            + "Liskallia/vault/core/world/template/context/TemplatePoolContext;)"
                            + "Liskallia/vault/core/world/template/JigsawTemplate;");
            verifyHelperVaultReferences(HELPERS_PREFETCH, lookup, cache, problems);
        }

        if (all || SUBGROUP_GENERATOR_POOL.equals(group)) {
            requireSingleCall(lookup, cache, problems,
                    GENERATOR_THREADING, "createGeneratorExecutor", "()Ljava/util/concurrent/ExecutorService;",
                    OVERFLOW_EXECUTOR, "create",
                    "(IIILjava/util/concurrent/ThreadFactory;)Ljava/util/concurrent/ExecutorService;");
            verifyHelperVaultReferences(HELPERS_GENERATOR_POOL, lookup, cache, problems);
        }

        if (all || SUBGROUP_SECTION_SLICING.equals(group)) {
            requireMethodFingerprint(lookup, cache, problems,
                    SECTIONED_TEMPLATE, "createParallelTileCollector", "()Ljava/util/stream/Collector;",
                    FP_PARALLEL_TILE_COLLECTOR);
            verifyHelperVaultReferences(HELPERS_SECTION_SLICING, lookup, cache, problems);
        }

        if (all || SUBGROUP_SECTION_EVICTION.equals(group)) {
            ClassNode sectioned = find(lookup, cache, SECTIONED_TEMPLATE);
            if (sectioned == null) {
                problems.add("missing target class: " + SECTIONED_TEMPLATE);
            } else if (hasDeclaredField(sectioned, "placedSections")) {
                problems.add("SectionedTemplate already ships native placedSections eviction");
            } else {
                requireMethodFingerprint(lookup, cache, problems,
                        SECTIONED_TEMPLATE, "place",
                        "(Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/world/level/ChunkPos;)V",
                        FP_SECTIONED_PLACE);
                verifySectionedTemplateMapReaders(sectioned, problems);
                checkVaultField(lookup, cache, problems, checkedMembers,
                        SECTIONED_TEMPLATE, "baseTemplate",
                        "Liskallia/vault/core/world/template/configured/ConfiguredTemplate;");
            }
            verifyHelperVaultReferences(HELPERS_SECTION_EVICTION, lookup, cache, problems);
        }

        if (all || SUBGROUP_SECTION_PLACEMENT.equals(group)) {
            requireMethodFingerprint(lookup, cache, problems,
                    BLOCKS_TO_SECTION, "setBlocks", "(ILjava/util/List;Z)Ljava/util/List;",
                    FP_SET_BLOCKS);
            requireNoUnexpectedOverride(lookup, cache, problems,
                    BLOCKS_TO_PROTO_SECTION, "setBlocks", "(ILjava/util/List;Z)Ljava/util/List;",
                    FP_PROTO_SET_BLOCKS_ALLOWED);
            requireMethodFingerprint(lookup, cache, problems,
                    BLOCKS_TO_PROTO_SECTION, "typeSpecificStuff",
                    "(ZLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunkSection;Ljava/util/List;)V",
                    FP_PROTO_TYPE_SPECIFIC);
            requireMethodFingerprint(lookup, cache, problems,
                    BLOCKS_TO_PROTO_SECTION, "updateHeightmaps",
                    "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
                    FP_PROTO_UPDATE_HEIGHTMAPS);
            verifyBedrockFill(lookup, cache, problems);
            verifyHelperVaultReferences(HELPERS_SECTION_PLACEMENT, lookup, cache, problems);
        }

        if (all || SUBGROUP_PARTIAL_BLOCK_STATE.equals(group)) {
            requireMethodFingerprint(lookup, cache, problems,
                    PARTIAL_BLOCK_PROPERTIES, "apply",
                    "(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;",
                    FP_PROPS_APPLY);
            requireMethodFingerprint(lookup, cache, problems,
                    PARTIAL_BLOCK_PROPERTIES, "empty",
                    "()Liskallia/vault/core/world/data/tile/PartialBlockProperties;",
                    FP_PROPS_EMPTY);
            requireMethodFingerprint(lookup, cache, problems,
                    PARTIAL_BLOCK_PROPERTIES, "copy",
                    "()Liskallia/vault/core/world/data/tile/PartialBlockProperties;",
                    FP_PROPS_COPY);
            requireMethodFingerprint(lookup, cache, problems,
                    PARTIAL_BLOCK_STATE, "rotate", "(Lnet/minecraft/world/level/block/Rotation;)V",
                    FP_STATE_ROTATE);
            requireMethodFingerprint(lookup, cache, problems,
                    PARTIAL_BLOCK_STATE, "mirror", "(Lnet/minecraft/world/level/block/Mirror;)V",
                    FP_STATE_MIRROR);
            verifyHelperVaultReferences(HELPERS_PARTIAL_BLOCK_STATE, lookup, cache, problems);
        }

        if (all || SUBGROUP_TILE_MAPPER.equals(group)) {
            checkVaultMethod(lookup, cache, problems, checkedMembers,
                    TRANSFORM_TILE_PROCESSOR, "<init>",
                    "(Liskallia/vault/core/util/RotateMirror;Liskallia/vault/core/util/Mat4i;)V");
            checkVaultMethod(lookup, cache, problems, checkedMembers,
                    TRANSFORM_TILE_PROCESSOR, "process",
                    "(Liskallia/vault/core/world/data/tile/PartialTile;"
                            + "Liskallia/vault/core/world/processor/ProcessorContext;)"
                            + "Liskallia/vault/core/world/data/tile/PartialTile;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    TILE_MAPPER, "universalProcessor", "Ljava/util/List;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    TILE_MAPPER, "transformProcessor",
                    "Liskallia/vault/core/world/processor/tile/TransformTileProcessor;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    TILE_MAPPER, "conditionalProcessorsTiered", "[[Ljava/util/List;");
            checkVaultMethod(lookup, cache, problems, checkedMembers,
                    TILE_MAPPER, "mapBlock",
                    "(Liskallia/vault/core/world/data/tile/PartialTile;"
                            + "Liskallia/vault/core/world/processor/ProcessorContext;I)"
                            + "Liskallia/vault/core/world/data/tile/PartialTile;");
            checkVaultMethod(lookup, cache, problems, checkedMembers,
                    TILE_MAPPER, "runUnconditional",
                    "(Liskallia/vault/core/world/data/tile/PartialTile;"
                            + "Liskallia/vault/core/world/processor/ProcessorContext;II)"
                            + "Liskallia/vault/core/world/data/tile/PartialTile;");
            verifyHelperVaultReferences(HELPERS_TILE_MAPPER, lookup, cache, problems);
        }

        return problems;
    }

    public static Map<String, Object> contract() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("contractVersion", 1);
        map.put("modId", "the_vault");
        map.put("supportedVersions", List.of(
                "any Vault Hunters 1.18.2 build matching the reviewed vault-gen method fingerprints "
                        + "(reviewed: 20.0.3-remastered through 22.0.1-remastered.7271, 3.21.5 through 3.22.1, "
                        + "and Paradise 3.21.77 custom Vault-Gen shapes)"));
        map.put("setting", "compatibility.optimizeVaultGeneration");
        map.put("settingDefault", true);
        map.put("sides", List.of("CLIENT", "DEDICATED_SERVER"));
        map.put("selection", "known discovery, the_vault presence, common master, setting enabled, Compare Mode off, "
                + "per-subgroup preflight + normalized method fingerprints + helper bytecode linkage");
        map.put("activation", "independent per-target confirmation; startup targets activate immediately while "
                + "lazy vault-entry targets load on first vault");
        map.put("injectionSites", List.of(
                "StructureTemplate.<clinit> Executors.newSingleThreadExecutor redirect & loadPalette HEAD",
                "StructureTemplate.initializeIfNot HEAD streaming binary .nbt loader (with optional jigsawTask bridge)",
                "StructureTemplate non-blocking vha$prefetchAsync duck method (lock-aware on custom builds)",
                "RoomCache.initServer HEAD async room-template prefetch",
                "JigsawTemplate.computeChildren HEAD zero-RNG-drift small-pool child prefetch",
                "GeneratorThreading.createGeneratorExecutor RETURN pool core scaling",
                "ModConfigs.cacheTemplates HEAD",
                "SectionedTemplate.createParallelTileCollector HEAD",
                "SectionedTemplate.place Map.get redirect (section eviction) & optional placeChunkOnCallingThread guard",
                "BlocksToSectionTask.setBlocks HEAD (exact ProtoChunk.class only)",
                "BedrockFill.blocksToFill OR BedrockFill.fillSection HEAD + O(1) uniform fill",
                "PartialBlockProperties.apply/empty/copy HEAD",
                "PartialBlockState.rotate/mirror HEAD",
                "TransformTileProcessor.<init> RETURN & process HEAD primitive matrix transform",
                "TileMapper.mapBlock HEAD fast conditional/universal dispatch"));
        return map;
    }

    private static void verifyLoadPaletteShape(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            Set<String> checkedMembers) {
        String key = STRUCTURE_TEMPLATE + ".loadPalette(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V#shape";
        if (!checkedMembers.add(key)) {
            return;
        }
        ClassNode node = find(lookup, cache, STRUCTURE_TEMPLATE);
        if (node == null) {
            problems.add("missing target class: " + STRUCTURE_TEMPLATE);
            return;
        }
        MethodNode method = findDeclaredMethod(
                node, "loadPalette", "(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V");
        if (method == null) {
            problems.add("missing reviewed method: " + STRUCTURE_TEMPLATE
                    + ".loadPalette(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V");
            return;
        }
        String fp = fingerprint(method);
        if (!FP_LOAD_PALETTE.contains(fp)) {
            problems.add("reviewed method bytecode changed: " + STRUCTURE_TEMPLATE
                    + ".loadPalette(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V");
            return;
        }
        if (FP_LOAD_PALETTE_WITH_LEGACY_SPAWNER.contains(fp)) {
            requireMethodFingerprint(lookup, cache, problems,
                    LEGACY_SPAWNER_TILES, "upgrade",
                    "(Liskallia/vault/core/world/data/tile/PartialTile;)Liskallia/vault/core/world/data/tile/PartialTile;",
                    FP_LEGACY_SPAWNER_UPGRADE);
        } else if (FP_LOAD_PALETTE_LEGACY.contains(fp) && find(lookup, cache, LEGACY_SPAWNER_TILES) != null) {
            problems.add("unreviewed hybrid: LegacySpawnerTiles present but loadPalette does not call it");
        }
        requireMethodFingerprint(lookup, cache, problems,
                STRUCTURE_TEMPLATE, "fromPaletteNBT",
                "(Lnet/minecraft/nbt/CompoundTag;Ljava/util/function/Function;)Liskallia/vault/core/world/data/tile/PartialTile;",
                FP_FROM_PALETTE_NBT);
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        Set<String> merged = new HashSet<>(first.size() + second.size());
        merged.addAll(first);
        merged.addAll(second);
        return Set.copyOf(merged);
    }

    private static void verifyStructureTemplateInitShape(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            Set<String> checkedMembers) {
        String key = STRUCTURE_TEMPLATE + ".initializeIfNot()V#shape";
        if (!checkedMembers.add(key)) {
            return;
        }
        requireMethodFingerprint(lookup, cache, problems,
                STRUCTURE_TEMPLATE, "initializeIfNot", "()V", FP_INITIALIZE_IF_NOT);
        ClassNode template = find(lookup, cache, STRUCTURE_TEMPLATE);
        if (template == null) {
            return;
        }
        boolean hasLock = hasDeclaredField(template, "initializationLock");
        boolean hasJigsawTask = hasDeclaredField(template, "jigsawTask");
        if (hasLock || hasJigsawTask) {
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "initializationLock", "Ljava/lang/Object;");
            checkVaultField(lookup, cache, problems, checkedMembers,
                    STRUCTURE_TEMPLATE, "jigsawTask", "Ljava/util/concurrent/CompletableFuture;");
            ClassNode metadata = find(lookup, cache, JIGSAW_METADATA);
            if (metadata == null) {
                problems.add("missing target class: " + JIGSAW_METADATA);
            } else {
                checkVaultField(lookup, cache, problems, checkedMembers,
                        JIGSAW_METADATA, "source", "[B");
            }
        }
    }

    private static void verifySectionedTemplateMapReaders(ClassNode sectioned, List<String> problems) {
        int placeMapGets = 0;
        for (MethodNode method : sectioned.methods) {
            int mapGets = 0;
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode mi
                        && "java/util/Map".equals(mi.owner)
                        && "get".equals(mi.name)
                        && "(Ljava/lang/Object;)Ljava/lang/Object;".equals(mi.desc)) {
                    mapGets++;
                }
            }
            if ("place".equals(method.name)) {
                placeMapGets += mapGets;
            } else if ("placeChunkOnCallingThread".equals(method.name)) {
                if (mapGets > 1) {
                    problems.add("SectionedTemplate.placeChunkOnCallingThread has multiple Map.get calls: " + mapGets);
                }
            } else if (mapGets > 0) {
                problems.add("unreviewed SectionedTemplate Map.get reader: " + method.name + method.desc);
            }
        }
        if (placeMapGets != 1) {
            problems.add("SectionedTemplate.place expected 1 Map.get call, found " + placeMapGets);
        }
    }

    private static void verifyBedrockFill(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems) {
        ClassNode bedrockFill = find(lookup, cache, BEDROCK_FILL);
        if (bedrockFill == null) {
            problems.add("missing target class: " + BEDROCK_FILL);
            return;
        }
        MethodNode blocksToFill = findDeclaredMethod(bedrockFill, "blocksToFill",
                "(Lnet/minecraft/core/BlockPos;Liskallia/vault/core/vault/Vault;)Ljava/util/List;");
        MethodNode fillSection = findDeclaredMethod(bedrockFill, "fillSection",
                "(Lnet/minecraft/world/level/chunk/ProtoChunk;ILnet/minecraft/core/BlockPos;Liskallia/vault/core/vault/Vault;)V");
        if (blocksToFill == null && fillSection == null) {
            problems.add("BedrockFill declares neither blocksToFill nor fillSection");
            return;
        }
        if (blocksToFill != null && !FP_BEDROCK_BLOCKS_TO_FILL.contains(fingerprint(blocksToFill))) {
            problems.add("reviewed method bytecode changed: " + BEDROCK_FILL + ".blocksToFill");
        }
        if (fillSection != null && !FP_BEDROCK_FILL_SECTION.contains(fingerprint(fillSection))) {
            problems.add("reviewed method bytecode changed: " + BEDROCK_FILL + ".fillSection");
        }
    }

    private static void verifyHelperVaultReferences(
            List<String> helperClasses,
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems) {
        Set<String> checkedClasses = new HashSet<>();
        Set<String> checkedFields = new HashSet<>();
        Set<String> checkedMethods = new HashSet<>();

        for (String helperName : helperClasses) {
            ClassNode helper = find(lookup, cache, helperName);
            if (helper == null) {
                problems.add("helper bytecode unavailable: " + helperName);
                continue;
            }
            for (MethodNode method : helper.methods) {
                for (AbstractInsnNode insn : method.instructions) {
                    if (insn instanceof TypeInsnNode typeInsn && typeInsn.desc.startsWith(VAULT_PREFIX)) {
                        checkVaultClass(lookup, cache, problems, checkedClasses, typeInsn.desc);
                    } else if (insn instanceof FieldInsnNode fieldInsn && fieldInsn.owner.startsWith(VAULT_PREFIX)) {
                        checkVaultField(lookup, cache, problems, checkedFields,
                                fieldInsn.owner, fieldInsn.name, fieldInsn.desc);
                    } else if (insn instanceof MethodInsnNode methodInsn && methodInsn.owner.startsWith(VAULT_PREFIX)) {
                        checkVaultMethod(lookup, cache, problems, checkedMethods,
                                methodInsn.owner, methodInsn.name, methodInsn.desc);
                    } else if (insn instanceof InvokeDynamicInsnNode indy && indy.bsmArgs != null) {
                        for (Object arg : indy.bsmArgs) {
                            if (arg instanceof Handle handle && handle.getOwner().startsWith(VAULT_PREFIX)) {
                                if (handle.getTag() >= Opcodes.H_INVOKEVIRTUAL) {
                                    checkVaultMethod(lookup, cache, problems, checkedMethods,
                                            handle.getOwner(), handle.getName(), handle.getDesc());
                                } else {
                                    checkVaultField(lookup, cache, problems, checkedFields,
                                            handle.getOwner(), handle.getName(), handle.getDesc());
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void checkVaultClass(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            Set<String> checked,
            String owner) {
        if (!checked.add(owner)) {
            return;
        }
        if (find(lookup, cache, owner) == null) {
            problems.add("required Vault class missing: " + owner);
        }
    }

    private static void checkVaultField(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            Set<String> checked,
            String owner,
            String name,
            String desc) {
        String key = owner + "." + name + ":" + desc;
        if (!checked.add(key)) {
            return;
        }
        if (!hasFieldInHierarchy(lookup, cache, owner, name, desc)) {
            problems.add("required Vault field missing: " + key);
        }
    }

    private static void checkVaultMethod(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            Set<String> checked,
            String owner,
            String name,
            String desc) {
        String key = owner + "." + name + desc;
        if (!checked.add(key)) {
            return;
        }
        if (!hasMethodInHierarchy(lookup, cache, owner, name, desc)) {
            problems.add("required Vault method missing: " + key);
        }
    }

    private static boolean hasFieldInHierarchy(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            String startOwner,
            String name,
            String desc) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(startOwner);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            ClassNode node = find(lookup, cache, current);
            if (node == null) {
                continue;
            }
            for (var field : node.fields) {
                if (field.name.equals(name) && field.desc.equals(desc)) {
                    return true;
                }
            }
            if (node.superName != null && !node.superName.equals("java/lang/Object")) {
                queue.add(node.superName);
            }
            if (node.interfaces != null) {
                queue.addAll(node.interfaces);
            }
        }
        return false;
    }

    private static boolean hasMethodInHierarchy(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            String startOwner,
            String name,
            String desc) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(startOwner);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            ClassNode node = find(lookup, cache, current);
            if (node == null) {
                continue;
            }
            if (findDeclaredMethod(node, name, desc) != null) {
                return true;
            }
            if (node.superName != null && !node.superName.equals("java/lang/Object")) {
                queue.add(node.superName);
            }
            if (node.interfaces != null) {
                queue.addAll(node.interfaces);
            }
        }
        return false;
    }

    private static void requireMethodFingerprint(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            String owner,
            String name,
            String desc,
            Set<String> allowedFingerprints) {
        ClassNode node = find(lookup, cache, owner);
        if (node == null) {
            problems.add("missing target class: " + owner);
            return;
        }
        MethodNode method = findDeclaredMethod(node, name, desc);
        if (method == null) {
            problems.add("missing reviewed method: " + owner + "." + name + desc);
            return;
        }
        if (!allowedFingerprints.contains(fingerprint(method))) {
            problems.add("reviewed method bytecode changed: " + owner + "." + name + desc);
        }
    }

    private static void requireNoUnexpectedOverride(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            String owner,
            String name,
            String desc,
            Set<String> allowedOverrideFingerprints) {
        ClassNode node = find(lookup, cache, owner);
        if (node == null) {
            problems.add("missing target class: " + owner);
            return;
        }
        MethodNode method = findDeclaredMethod(node, name, desc);
        if (method != null && !allowedOverrideFingerprints.contains(fingerprint(method))) {
            problems.add("unexpected override: " + owner + "." + name + desc);
        }
    }

    private static boolean hasDeclaredField(ClassNode node, String name) {
        if (node.fields == null) {
            return false;
        }
        for (var field : node.fields) {
            if (name.equals(field.name)) {
                return true;
            }
        }
        return false;
    }

    private static void requireSingleCall(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            List<String> problems,
            String owner,
            String methodName,
            String methodDesc,
            String callOwner,
            String callName,
            String callDesc) {
        ClassNode node = find(lookup, cache, owner);
        if (node == null) {
            problems.add("missing target class: " + owner);
            return;
        }
        MethodNode method = findDeclaredMethod(node, methodName, methodDesc);
        if (method == null) {
            problems.add("missing reviewed method: " + owner + "." + methodName + methodDesc);
            return;
        }
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.owner.equals(callOwner)
                    && call.name.equals(callName)
                    && call.desc.equals(callDesc)) {
                count++;
            }
        }
        if (count != 1) {
            problems.add("expected 1 call to " + callOwner + "." + callName + " in "
                    + owner + "." + methodName + ", found " + count);
        }
    }

    private static MethodNode findDeclaredMethod(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static ClassNode find(
            MixinTargetPreflight.ClassLookup lookup,
            Map<String, ClassNode> cache,
            String internalName) {
        if (cache.containsKey(internalName)) {
            return cache.get(internalName);
        }
        ClassNode resolved;
        try {
            resolved = lookup.find(internalName);
        } catch (Exception | LinkageError unavailable) {
            resolved = null;
        }
        cache.put(internalName, resolved);
        return resolved;
    }

    static String fingerprint(MethodNode method) {
        MethodNode copy = new MethodNode(
                method.access,
                method.name,
                method.desc,
                null,
                method.exceptions == null ? null : method.exceptions.toArray(String[]::new));
        method.accept(copy);
        copy.visibleAnnotations = null;
        copy.invisibleAnnotations = null;
        copy.localVariables = null;
        copy.visibleLocalVariableAnnotations = null;
        copy.invisibleLocalVariableAnnotations = null;
        for (AbstractInsnNode instruction : copy.instructions.toArray()) {
            if (instruction instanceof FrameNode || instruction instanceof LineNumberNode) {
                copy.instructions.remove(instruction);
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "FingerprintHolder", null, "java/lang/Object", null);
        copy.accept(writer);
        writer.visitEnd();
        return digest(writer.toByteArray());
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException failure) {
            throw new AssertionError(failure);
        }
    }
}
