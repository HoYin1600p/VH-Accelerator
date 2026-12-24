package dev.hoyin1600p.vhaccelerator.backport;

import java.util.List;

public enum BackportFeature {
    FORGE_HANDSHAKE_BATCHING(
            "forge_handshake_batching",
            "forgeHandshakeBatching",
            "Forge handshake batching",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.fix_handshake_stall.HandshakeHandlerMixin"),
            List.of()
    ),
    ATTRIBUTE_SUPPLIER_DEDUPLICATION(
            "attribute_supplier_deduplication",
            "attributeSupplierDeduplication",
            "Attribute-supplier deduplication",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.attribute_supplier_dedup.AttributeSupplierMixin",
                    "perf.attribute_supplier_dedup.AttributeSupplierBuilderMixin"
            ),
            List.of("org.embeddedt.modernfix.entity.AttributeInstanceTemplates")
    ),
    ATTACH_CAPABILITIES_DISPATCH(
            "attach_capabilities_dispatch",
            "attachCapabilitiesDispatch",
            "AttachCapabilitiesEvent dispatch",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.forge_cap_retrieval.AttachCapabilitiesEventMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "forge_cap_retrieval.AttachCapabilitiesEventMixin"
            )
    ),
    MOD_FILE_SCAN_DATA_COMPACTION(
            "mod_file_scan_data_compaction",
            "compactModFileScanData",
            "ModFileScanData compaction",
            BackportSide.COMMON,
            true,
            true,
            List.of(),
            List.of("org.embeddedt.modernfix.forge.load.ModFileScanDataCompactor")
    ),
    FORGE_TAG_CONCURRENCY(
            "forge_tag_concurrency",
            "forgeTagConcurrencyFixes",
            "Forge tag-registry concurrency",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "bugfix.concurrency.MappedRegistryMixin",
                    "bugfix.concurrency.NamespacedWrapperMixin",
                    "bugfix.concurrency.ForgeRegistryTagManagerMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.bugfix.concurrency."
                            + "MappedRegistryMixin",
                    "org.embeddedt.modernfix.common.mixin.bugfix.concurrency."
                            + "NamespacedWrapperMixin",
                    "org.embeddedt.modernfix.common.mixin.bugfix.concurrency."
                            + "ForgeRegistryTagManagerMixin"
            )
    ),
    SERVER_EVENT_LOOP(
            "server_event_loop",
            "serverEventLoopFix",
            "Server event-loop correction",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.fix_loop_spin_waiting.MinecraftServerMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                    + "fix_loop_spin_waiting.MinecraftServerMixin"
            )
    ),
    VHA_MODEL_LOADING(
            "vha_model_loading",
            "overrideModernFixDynamicResources",
            "VH Accelerator model loading instead of ModernFix dynamic resources",
            BackportSide.CLIENT,
            true,
            true,
            List.of(),
            List.of()
    ),
    RESPONSIVE_MOD_WORK_QUEUE(
            "responsive_mod_work_queue",
            "responsiveModWorkQueue",
            "Responsive mod-loading work queue",
            BackportSide.CLIENT,
            true,
            true,
            List.of(),
            List.of()
    ),
    MODERNFIX_INTEGRATED_WATCHDOG_CORRECTION(
            "modernfix_integrated_watchdog_correction",
            "modernFixIntegratedWatchdogCorrection",
            "ModernFix integrated-watchdog correction",
            BackportSide.CLIENT,
            true,
            true,
            List.of(),
            List.of()
    ),
    STATE_DEFINITION_CONSTRUCTION(
            "state_definition_construction",
            "stateDefinitionConstruction",
            "Graceful blockstate-definition construction",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.state_definition_construct.StateDefinitionMixin"
            ),
            List.of()
    ),
    COMPACT_PALETTE_VALIDATION(
            "compact_palette_validation",
            "compactPaletteValidation",
            "Guarded compact palette validation",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.compact_bit_storage.PalettedContainerMixin"),
            List.of()
    ),
    MODERNFIX_JEI_SEARCH_SNAPSHOT(
            "modernfix_jei_search_snapshot",
            "modernFixJeiSearchSnapshot",
            "ModernFix JEI search snapshot correction",
            BackportSide.CLIENT,
            true,
            true,
            List.of(),
            List.of()
    ),
    MODERNFIX_NIGHT_CONFIG_WATCHER_CORRECTION(
            "modernfix_night_config_watcher_correction",
            "modernFixNightConfigWatcherCorrection",
            "ModernFix NightConfig watcher correction",
            BackportSide.COMMON,
            true,
            true,
            List.of(),
            List.of()
    ),
    BACKGROUND_WORKER_LIMIT(
            "background_worker_limit",
            "backgroundWorkerLimit",
            "Bounded Minecraft background workers",
            BackportSide.CLIENT,
            true,
            true,
            List.of(),
            List.of()
    ),
    ENTITY_MODEL_COMPACTION(
            "entity_model_compaction",
            "compactEntityModels",
            "Entity-model compaction",
            BackportSide.CLIENT,
            true,
            true,
            List.of("perf.compact_entity_models.CubeDefinitionMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "compact_entity_models.CubeDefinitionMixin"
            )
    ),
    WORLDGEN_MATERIAL_RULE_ITERATION(
            "worldgen_material_rule_iteration",
            "worldgenMaterialRuleIteration",
            "World-generation material-rule iteration",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.worldgen_allocation.MaterialRuleListMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "worldgen_allocation.MaterialRuleListMixin"
            )
    ),
    WORLDGEN_SURFACE_RULE_ITERATION(
            "worldgen_surface_rule_iteration",
            "worldgenSurfaceRuleIteration",
            "World-generation surface-rule iteration",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.worldgen_allocation.SequenceRuleMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "worldgen_allocation.SequenceRuleMixin"
            )
    ),
    WORLDGEN_NOISE_FUNCTION_CACHE(
            "worldgen_noise_function_cache",
            "worldgenNoiseFunctionCache",
            "World-generation noise-function cache lookup",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.worldgen_allocation.NoiseChunkMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "worldgen_allocation.NoiseChunkMixin"
            )
    ),
    WORLDGEN_BIOME_SUPPLIER_REUSE(
            "worldgen_biome_supplier_reuse",
            "worldgenBiomeSupplierReuse",
            "World-generation biome-supplier reuse",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.worldgen_allocation.SurfaceRulesContextMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "worldgen_allocation.SurfaceRulesContextMixin"
            )
    ),
    WORLDGEN_DIRECT_Y_CONDITIONS(
            "worldgen_direct_y_conditions",
            "worldgenDirectYConditions",
            "World-generation direct Y-condition evaluation",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.worldgen_allocation.SurfaceRulesMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "worldgen_allocation.SurfaceRulesMixin"
            )
    ),
    WORLDGEN_DEFERRED_CLIMATE_TREE(
            "worldgen_deferred_climate_tree",
            "worldgenDeferredClimateTree",
            "Fast eager world-generation climate tree",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.worldgen_allocation.ClimateParameterListMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "worldgen_allocation.ClimateParameterListMixin"
            )
    ),
    EARLY_STRUCTURE_LOCATION_REJECTION(
            "early_structure_location_rejection",
            "earlyStructureLocationRejection",
            "Early structure-location rejection",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.faster_structure_location.StructureCheckMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_structure_location.StructureCheckMixin"
            )
    ),
    OBJECT_HOLDER_THROWABLE_COMPACTION(
            "object_holder_throwable_compaction",
            "compactObjectHolderThrowables",
            "Object-holder diagnostic compaction",
            BackportSide.COMMON,
            true,
            true,
            List.of(),
            List.of(
                    "org.embeddedt.modernfix.forge.registry."
                            + "ObjectHolderClearer"
            )
    ),
    OBJECT_HOLDER_REDUNDANT_CALLBACK_CLEANUP(
            "object_holder_redundant_callback_cleanup",
            "removeRedundantObjectHolderCallbacks",
            "Redundant Forge object-holder callback cleanup",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.object_holder_cleanup.GameDataMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "object_holder_cleanup.GameDataMixin"
            )
    ),
    FASTER_LOOT_LOADING(
            "faster_loot_loading",
            "fasterLootLoading",
            "Loot-table resource-origin reuse",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.faster_loot_loading.LootDataManagerMixin",
                    "perf.faster_loot_loading.ForgeHooksMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_loot_loading.LootDataManagerMixin",
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_loot_loading.ForgeHooksMixin"
            )
    ),
    DYNAMIC_CLIENT_LANGUAGES(
            "dynamic_client_languages",
            "dynamicClientLanguages",
            "Parse-once compact client-language storage",
            BackportSide.CLIENT,
            true,
            true,
            List.of("perf.dynamic_languages.ClientLanguageMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "dynamic_languages.ClientLanguageMixin"
            )
    ),
    DISABLE_TELEMETRY(
            "disable_telemetry",
            "disableTelemetry",
            "Client telemetry suppression",
            BackportSide.CLIENT,
            true,
            true,
            List.of(
                    "feature.remove_telemetry.ClientTelemetryManagerMixin",
                    "feature.remove_telemetry.MinecraftMixin_Telemetry"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.feature."
                            + "remove_telemetry.ClientTelemetryManagerMixin",
                    "org.embeddedt.modernfix.common.mixin.feature."
                            + "remove_telemetry.MinecraftMixin_Telemetry"
            )
    ),
    FASTER_INGREDIENT_TAG_LOOKUPS(
            "faster_ingredient_tag_lookups",
            "fasterIngredientTagLookups",
            "Faster ingredient tag lookups",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.faster_ingredients.IngredientMixin",
                    "perf.faster_ingredients.ForgeHooksMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_ingredients.IngredientMixin",
                    "org.embeddedt.modernfix.forge.mixin.perf."
                            + "faster_ingredients.IngredientMixin"
            )
    ),
    FASTER_INGREDIENT_EXPANSION_CACHE(
            "faster_ingredient_expansion_cache",
            "fasterIngredientExpansionCache",
            "Soft ingredient expansion cache",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.faster_ingredients.IngredientMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_ingredients.IngredientMixin"
            )
    ),
    INGREDIENT_ITEM_VALUE_DEDUPLICATION(
            "ingredient_item_value_deduplication",
            "ingredientItemValueDeduplication",
            "Ingredient item-value deduplication",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.ingredient_item_deduplication.IngredientMixin",
                    "perf.ingredient_item_deduplication.IngredientItemValueMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "ingredient_item_deduplication.IngredientMixin"
            )
    ),
    MAPPED_REGISTRY_GROWTH(
            "mapped_registry_growth",
            "mappedRegistryGrowth",
            "Geometric Mojang registry growth",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.mojang_registry_size.MappedRegistryMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "mojang_registry_size.MappedRegistryMixin"
            )
    ),
    FORGE_REGISTRY_LAMBDA_ELISION(
            "forge_registry_lambda_elision",
            "forgeRegistryLambdaElision",
            "Forge registry hot-path allocation removal",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.forge_registry_lambda.RegistryObjectMixin",
                    "perf.forge_registry_lambda.RegistryDelegateMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.forge.mixin.perf."
                            + "forge_registry_lambda.RegistryObjectMixin",
                    "org.embeddedt.modernfix.forge.mixin.perf."
                            + "forge_registry_lambda.RegistryDelegateMixin"
            )
    ),
    FORGE_REGISTRY_REGISTRATION_ACCELERATION(
            "forge_registry_registration_acceleration",
            "forgeRegistryRegistrationAcceleration",
            "Forge registry registration acceleration",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.fast_registry_validation.ForgeRegistryMixin"),
            List.of(
                    "org.embeddedt.modernfix.forge.mixin.perf."
                            + "fast_registry_validation.ForgeRegistryMixin"
            )
    ),
    RESOURCE_LOCATION_NAMESPACE_DEDUPLICATION(
            "resource_location_namespace_deduplication",
            "deduplicateResourceLocationNamespaces",
            "ResourceLocation namespace deduplication",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.deduplicate_location.MixinResourceLocation"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "deduplicate_location.MixinResourceLocation"
            )
    ),
    BLOCK_PROPERTY_NAME_DEDUPLICATION(
            "block_property_name_deduplication",
            "blockPropertyNameDeduplication",
            "Block-property name deduplication",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.model_optimizations.PropertyMixin",
                    "perf.model_optimizations.BooleanPropertyMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "model_optimizations.PropertyMixin",
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "model_optimizations.BooleanPropertyMixin"
            )
    ),
    RESOURCE_PACK_INDEXING(
            "resource_pack_indexing",
            "indexImmutableModResources",
            "Immutable resource-pack tree indexing",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.resourcepacks.ModFileResourcePackMixin"),
            List.of(
                    "org.embeddedt.modernfix.forge.mixin.perf.resourcepacks."
                            + "ModFileResourcePackMixin",
                    "org.embeddedt.modernfix.common.mixin.perf.resourcepacks."
                            + "ForgePathPackResourcesMixin"
            )
    ),
    DEDUPLICATE_WALL_SHAPES(
            "deduplicate_wall_shapes",
            "deduplicateWallShapes",
            "Wall-block shape deduplication",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.deduplicate_wall_shapes.WallBlockMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "deduplicate_wall_shapes.WallBlockMixin"
            )
    ),
    POTENTIAL_SPAWN_COPY_ON_WRITE(
            "potential_spawn_copy_on_write",
            "potentialSpawnCopyOnWrite",
            "Forge potential-spawn copy-on-write lists",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.potential_spawns_alloc.PotentialSpawnsMixin",
                    "perf.potential_spawns_alloc.ForgeEventFactoryMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.forge.mixin.perf."
                            + "potential_spawns_alloc.PotentialSpawnsMixin",
                    "org.embeddedt.modernfix.forge.mixin.perf."
                            + "potential_spawns_alloc.ForgeEventFactoryMixin"
            )
    ),
    TICKING_CHUNK_ALLOCATIONS(
            "ticking_chunk_allocations",
            "reduceTickingChunkAllocations",
            "Ticking chunk allocation reductions",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.ticking_chunk_alloc"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "ticking_chunk_alloc.ChunkHolderMixin",
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "ticking_chunk_alloc.ChunkAccessMixin",
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "ticking_chunk_alloc.BatMixin"
            )
    ),
    RESOURCE_KEY_INTERNING(
            "resource_key_interning",
            "resourceKeyInterning",
            "Allocation-light resource-key interning",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.mojang_registry_size.ResourceKeyMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "mojang_registry_size.ResourceKeyMixin"
            )
    ),
    FASTER_INGREDIENT_EMPTINESS_CHECK(
            "faster_ingredient_emptiness_check",
            "fasterIngredientEmptinessCheck",
            "Allocation-free ingredient emptiness check",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.faster_ingredients.ForgeHooksMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_ingredients.ForgeHooksMixin"
            )
    ),
    DEBUG_LEVEL_STATE_VIEW(
            "debug_level_state_view",
            "debugLevelSourceStateView",
            "Debug-generator block-state list view",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.forge_registry_alloc.DebugLevelSourceMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "forge_registry_alloc.DebugLevelSourceMixin"
            )
    ),
    FAST_REGISTRY_FREEZE_CHECK(
            "fast_registry_freeze_check",
            "fastRegistryFreezeCheck",
            "Stream-free Forge registry freeze validation",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.fast_forge_dummies.NamespacedHolderHelperMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "fast_forge_dummies.NamespacedHolderHelperMixin"
            )
    ),
    STRONGHOLD_RING_EARLY_REJECTION(
            "stronghold_ring_early_rejection",
            "strongholdRingEarlyRejection",
            "Stronghold ring early rejection",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.cache_strongholds.ConcentricRingsStructurePlacementMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "cache_strongholds.ConcentricRingsStructurePlacementMixin"
            )
    ),
    RELOAD_BARRIER_RACE_FIX(
            "reload_barrier_race_fix",
            "reloadBarrierRaceFix",
            "Reload barrier race fix",
            BackportSide.COMMON,
            true,
            true,
            List.of(),
            List.of()
    ),
    EVENT_BUS_WRAPPER_CACHE_CONCURRENCY_FIX(
            "event_bus_wrapper_cache_concurrency_fix",
            "eventBusWrapperCacheConcurrencyFix",
            "EventBus wrapper cache concurrency fix",
            BackportSide.COMMON,
            true,
            true,
            List.of(),
            List.of()
    ),
    REGISTRY_WRITE_CONCURRENCY_FIX(
            "registry_write_concurrency_fix",
            "registryWriteConcurrencyFix",
            "Registry write concurrency fix",
            BackportSide.COMMON,
            true,
            true,
            List.of(),
            List.of()
    ),
    FASTER_BIOME_LOOKUPS(
            "faster_biome_lookups",
            "fasterBiomeLookups",
            "Loaded-chunk server biome lookup fast path",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.faster_biome_lookups.ServerLevelMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "faster_biome_lookups.ServerLevelMixin"
            )
    ),
    ARCHITECTURY_EVENT_DISPATCH(
            "architectury_event_dispatch",
            "cacheArchitecturyEventInvokers",
            "Architectury event-invoker handle caching",
            BackportSide.COMMON,
            true,
            true,
            List.of("perf.architectury_event_dispatch.EventFactoryMixin"),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "architectury_event_dispatch.EventFactoryMixin"
            )
    ),
    SHARED_OSHI_SYSTEM_INFO(
            "shared_oshi_system_info",
            "shareOshiSystemInfo",
            "Shared OSHI SystemInfo instance",
            BackportSide.COMMON,
            true,
            true,
            List.of(
                    "perf.background_system_info.SystemReportMixin",
                    "perf.background_system_info.GLXMixin"
            ),
            List.of(
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "background_system_info.SystemReportMixin",
                    "org.embeddedt.modernfix.common.mixin.perf."
                            + "background_system_info.GLXMixin"
            )
    );

    private final String id;
    private final String configKey;
    private final String displayName;
    private final BackportSide side;
    private final boolean defaultEnabled;
    private final boolean implemented;
    private final List<String> modernFixMixinKeys;
    private final List<String> modernFixMarkerClasses;

    BackportFeature(
            String id,
            String configKey,
            String displayName,
            BackportSide side,
            boolean defaultEnabled,
            boolean implemented,
            List<String> modernFixMixinKeys,
            List<String> modernFixMarkerClasses
    ) {
        this.id = id;
        this.configKey = configKey;
        this.displayName = displayName;
        this.side = side;
        this.defaultEnabled = defaultEnabled;
        this.implemented = implemented;
        this.modernFixMixinKeys = List.copyOf(modernFixMixinKeys);
        this.modernFixMarkerClasses = List.copyOf(modernFixMarkerClasses);
    }

    public String id() {
        return id;
    }

    public String configKey() {
        return configKey;
    }

    public String displayName() {
        return displayName;
    }

    public BackportSide side() {
        return side;
    }

    public boolean defaultEnabled() {
        return defaultEnabled;
    }

    public boolean implemented() {
        return implemented;
    }

    /**
     * Crash and hang fixes with no measurable speed effect. Compare Mode exists to switch optimizations
     * off for timing, so it does not switch these off.
     */
    public boolean ignoresCompareMode() {
        return this == REGISTRY_WRITE_CONCURRENCY_FIX || this == RELOAD_BARRIER_RACE_FIX
                || this == EVENT_BUS_WRAPPER_CACHE_CONCURRENCY_FIX;
    }

    public List<String> modernFixMixinKeys() {
        return modernFixMixinKeys;
    }

    public List<String> modernFixMarkerClasses() {
        return modernFixMarkerClasses;
    }
}
