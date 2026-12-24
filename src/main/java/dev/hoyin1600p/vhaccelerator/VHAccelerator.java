package dev.hoyin1600p.vhaccelerator;

import com.mojang.logging.LogUtils;
import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.backport.BackportOwnershipRegistry;
import dev.hoyin1600p.vhaccelerator.backport.BootstrapBackportConfig;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.entity.AttributeInstanceTemplates;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.entity.AttributeSupplierDeduplication;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.load.ModFileScanDataCompactor;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.registry.ObjectHolderRedundantCallbackPruner;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.registry.ObjectHolderThrowableCompactor;
import dev.hoyin1600p.vhaccelerator.backport.modernfix.registry.ResourceLocationNamespaces;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapCompareMode;
import dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics;
import dev.hoyin1600p.vhaccelerator.bootstrap.ConfigMigration;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClient;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.hoyin1600p.vhaccelerator.mixinmemory.MixinTreeReleaseHook;
import dev.hoyin1600p.vhaccelerator.shape.LaunchShapeCache;
import dev.hoyin1600p.vhaccelerator.startup.ServerLaunchTimer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLDedicatedServerSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(VHAccelerator.MOD_ID)
public final class VHAccelerator {
    public static final String MOD_ID = "vhaccelerator";
    public static final Logger LOGGER = LogUtils.getLogger();

    public VHAccelerator() {
        ServerLaunchTimer.checkpoint("construction", "proxy:VHA constructor; other mods not covered");
        ConfigMigration.migrateCommon();
        BootstrapCompareMode.capture();
        if (!BootstrapCompareMode.enabled()) {
            dev.hoyin1600p.vhaccelerator.logging.AsyncLogWrapper.install();
        }
        BootstrapDebugDiagnostics.capture();
        BootstrapBackportConfig.capture();
        if (BootstrapDebugDiagnostics.enabled()) {
            ResourceLocationNamespaces.enableStatistics();
        }
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.COMMON,
                VHAcceleratorConfig.COMMON_SPEC,
                ConfigMigration.COMMON_CONFIG
        );
        dev.hoyin1600p.vhaccelerator.network.ServerSettingsNetwork.register();
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener(this::onLoadComplete);
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener(this::onCommonSetup);
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener(this::onDedicatedSetup);
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener((net.minecraftforge.fml.event.config.ModConfigEvent.Loading event) -> {
                    if (event.getConfig().getSpec() == VHAcceleratorConfig.COMMON_SPEC) {
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics
                                .setEnabled(VHAcceleratorConfig.vaultGenTimersEnabled());
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.ProtoSectionPlacer
                                .setSkipEmptyBedrockEntityClear(
                                        VHAcceleratorConfig.optimizeVaultBedrockEmptyEntitySkipEnabled());
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.ProtoSectionPlacer
                                .setUniformBedrockFill(
                                        VHAcceleratorConfig.optimizeVaultUniformBedrockFillEnabled());
                        dev.hoyin1600p.vhaccelerator.compat.CompatMixinGroups
                                .setFastFirstUseCheck(VHAcceleratorConfig.fastCompatFirstUseCheckEnabled());
                    }
                });
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener((net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) -> {
                    if (event.getConfig().getSpec() == VHAcceleratorConfig.COMMON_SPEC) {
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics
                                .setEnabled(VHAcceleratorConfig.vaultGenTimersEnabled());
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.ProtoSectionPlacer
                                .setSkipEmptyBedrockEntityClear(
                                        VHAcceleratorConfig.optimizeVaultBedrockEmptyEntitySkipEnabled());
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.ProtoSectionPlacer
                                .setUniformBedrockFill(
                                        VHAcceleratorConfig.optimizeVaultUniformBedrockFillEnabled());
                        dev.hoyin1600p.vhaccelerator.compat.CompatMixinGroups
                                .setFastFirstUseCheck(VHAcceleratorConfig.fastCompatFirstUseCheckEnabled());
                    }
                });

