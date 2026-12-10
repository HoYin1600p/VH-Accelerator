package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.CompatMixinGroups;
import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenLayouts;
import dev.hoyin1600p.vhaccelerator.config.ServerSettingCatalog;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

class VaultGenGateTest {
    private static final String PREFIX = "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen.";
    private static final String STRUCTURE_TEMPLATE = PREFIX + "StructureTemplateLazyLoadMixin";
    private static final String STRUCTURE_TEMPLATE_STREAMING = PREFIX + "StructureTemplateStreamingLoadMixin";
    private static final String STRUCTURE_TEMPLATE_PREFETCH = PREFIX + "StructureTemplatePrefetchMixin";
    private static final String ROOM_CACHE_PREFETCH = PREFIX + "RoomCachePrefetchMixin";
    private static final String JIGSAW_PREFETCH = PREFIX + "JigsawTemplatePrefetchMixin";
    private static final String GENERATOR_POOL = PREFIX + "GeneratorThreadingPoolMixin";
    private static final String MOD_CONFIGS = PREFIX + "ModConfigsParallelCacheMixin";
    private static final String SECTIONED_TEMPLATE = PREFIX + "SectionedTemplateCollectorMixin";
    private static final String SECTIONED_EVICTION = PREFIX + "SectionedTemplatePlaceEvictionMixin";
    private static final String BLOCKS_TO_SECTION = PREFIX + "BlocksToSectionFastMixin";
    private static final String BEDROCK_FILL = PREFIX + "BedrockFillFastMixin";
    private static final String UNIFORM_FILL = PREFIX + "PalettedContainerUniformFillMixin";
    private static final String UNIFORM_COUNTS = PREFIX + "LevelChunkSectionUniformCountsMixin";
    private static final String PARTIAL_PROPS = PREFIX + "PartialBlockPropertiesFastMixin";
    private static final String PARTIAL_STATE = PREFIX + "PartialBlockStateFastMixin";
    private static final String TRANSFORM_TILE = PREFIX + "TransformTileProcessorFastMixin";
    private static final String TILE_MAPPER = PREFIX + "TileMapperFastMixin";

    private static final List<String> VAULTGEN_MIXINS = List.of(
            STRUCTURE_TEMPLATE,
            STRUCTURE_TEMPLATE_STREAMING,
            STRUCTURE_TEMPLATE_PREFETCH,
            ROOM_CACHE_PREFETCH,
            JIGSAW_PREFETCH,
            GENERATOR_POOL,
            MOD_CONFIGS,
            SECTIONED_TEMPLATE,
            SECTIONED_EVICTION,
            BLOCKS_TO_SECTION,
            BEDROCK_FILL,
            UNIFORM_FILL,
            UNIFORM_COUNTS,
            PARTIAL_PROPS,
            PARTIAL_STATE,
            TRANSFORM_TILE,
            TILE_MAPPER
    );

    private static final GateInputs UNUSED_INPUTS = (GateInputs) Proxy.newProxyInstance(
            GateInputs.class.getClassLoader(),
            new Class<?>[] {GateInputs.class},
            (proxy, method, args) -> {
                throw new AssertionError("Unexpected gate input: " + method.getName());
            }
    );

    private static GateFactsBuilder baseline(boolean physicalClient) {
        GateFactsBuilder b = new GateFactsBuilder();
        b.physicalClient = physicalClient;
        b.modListKnown = true;
        b.vaultHuntersLoaded = true;
        b.commonMasterEnabled = true;
        b.optimizeVaultGeneration = true;
        b.optimizeVaultTemplateLoading = true;
        b.optimizeVaultStreamingNbtLoad = true;
        b.optimizeVaultRoomCachePrefetch = true;
        b.optimizeVaultJigsawPrefetch = true;
        b.optimizeVaultGeneratorPool = true;
        b.optimizeVaultSectionSlicing = true;
        b.optimizeVaultSectionEviction = true;
        b.optimizeVaultSectionPlacement = true;
        b.optimizeVaultPartialBlockState = true;
        b.optimizeVaultTileMapper = true;
        return b;
    }

    @Test
    void appliesOnBothSidesWhenVaultPresentAndEnabled() {
        for (boolean client : new boolean[] {true, false}) {
            MixinGateRules rules = new MixinGateRules(baseline(client).build(), UNUSED_INPUTS);
            for (String mixin : VAULTGEN_MIXINS) {
                assertTrue(rules.shouldApply(mixin),
                        "Expected apply on client=" + client + " for " + mixin);
            }
        }
    }