        // Keep every reference to client-only Minecraft classes behind this physical-side gate.
        DistExecutor.safeRunWhenOn(Dist.CLIENT, () -> VHAcceleratorClient::initialize);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStarting);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.leaks.FakePlayerAdvancementsCleanup::onWorldUnload);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.leaks.FakePlayerAdvancementsCleanup::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadEvents::onWorldUnload);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultChallengeUnloadEvents::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.vaulthunters.DeadVaultLoginRescue::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.vaulthunters.DeadVaultLoginRescue::onPlayerLoggedOut);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.vaulthunters.DeadVaultLoginRescue::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsUnloadedChunkHandler
                                .clearOnServerStop());
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.world.WorldEvent.Unload event) -> {
                    if (event.getWorld() instanceof net.minecraft.server.level.ServerLevel sl) {
                        dev.hoyin1600p.vhaccelerator.compat.refinedstorage.RsUnloadedChunkHandler
                                .clearForLevel(sl.dimension());
                    }
                });
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakCleanup::onEntityLeaveWorld);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakCleanup::onWorldUnload);
        MinecraftForge.EVENT_BUS.addListener(
                dev.hoyin1600p.vhaccelerator.compat.modleaks.ModLeakCleanup::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.worldgen.WorldgenOptMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.security.CrashHardeningMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.TagsUpdatedEvent event) -> {
                    if (event.shouldUpdateStaticData()) {
                        dev.hoyin1600p.vhaccelerator.recipe.RecipeIndexEpoch.invalidate();
                    }
                });
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.recipe.RecipeIndexMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.tick.ServerTickMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.worldgen.StructureAndChunkGenMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.network.EntityAndNetworkMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.bugfix.VanillaBugFixMetrics.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.bugfix.TickCrashGuardSupport.logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.server.ServerStoppedEvent event) ->
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics
                                .logSummary("server_stopped"));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ServerTickEvent.class,
                event -> {
                    if (event.phase == TickEvent.Phase.END) {
                        dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenDiagnostics
                                .onServerTickEnd();
                    }
                });
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            // The event class is given explicitly: Forge infers a lambda's event type from the lambda's
            // generics, and a lambda that fails to resolve is bound to the wrong type and never fires.
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ServerTickEvent.class,
                    event -> MixinTreeReleaseHook.serverTick(event, LOGGER));
            MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        }

        LOGGER.info("VH Accelerator loaded");
    }

    private void onServerStarted(ServerStartedEvent event) {
        ServerLaunchTimer.markEnd();
        MixinTreeReleaseHook.serverStarted(LOGGER);
    }

    private void onServerStarting(ServerStartingEvent event) {
        ServerLaunchTimer.checkpoint("server_starting", "hook:VHA ServerStartingEvent listener");
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        ServerLaunchTimer.checkpoint("common_setup", "proxy:VHA callback; not a global barrier");
    }

    private void onDedicatedSetup(FMLDedicatedServerSetupEvent event) {
        ServerLaunchTimer.checkpoint("sided_setup", "proxy:VHA callback; not a global barrier");
    }

    private void onLoadComplete(FMLLoadCompleteEvent event) {
        ServerLaunchTimer.checkpoint("load_complete", "proxy:VHA callback; not a global barrier");
        AttributeSupplierDeduplication.closeStartupWindow();
        LaunchShapeCache.close(VHAcceleratorConfig.debugDiagnosticsEnabled()
                ? message -> LOGGER.info("[debug] {}", message)
                : null);
        String holderIndexLine =
                dev.hoyin1600p.vhaccelerator.registry.ObjectHolderDispatch.summaryLine();
        if (holderIndexLine != null) {
            LOGGER.info(holderIndexLine);
        }
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            dev.hoyin1600p.vhaccelerator.registry.ObjectHolderDispatch.releaseIndex();
        }
        if (VHAcceleratorConfig.debugDiagnosticsEnabled()) {
            dev.hoyin1600p.vhaccelerator.registry.ObjectHolderVerifier.runAndLog(
                    LOGGER::info, LOGGER::warn);
        }
        AttributeInstanceTemplates.Statistics statistics =
                AttributeInstanceTemplates.statistics();
        if (statistics.requests() != 0) {
            LOGGER.info(
                    "Attribute-supplier startup deduplication retained {} "
                            + "unique templates and reused {} duplicates",
                    statistics.uniqueTemplates(),
                    statistics.reusedTemplates()
            );
        }
        if (BackportOwnershipRegistry.vhaOwns(
                BackportFeature.MOD_FILE_SCAN_DATA_COMPACTION
        )) {
            event.enqueueWork(this::compactModFileScanData);
        }
        if (BackportOwnershipRegistry.vhaOwns(
                BackportFeature.OBJECT_HOLDER_THROWABLE_COMPACTION
        )) {
            event.enqueueWork(this::compactObjectHolderThrowables);
        }
        if (BackportOwnershipRegistry.vhaOwns(
                BackportFeature.OBJECT_HOLDER_REDUNDANT_CALLBACK_CLEANUP
        )) {
            event.enqueueWork(this::removeRedundantObjectHolderCallbacks);
        }
    }

    private void compactModFileScanData() {
        ModFileScanDataCompactor.Statistics statistics =
                ModFileScanDataCompactor.compactAll();
        if (!statistics.available()) {
            LOGGER.warn("Forge scan-data compaction could not be initialized");
            return;
        }
        LOGGER.info(
                "Compacted Forge scan data across {} files: {} annotations "
                        + "removed, {} classes retained, {} canonical types, "
                        + "{} failed files",
                statistics.filesVisited(),
                statistics.removedAnnotations(),
                statistics.classesAfter(),
                statistics.canonicalTypes(),
                statistics.failedFiles()
        );
    }

    private void compactObjectHolderThrowables() {
        ObjectHolderThrowableCompactor.Statistics statistics =
                ObjectHolderThrowableCompactor.compactForgeHolders();
        if (!statistics.available()) {
            LOGGER.warn(
                    "Forge object-holder diagnostic compaction could not be initialized"
            );
            return;
        }
        LOGGER.info(
                "Compacted {} captured Forge object-holder diagnostic stack "
                        + "traces across {} handlers ({} isolated failures)",
                statistics.throwablesCleared(),
                statistics.holdersVisited(),
                statistics.failures()
        );
    }

    private void removeRedundantObjectHolderCallbacks() {
        ObjectHolderRedundantCallbackPruner.Statistics statistics =
                ObjectHolderRedundantCallbackPruner.pruneForgeHolders(
                        VHAcceleratorConfig.COMMON.streamlineObjectHolderCleanup.get());
        if (!statistics.available()) {
            LOGGER.warn(
                    "Forge redundant object-holder cleanup could not be initialized"
            );
            return;
        }
        LOGGER.info(
                "Removed {} redundant Forge object-holder callbacks from {} "
                        + "Forge handlers; retained {} override-sensitive and "
                        + "{} safety-sensitive callbacks ({} isolated failures)",
                statistics.redundantCallbacksRemoved(),
                statistics.forgeHoldersVisited(),
                statistics.overrideCallbacksRetained(),
                statistics.safetyCallbacksRetained(),
                statistics.failures()
        );
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        VHAcceleratorCommand.register(event.getDispatcher(), true);
    }
}