    @Test
    void skipsWhenVaultAbsent() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder facts = baseline(client);
            facts.vaultHuntersLoaded = false;
            assertAllBlocked(facts);
        }
    }

    @Test
    void skipsAllWhenMasterOptimizeVaultGenerationDisabled() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder facts = baseline(client);
            facts.optimizeVaultGeneration = false;
            assertAllBlocked(facts);
        }
    }

    @Test
    void eachAbbaSubSwitchIndependentlyDisablesOnlyItsOwnMixins() {
        assertOnlyBlocked(b -> b.optimizeVaultTemplateLoading = false, Set.of(STRUCTURE_TEMPLATE, MOD_CONFIGS));
        assertOnlyBlocked(b -> b.optimizeVaultStreamingNbtLoad = false, Set.of(STRUCTURE_TEMPLATE_STREAMING));
        // StructureTemplatePrefetchMixin stays active while either RoomCache or Jigsaw prefetch is ON.
        assertOnlyBlocked(b -> b.optimizeVaultRoomCachePrefetch = false, Set.of(ROOM_CACHE_PREFETCH));
        assertOnlyBlocked(b -> b.optimizeVaultJigsawPrefetch = false, Set.of(JIGSAW_PREFETCH));
        assertOnlyBlocked(b -> {
            b.optimizeVaultRoomCachePrefetch = false;
            b.optimizeVaultJigsawPrefetch = false;
        }, Set.of(STRUCTURE_TEMPLATE_PREFETCH, ROOM_CACHE_PREFETCH, JIGSAW_PREFETCH));
        assertOnlyBlocked(b -> b.optimizeVaultGeneratorPool = false, Set.of(GENERATOR_POOL));
        assertOnlyBlocked(b -> b.optimizeVaultSectionSlicing = false, Set.of(SECTIONED_TEMPLATE));
        assertOnlyBlocked(b -> b.optimizeVaultSectionEviction = false, Set.of(SECTIONED_EVICTION));
        assertOnlyBlocked(b -> b.optimizeVaultSectionPlacement = false,
                Set.of(BLOCKS_TO_SECTION, BEDROCK_FILL, UNIFORM_FILL, UNIFORM_COUNTS));
        assertOnlyBlocked(b -> b.optimizeVaultPartialBlockState = false, Set.of(PARTIAL_PROPS, PARTIAL_STATE));
        assertOnlyBlocked(b -> b.optimizeVaultTileMapper = false, Set.of(TRANSFORM_TILE, TILE_MAPPER));
    }

    @Test
    void skipsWhenCommonMasterDisabledOrCompareModeEnabled() {
        assertFalse(GateFactsDiscovery.resolveOptimizeVaultGeneration(true, true, true),
                "Compare Mode must disable optimizeVaultGeneration");
        assertFalse(GateFactsDiscovery.resolveOptimizeVaultGeneration(false, false, true),
                "Disabled common master must disable optimizeVaultGeneration");
        assertFalse(GateFactsDiscovery.resolveOptimizeVaultGeneration(false, true, false),
                "Disabled setting must disable optimizeVaultGeneration");
        assertTrue(GateFactsDiscovery.resolveOptimizeVaultGeneration(false, true, true),
                "Enabled setting with Compare Mode off and common master on must enable optimizeVaultGeneration");

        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder noMaster = baseline(client);
            noMaster.commonMasterEnabled = false;
            assertAllBlocked(noMaster);

            GateFactsBuilder compareMode = baseline(client);
            compareMode.commonMasterEnabled = false;
            compareMode.optimizeVaultGeneration = false;
            assertAllBlocked(compareMode);
        }
    }

    @Test
    void skipsWhenModDiscoveryUnknownOrFailed() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder unknown = baseline(client);
            unknown.modListKnown = false;
            assertAllBlocked(unknown);

            GateFactsBuilder failed = baseline(client);
            failed.modDiscoveryFailed = true;
            assertAllBlocked(failed);
        }
    }

    @Test
    void configCatalogAndDiagnosticsMatchRestartRequiredCommonDefaultOn() {
        List<String> keys = List.of(
                "optimizeVaultGeneration",
                "optimizeVaultTemplateLoading",
                "optimizeVaultStreamingNbtLoad",
                "optimizeVaultRoomCachePrefetch",
                "optimizeVaultJigsawPrefetch",
                "optimizeVaultGeneratorPool",
                "optimizeVaultSectionSlicing",
                "optimizeVaultSectionEviction",
                "optimizeVaultSectionPlacement",
                "optimizeVaultPartialBlockState",
                "optimizeVaultTileMapper"
        );
        GateFacts facts = baseline(false).build();
        for (String id : keys) {
            ForgeConfigSpec.ValueSpec spec = VHAcceleratorConfig.COMMON_SPEC.getSpec()
                    .get(List.of("compatibility", id));
            assertNotNull(spec, "compatibility." + id + " spec missing");
            assertEquals(Boolean.TRUE, spec.getDefault(), "compatibility." + id + " default must be true");

            ServerSettingCatalog.Entry entry = ServerSettingCatalog.find("compatibility." + id);
            assertNotNull(entry, "ServerSettingCatalog entry missing for " + id);
            assertEquals("vault", entry.category());
            assertTrue(entry.restartRequired());
            assertEquals(Boolean.TRUE, facts.diagnosticFacts().get(id));
        }

        ForgeConfigSpec.ValueSpec emptySkipSpec = VHAcceleratorConfig.COMMON_SPEC.getSpec()
                .get(List.of("compatibility", "optimizeVaultBedrockEmptyEntitySkip"));
        assertNotNull(emptySkipSpec, "compatibility.optimizeVaultBedrockEmptyEntitySkip spec missing");
        assertEquals(Boolean.TRUE, emptySkipSpec.getDefault());
        ServerSettingCatalog.Entry emptySkipEntry = ServerSettingCatalog.find(
                "compatibility.optimizeVaultBedrockEmptyEntitySkip");
        assertNotNull(emptySkipEntry, "ServerSettingCatalog entry missing for optimizeVaultBedrockEmptyEntitySkip");
        assertEquals("vault", emptySkipEntry.category());
        assertFalse(emptySkipEntry.restartRequired());

        ForgeConfigSpec.ValueSpec uniformFillSpec = VHAcceleratorConfig.COMMON_SPEC.getSpec()
                .get(List.of("compatibility", "optimizeVaultUniformBedrockFill"));
        assertNotNull(uniformFillSpec, "compatibility.optimizeVaultUniformBedrockFill spec missing");
        assertEquals(Boolean.TRUE, uniformFillSpec.getDefault());
        ServerSettingCatalog.Entry uniformFillEntry = ServerSettingCatalog.find(
                "compatibility.optimizeVaultUniformBedrockFill");
        assertNotNull(uniformFillEntry, "ServerSettingCatalog entry missing for optimizeVaultUniformBedrockFill");
        assertEquals("vault", uniformFillEntry.category());
        assertFalse(uniformFillEntry.restartRequired());

        ForgeConfigSpec.ValueSpec timersSpec = VHAcceleratorConfig.COMMON_SPEC.getSpec()
                .get(List.of("diagnostics", "vaultGenTimers"));
        assertNotNull(timersSpec, "diagnostics.vaultGenTimers spec missing");
        assertEquals(Boolean.FALSE, timersSpec.getDefault());
        ServerSettingCatalog.Entry timersEntry = ServerSettingCatalog.find("diagnostics.vaultGenTimers");
        assertNotNull(timersEntry, "ServerSettingCatalog entry missing for vaultGenTimers");
        assertEquals("diagnostics", timersEntry.category());
        assertFalse(timersEntry.restartRequired());

        ForgeConfigSpec.ValueSpec fastFirstUseSpec = VHAcceleratorConfig.COMMON_SPEC.getSpec()
                .get(List.of("diagnostics", "fastCompatFirstUseCheck"));
        assertNotNull(fastFirstUseSpec, "diagnostics.fastCompatFirstUseCheck spec missing");
        assertEquals(Boolean.TRUE, fastFirstUseSpec.getDefault());
        ServerSettingCatalog.Entry fastFirstUseEntry = ServerSettingCatalog.find("diagnostics.fastCompatFirstUseCheck");
        assertNotNull(fastFirstUseEntry, "ServerSettingCatalog entry missing for fastCompatFirstUseCheck");
        assertEquals("diagnostics", fastFirstUseEntry.category());
        assertFalse(fastFirstUseEntry.restartRequired());
    }

    @Test
    void debugStartupWithUnloadedLazyVaultEntryTargetsRemainsValidAndChecksOwnTarget() throws Exception {
        Path shippedVaultJar;
        try (Stream<Path> files = Files.list(Path.of("libs"))) {
            shippedVaultJar = files
                    .filter(p -> p.getFileName().toString().startsWith("the_vault-")
                            && p.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .findFirst()
                    .orElseThrow();
        }
        try (JarFile jar = new JarFile(shippedVaultJar.toFile())) {
            MixinTargetPreflight.ClassLookup lookup = internalName -> {
                JarEntry entry = jar.getJarEntry(internalName + ".class");
                if (entry != null) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        ClassNode node = new ClassNode();
                        new ClassReader(in).accept(node, 0);
                        return node;
                    }
                }
                try (InputStream in = VaultGenGateTest.class.getClassLoader()
                        .getResourceAsStream(internalName + ".class")) {
                    if (in == null) {
                        return null;
                    }
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, 0);
                    return node;
                }
            };

            CompatMixinGroups groups = new CompatMixinGroups(VAULTGEN_MIXINS, (target, mixin) -> true, lookup);
            groups.publishDiagnostics(Map.of("physicalSide", "DEDICATED_SERVER", "debug", true));

            for (String mixin : VAULTGEN_MIXINS) {
                assertTrue(groups.allows(mixin), "Whole-group preflight must allow " + mixin);
            }

            // Simulate server boot: startup mixins apply and run during ModConfigs.register(),
            // while lazy vault-entry targets (SectionedTemplate, BlocksToSectionTask, BedrockFill)
            // have not yet been classloaded.
            groups.applied(PARTIAL_PROPS, "iskallia.vault.core.world.data.tile.PartialBlockProperties");
            groups.applied(PARTIAL_STATE, "iskallia.vault.core.world.data.tile.PartialBlockState");
            groups.applied(STRUCTURE_TEMPLATE, "iskallia.vault.core.world.template.StructureTemplate");
            groups.applied(MOD_CONFIGS, "iskallia.vault.init.ModConfigs");

            CompatMixinGroups.recordFirstUse(PARTIAL_PROPS);
            CompatMixinGroups.recordFirstUse(PARTIAL_STATE);
            CompatMixinGroups.recordFirstUse(STRUCTURE_TEMPLATE);
            CompatMixinGroups.recordFirstUse(MOD_CONFIGS);

            for (Map<String, Object> record : groups.snapshot()) {
                assertEquals("passed", record.get("preflight"), "preflight for " + record.get("group"));
                assertEquals(Boolean.FALSE, record.get("unsafePartialUse"), "unsafePartialUse for " + record.get("group"));
                assertEquals(Boolean.TRUE, record.get("benchmarkValid"), "benchmarkValid for " + record.get("group"));
            }
            assertDoesNotThrow(CompatMixinGroups::verifyStartupApplication);

            // Invoking a lazy mixin BEFORE its own target applied must still flag unsafePartialUse!
            CompatMixinGroups.recordFirstUse(BEDROCK_FILL);
            Map<String, Object> afterInvalidUse = groups.snapshot().stream()
                    .filter(r -> VaultGenLayouts.SUBGROUP_SECTION_PLACEMENT.equals(r.get("group")))
                    .findFirst()
                    .orElseThrow();
            assertEquals(Boolean.TRUE, afterInvalidUse.get("unsafePartialUse"));
            assertEquals(Boolean.FALSE, afterInvalidUse.get("benchmarkValid"));
        }
    }

    @Test
    void vaultGenSubgroupPreflightIsolatesModifiedSubsystems() throws Exception {
        Path shippedVaultJar;
        try (Stream<Path> files = Files.list(Path.of("libs"))) {
            shippedVaultJar = files
                    .filter(p -> p.getFileName().toString().startsWith("the_vault-")
                            && p.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .findFirst()
                    .orElseThrow();
        }
        try (JarFile jar = new JarFile(shippedVaultJar.toFile())) {
            MixinTargetPreflight.ClassLookup base = internalName -> {
                JarEntry entry = jar.getJarEntry(internalName + ".class");
                if (entry != null) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        ClassNode node = new ClassNode();
                        new ClassReader(in).accept(node, 0);
                        return node;
                    }
                }
                try (InputStream in = VaultGenGateTest.class.getClassLoader()
                        .getResourceAsStream(internalName + ".class")) {
                    if (in == null) {
                        return null;
                    }
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, 0);
                    return node;
                }
            };

            // Simulate a custom Vault JAR where SectionedTemplate already ships native placedSections eviction
            // AND BedrockFill was refactored: only section_eviction and section_placement should skip!
            ClassNode customSectioned = base.find("iskallia/vault/core/world/template/configured/SectionedTemplate");
            customSectioned.fields.add(new org.objectweb.asm.tree.FieldNode(
                    org.objectweb.asm.Opcodes.ACC_PRIVATE, "placedSections", "Ljava/util/Set;", null, null));
            ClassNode customBedrock = base.find("iskallia/vault/core/world/generator/BedrockFill");
            customBedrock.methods.removeIf(m -> m.name.equals("blocksToFill") || m.name.equals("fillSection"));

            MixinTargetPreflight.ClassLookup customLookup = name -> {
                if ("iskallia/vault/core/world/template/configured/SectionedTemplate".equals(name)) {
                    return customSectioned;
                }
                if ("iskallia/vault/core/world/generator/BedrockFill".equals(name)) {
                    return customBedrock;
                }
                return base.find(name);
            };

            CompatMixinGroups groups = new CompatMixinGroups(VAULTGEN_MIXINS, (target, mixin) -> true, customLookup);
            assertFalse(groups.allows(SECTIONED_EVICTION), "native placedSections must disable VHA section_eviction");
            assertFalse(groups.allows(BEDROCK_FILL), "changed BedrockFill must disable section_placement");
            assertFalse(groups.allows(BLOCKS_TO_SECTION), "changed BedrockFill must disable section_placement atomically");

            // All 7 untouched subsystems must remain active!
            assertTrue(groups.allows(STRUCTURE_TEMPLATE));
            assertTrue(groups.allows(MOD_CONFIGS));
            assertTrue(groups.allows(STRUCTURE_TEMPLATE_STREAMING));
            assertTrue(groups.allows(STRUCTURE_TEMPLATE_PREFETCH));
            assertTrue(groups.allows(ROOM_CACHE_PREFETCH));
            assertTrue(groups.allows(JIGSAW_PREFETCH));
            assertTrue(groups.allows(GENERATOR_POOL));
            assertTrue(groups.allows(SECTIONED_TEMPLATE));
            assertTrue(groups.allows(PARTIAL_PROPS));
            assertTrue(groups.allows(PARTIAL_STATE));
            assertTrue(groups.allows(TRANSFORM_TILE));
            assertTrue(groups.allows(TILE_MAPPER));
        }
    }

    @Test
    void streamingAndPrefetchRejectBrokenJigsawBridgeDescriptorsWhileOtherSubgroupsSurvive() throws Exception {
        Path shippedVaultJar;
        try (Stream<Path> files = Files.list(Path.of("libs"))) {
            shippedVaultJar = files
                    .filter(p -> p.getFileName().toString().startsWith("the_vault-")
                            && p.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .findFirst()
                    .orElseThrow();
        }
        try (JarFile jar = new JarFile(shippedVaultJar.toFile())) {
            MixinTargetPreflight.ClassLookup base = internalName -> {
                JarEntry entry = jar.getJarEntry(internalName + ".class");
                if (entry != null) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        ClassNode node = new ClassNode();
                        new ClassReader(in).accept(node, 0);
                        return node;
                    }
                }
                try (InputStream in = VaultGenGateTest.class.getClassLoader()
                        .getResourceAsStream(internalName + ".class")) {
                    if (in == null) {
                        return null;
                    }
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, 0);
                    return node;
                }
            };

            // Simulate a custom StructureTemplate that declares jigsawTask with a wrong type and
            // omits JigsawMetadata: streaming_nbt and prefetch must fail closed, while unrelated
            // subgroups remain active.
            ClassNode brokenTemplate = base.find("iskallia/vault/core/world/template/StructureTemplate");
            brokenTemplate.fields.add(new org.objectweb.asm.tree.FieldNode(
                    org.objectweb.asm.Opcodes.ACC_PRIVATE, "jigsawTask", "Ljava/lang/String;", null, null));

            MixinTargetPreflight.ClassLookup lookup = name ->
                    "iskallia/vault/core/world/template/StructureTemplate".equals(name)
                            ? brokenTemplate : base.find(name);

            CompatMixinGroups groups = new CompatMixinGroups(VAULTGEN_MIXINS, (target, mixin) -> true, lookup);
            assertFalse(groups.allows(STRUCTURE_TEMPLATE_STREAMING),
                    "mismatched jigsawTask descriptor must fail streaming_nbt");
            assertFalse(groups.allows(STRUCTURE_TEMPLATE_PREFETCH),
                    "mismatched jigsawTask descriptor must fail prefetch");
            assertFalse(groups.allows(ROOM_CACHE_PREFETCH),
                    "mismatched jigsawTask descriptor must fail prefetch atomically");
            assertFalse(groups.allows(JIGSAW_PREFETCH),
                    "mismatched jigsawTask descriptor must fail prefetch atomically");

            assertTrue(groups.allows(STRUCTURE_TEMPLATE));
            assertTrue(groups.allows(GENERATOR_POOL));
            assertTrue(groups.allows(SECTIONED_TEMPLATE));
            assertTrue(groups.allows(SECTIONED_EVICTION));
            assertTrue(groups.allows(BLOCKS_TO_SECTION));
        }
    }

    @Test
    void unreviewedLoadPaletteChangeDisablesBothTemplateLoadingAndStreamingNbt() throws Exception {
        Path shippedVaultJar;
        try (Stream<Path> files = Files.list(Path.of("libs"))) {
            shippedVaultJar = files
                    .filter(p -> p.getFileName().toString().startsWith("the_vault-")
                            && p.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .findFirst()
                    .orElseThrow();
        }
        try (JarFile jar = new JarFile(shippedVaultJar.toFile())) {
            MixinTargetPreflight.ClassLookup base = internalName -> {
                JarEntry entry = jar.getJarEntry(internalName + ".class");
                if (entry != null) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        ClassNode node = new ClassNode();
                        new ClassReader(in).accept(node, 0);
                        return node;
                    }
                }
                try (InputStream in = VaultGenGateTest.class.getClassLoader()
                        .getResourceAsStream(internalName + ".class")) {
                    if (in == null) {
                        return null;
                    }
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, 0);
                    return node;
                }
            };

            // Mutate StructureTemplate.loadPalette to simulate an unreviewed Vault change:
            // BOTH template_loading AND streaming_nbt must step aside so streaming NBT cannot
            // silently bypass new loadPalette tile transforms.
            ClassNode mutatedTemplate = base.find("iskallia/vault/core/world/template/StructureTemplate");
            mutatedTemplate.methods.stream()
                    .filter(m -> "loadPalette".equals(m.name)
                            && "(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V".equals(m.desc))
                    .findFirst()
                    .orElseThrow()
                    .instructions
                    .insert(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.NOP));

            MixinTargetPreflight.ClassLookup lookup = name ->
                    "iskallia/vault/core/world/template/StructureTemplate".equals(name)
                            ? mutatedTemplate : base.find(name);

            CompatMixinGroups groups = new CompatMixinGroups(VAULTGEN_MIXINS, (target, mixin) -> true, lookup);
            assertFalse(groups.allows(STRUCTURE_TEMPLATE),
                    "unreviewed loadPalette must disable template_loading");
            assertFalse(groups.allows(MOD_CONFIGS),
                    "unreviewed loadPalette must disable template_loading atomically");
            assertFalse(groups.allows(STRUCTURE_TEMPLATE_STREAMING),
                    "unreviewed loadPalette must also disable streaming_nbt");

            // Unrelated subgroups must stay active.
            assertTrue(groups.allows(STRUCTURE_TEMPLATE_PREFETCH));
            assertTrue(groups.allows(ROOM_CACHE_PREFETCH));
            assertTrue(groups.allows(JIGSAW_PREFETCH));
            assertTrue(groups.allows(GENERATOR_POOL));
            assertTrue(groups.allows(SECTIONED_TEMPLATE));
            assertTrue(groups.allows(SECTIONED_EVICTION));
            assertTrue(groups.allows(BLOCKS_TO_SECTION));
            assertTrue(groups.allows(PARTIAL_PROPS));
            assertTrue(groups.allows(TILE_MAPPER));
        }
    }

    @Test
    void synthetic7271LoadPaletteAndFromPaletteOrDeserializeDriftEnforceFailClosedPreflight() throws Exception {
        Path vault7209Jar = Path.of("libs", "the_vault-1.18.2-22.0.0-remastered.7209.jar");
        assertTrue(Files.isRegularFile(vault7209Jar), "Expected 7209 jar in libs/ for synthetic 7271 test");
        try (JarFile jar = new JarFile(vault7209Jar.toFile())) {
            MixinTargetPreflight.ClassLookup base = internalName -> {
                JarEntry entry = jar.getJarEntry(internalName + ".class");
                if (entry != null) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        ClassNode node = new ClassNode();
                        new ClassReader(in).accept(node, 0);
                        return node;
                    }
                }
                try (InputStream in = VaultGenGateTest.class.getClassLoader()
                        .getResourceAsStream(internalName + ".class")) {
                    if (in == null) {
                        return null;
                    }
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, 0);
                    return node;
                }
            };

            // Synthesize 7271's exact StructureTemplate.loadPalette by inserting the single
            // invokestatic LegacySpawnerTiles.upgrade(PartialTile)PartialTile after fromPaletteNBT.
            ClassNode template7271 = base.find("iskallia/vault/core/world/template/StructureTemplate");
            org.objectweb.asm.tree.MethodNode loadPalette = template7271.methods.stream()
                    .filter(m -> "loadPalette".equals(m.name)
                            && "(Lnet/minecraft/nbt/ListTag;Lnet/minecraft/nbt/ListTag;)V".equals(m.desc))
                    .findFirst()
                    .orElseThrow();
            org.objectweb.asm.tree.AbstractInsnNode fromPaletteCall = null;
            for (org.objectweb.asm.tree.AbstractInsnNode insn : loadPalette.instructions.toArray()) {
                if (insn instanceof org.objectweb.asm.tree.MethodInsnNode mi
                        && "fromPaletteNBT".equals(mi.name)) {
                    fromPaletteCall = insn;
                    break;
                }
            }
            assertNotNull(fromPaletteCall, "fromPaletteNBT call must exist in 7209 loadPalette");
            loadPalette.instructions.insert(fromPaletteCall, new org.objectweb.asm.tree.MethodInsnNode(
                    org.objectweb.asm.Opcodes.INVOKESTATIC,
                    "iskallia/vault/core/vault/wave/LegacySpawnerTiles",
                    "upgrade",
                    "(Liskallia/vault/core/world/data/tile/PartialTile;)Liskallia/vault/core/world/data/tile/PartialTile;",
                    false));

            // (a) 7271 loadPalette with LegacySpawnerTiles absent -> BOTH template_loading and streaming_nbt disabled,
            // and the reported problem specifically names LegacySpawnerTiles (confirming synthetic 7271 loadPalette matched!).
            MixinTargetPreflight.ClassLookup missingUpgradeLookup = name ->
                    "iskallia/vault/core/world/template/StructureTemplate".equals(name)
                            ? template7271 : base.find(name);
            List<String> missingUpgradeProblems =
                    VaultGenLayouts.problems(VaultGenLayouts.SUBGROUP_TEMPLATE_LOADING, missingUpgradeLookup);
            assertEquals(List.of("missing target class: iskallia/vault/core/vault/wave/LegacySpawnerTiles"),
                    missingUpgradeProblems,
                    "Synthetic 7271 loadPalette must match FP_LOAD_PALETTE_WITH_LEGACY_SPAWNER and require LegacySpawnerTiles");
            CompatMixinGroups missingUpgradeGroups =
                    new CompatMixinGroups(VAULTGEN_MIXINS, (t, m) -> true, missingUpgradeLookup);
            assertFalse(missingUpgradeGroups.allows(STRUCTURE_TEMPLATE));
            assertFalse(missingUpgradeGroups.allows(MOD_CONFIGS));
            assertFalse(missingUpgradeGroups.allows(STRUCTURE_TEMPLATE_STREAMING));
            assertTrue(missingUpgradeGroups.allows(GENERATOR_POOL));

            // (b) 7271 loadPalette with a synthetic LegacySpawnerTiles.upgrade whose body does NOT match
            // the reviewed 7271 fingerprint -> BOTH template_loading and streaming_nbt must fail closed!
            ClassNode mutatedUpgradeClass = new ClassNode();
            mutatedUpgradeClass.visit(org.objectweb.asm.Opcodes.V17,
                    org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_FINAL,
                    "iskallia/vault/core/vault/wave/LegacySpawnerTiles", null, "java/lang/Object", null);
            org.objectweb.asm.tree.MethodNode stubUpgrade = new org.objectweb.asm.tree.MethodNode(
                    org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    "upgrade",
                    "(Liskallia/vault/core/world/data/tile/PartialTile;)Liskallia/vault/core/world/data/tile/PartialTile;",
                    null, null);
            stubUpgrade.instructions.add(new org.objectweb.asm.tree.VarInsnNode(org.objectweb.asm.Opcodes.ALOAD, 0));
            stubUpgrade.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ARETURN));
            mutatedUpgradeClass.methods.add(stubUpgrade);

            MixinTargetPreflight.ClassLookup mutatedUpgradeLookup = name -> {
                if ("iskallia/vault/core/world/template/StructureTemplate".equals(name)) {
                    return template7271;
                }
                if ("iskallia/vault/core/vault/wave/LegacySpawnerTiles".equals(name)) {
                    return mutatedUpgradeClass;
                }
                return base.find(name);
            };
            CompatMixinGroups mutatedUpgradeGroups =
                    new CompatMixinGroups(VAULTGEN_MIXINS, (t, m) -> true, mutatedUpgradeLookup);
            assertFalse(mutatedUpgradeGroups.allows(STRUCTURE_TEMPLATE),
                    "mutated LegacySpawnerTiles.upgrade body must fail template_loading");
            assertFalse(mutatedUpgradeGroups.allows(STRUCTURE_TEMPLATE_STREAMING),
                    "mutated LegacySpawnerTiles.upgrade body must fail streaming_nbt");

            // (c) Hybrid build: legacy 7209 loadPalette + LegacySpawnerTiles present -> must fail closed!
            MixinTargetPreflight.ClassLookup hybridLookup = name ->
                    "iskallia/vault/core/vault/wave/LegacySpawnerTiles".equals(name)
                            ? mutatedUpgradeClass : base.find(name);
            CompatMixinGroups hybridGroups =
                    new CompatMixinGroups(VAULTGEN_MIXINS, (t, m) -> true, hybridLookup);
            assertFalse(hybridGroups.allows(STRUCTURE_TEMPLATE),
                    "hybrid legacy loadPalette + LegacySpawnerTiles must fail template_loading");
            assertFalse(hybridGroups.allows(STRUCTURE_TEMPLATE_STREAMING),
                    "hybrid legacy loadPalette + LegacySpawnerTiles must fail streaming_nbt");
            assertTrue(hybridGroups.allows(GENERATOR_POOL));

            // (d) Unreviewed fromPaletteNBT drift -> disables BOTH template_loading and streaming_nbt.
            ClassNode mutatedFromPalette = base.find("iskallia/vault/core/world/template/StructureTemplate");
            mutatedFromPalette.methods.stream()
                    .filter(m -> "fromPaletteNBT".equals(m.name))
                    .findFirst()
                    .orElseThrow()
                    .instructions
                    .insert(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.NOP));
            CompatMixinGroups fromPaletteGroups = new CompatMixinGroups(VAULTGEN_MIXINS, (t, m) -> true,
                    name -> "iskallia/vault/core/world/template/StructureTemplate".equals(name)
                            ? mutatedFromPalette : base.find(name));
            assertFalse(fromPaletteGroups.allows(STRUCTURE_TEMPLATE));
            assertFalse(fromPaletteGroups.allows(STRUCTURE_TEMPLATE_STREAMING));
            assertTrue(fromPaletteGroups.allows(GENERATOR_POOL));

            // (e) Unreviewed deserializeNBT drift -> disables streaming_nbt while template_loading stays active.
            ClassNode mutatedDeserialize = base.find("iskallia/vault/core/world/template/StructureTemplate");
            mutatedDeserialize.methods.stream()
                    .filter(m -> "deserializeNBT".equals(m.name)
                            && "(Lnet/minecraft/nbt/CompoundTag;)V".equals(m.desc))
                    .findFirst()
                    .orElseThrow()
                    .instructions
                    .insert(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.NOP));
            CompatMixinGroups deserializeGroups = new CompatMixinGroups(VAULTGEN_MIXINS, (t, m) -> true,
                    name -> "iskallia/vault/core/world/template/StructureTemplate".equals(name)
                            ? mutatedDeserialize : base.find(name));
            assertFalse(deserializeGroups.allows(STRUCTURE_TEMPLATE_STREAMING),
                    "unreviewed deserializeNBT must disable streaming_nbt");
            assertTrue(deserializeGroups.allows(STRUCTURE_TEMPLATE),
                    "deserializeNBT drift alone must not disable template_loading");
        }
    }

    private static void assertOnlyBlocked(
            java.util.function.Consumer<GateFactsBuilder> mutator,
            Set<String> expectedBlocked) {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder facts = baseline(client);
            mutator.accept(facts);
            MixinGateRules rules = new MixinGateRules(facts.build(), UNUSED_INPUTS);
            for (String mixin : VAULTGEN_MIXINS) {
                assertEquals(!expectedBlocked.contains(mixin), rules.shouldApply(mixin),
                        "Unexpected decision for " + mixin + " on client=" + client);
            }
        }
    }

    private static void assertAllBlocked(GateFactsBuilder builder) {
        MixinGateRules rules = new MixinGateRules(builder.build(), UNUSED_INPUTS);
        for (String mixin : VAULTGEN_MIXINS) {
            assertFalse(rules.shouldApply(mixin), "Expected block for " + mixin);
        }
    }
}
