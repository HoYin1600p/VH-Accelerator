package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

final class DeadVaultLoginRescueTest {
    @BeforeAll
    static void fakeBootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Field guard = Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
    }

    private static final class FakeDestinationBridge implements DeadVaultLoginRescue.DestinationBridge {
        ResourceKey<Level> respawnDimension = Level.OVERWORLD;
        BlockPos respawnPosition;
        float respawnAngle = 90.0F;
        boolean respawnForced;
        boolean respawnDimensionLoaded = true;
        Optional<Vec3> respawnResult = Optional.empty();
        ResourceKey<Level> overworldDimension = Level.OVERWORLD;
        BlockPos overworldSharedSpawnPos = new BlockPos(0, 64, 0);
        float overworldSharedSpawnAngle = 180.0F;
        int findRespawnCalls;

        @Override
        public ResourceKey<Level> respawnDimension() {
            return respawnDimension;
        }

        @Override
        public BlockPos respawnPosition() {
            return respawnPosition;
        }

        @Override
        public float respawnAngle() {
            return respawnAngle;
        }

        @Override
        public boolean isRespawnForced() {
            return respawnForced;
        }

        @Override
        public boolean isDimensionLoaded(ResourceKey<Level> dimension) {
            return respawnDimensionLoaded && dimension != null;
        }

        @Override
        public Optional<Vec3> findRespawnPosition(
                ResourceKey<Level> dimension,
                BlockPos respawnPos,
                float angle,
                boolean forced
        ) {
            findRespawnCalls++;
            return respawnResult;
        }

        @Override
        public ResourceKey<Level> overworldDimension() {
            return overworldDimension;
        }

        @Override
        public BlockPos overworldSharedSpawnPos() {
            return overworldSharedSpawnPos;
        }

        @Override
        public float overworldSharedSpawnAngle() {
            return overworldSharedSpawnAngle;
        }
    }

    @BeforeEach
    void reset() {
        DeadVaultLoginRescue.resetForTest();
    }

    @Test
    void classifiesVaultUuidDimensionsAndIgnoresNonVaultDimensions() {
        UUID vaultId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        ResourceKey<Level> vaultDim = dim("the_vault", "vault_" + vaultId);
        assertTrue(DeadVaultLoginRescue.isVaultDimension(vaultDim));
        assertEquals(vaultId, DeadVaultLoginRescue.extractVaultUuid(vaultDim));

        assertFalse(DeadVaultLoginRescue.isVaultDimension(Level.OVERWORLD));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(Level.NETHER));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(Level.END));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(dim("the_vault", "hub")));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(dim("the_vault", "vault_hub")));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(dim("the_vault", "vault_not-a-uuid")));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(dim("the_vault", "vault_1-2-3-4-5")));
        assertFalse(DeadVaultLoginRescue.isVaultDimension(dim("minecraft", "vault_" + vaultId)));
        assertFalse(DeadVaultLoginRescue.isVaultDimension((ResourceKey<Level>) null));
        assertNull(DeadVaultLoginRescue.extractVaultUuid((ResourceLocation) null));
    }

    @Test
    void detectsMissingDeletingUnregisteredFinishedAndLiveVaultDimensions() {
        UUID vaultId = UUID.fromString("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee");
        ResourceKey<Level> vaultDim = dim("the_vault", "vault_" + vaultId);

        // Non-vault dimension is never rescued.
        assertNull(DeadVaultLoginRescue.classifyVaultDimension(
                Level.OVERWORLD,
                key -> null,
                (lvl, id) -> DeadVaultLoginRescue.DeadVaultReason.MISSING_VAULT
        ));

        // Missing/unloaded vault dimension -> MISSING_LEVEL without invoking probe.
        assertEquals(
                DeadVaultLoginRescue.DeadVaultReason.MISSING_LEVEL,
                DeadVaultLoginRescue.classifyVaultDimension(
                        vaultDim,
                        key -> null,
                        (lvl, id) -> {
                            throw new AssertionError("probe should not run for unloaded level");
                        }
                )
        );

        // Loaded level with probe reporting deletion / missing vault / finished / live.
        ServerLevel fakeLoaded = allocateFakeServerLevel();
        assertEquals(
                DeadVaultLoginRescue.DeadVaultReason.MARKED_FOR_DELETION,
                DeadVaultLoginRescue.classifyVaultDimension(
                        vaultDim,
                        key -> fakeLoaded,
                        (lvl, id) -> DeadVaultLoginRescue.DeadVaultReason.MARKED_FOR_DELETION
                )
        );
        assertEquals(
                DeadVaultLoginRescue.DeadVaultReason.MISSING_VAULT,
                DeadVaultLoginRescue.classifyVaultDimension(
                        vaultDim,
                        key -> fakeLoaded,
                        (lvl, id) -> DeadVaultLoginRescue.DeadVaultReason.MISSING_VAULT
                )
        );
        assertEquals(
                DeadVaultLoginRescue.DeadVaultReason.FINISHED_VAULT,
                DeadVaultLoginRescue.classifyVaultDimension(
                        vaultDim,
                        key -> fakeLoaded,
                        (lvl, id) -> DeadVaultLoginRescue.DeadVaultReason.FINISHED_VAULT
                )
        );
        assertNull(DeadVaultLoginRescue.classifyVaultDimension(
                vaultDim,
                key -> fakeLoaded,
                (lvl, id) -> null
        ));

        // Probe error fails open to live (never spuriously relocates on unexpected API error).
        assertNull(DeadVaultLoginRescue.classifyVaultDimension(
                vaultDim,
                key -> fakeLoaded,
                (lvl, id) -> {
                    throw new IllegalStateException("simulated probe error");
                }
        ));
    }

    @Test
    void resolvesRespawnDestinationFirstThenFallsBackToOverworldSharedSpawn() {
        FakeDestinationBridge bridge = new FakeDestinationBridge();
        bridge.respawnDimension = Level.NETHER;
        bridge.respawnPosition = new BlockPos(10, 70, -20);
        bridge.respawnAngle = 45.0F;
        bridge.respawnResult = Optional.of(new Vec3(10.5D, 70.6D, -19.5D));

        DeadVaultLoginRescue.RescueDestination respawnDest =
                DeadVaultLoginRescue.resolveSafeDestination(bridge);
        assertNotNull(respawnDest);
        assertTrue(respawnDest.fromRespawn());
        assertEquals(Level.NETHER, respawnDest.dimension());
        assertEquals(10.5D, respawnDest.x());
        assertEquals(70.6D, respawnDest.y());
        assertEquals(-19.5D, respawnDest.z());
        assertEquals(45.0F, respawnDest.yaw());
        assertEquals(1, bridge.findRespawnCalls);

        // Respawn dimension pointing at a vault dimension must be ignored -> overworld fallback.
        bridge.findRespawnCalls = 0;
        bridge.respawnDimension = dim("the_vault", "vault_" + UUID.randomUUID());
        DeadVaultLoginRescue.RescueDestination vaultRespawnFallback =
                DeadVaultLoginRescue.resolveSafeDestination(bridge);
        assertNotNull(vaultRespawnFallback);
        assertFalse(vaultRespawnFallback.fromRespawn());
        assertEquals(Level.OVERWORLD, vaultRespawnFallback.dimension());
        assertEquals(0.5D, vaultRespawnFallback.x());
        assertEquals(64.1D, vaultRespawnFallback.y());
        assertEquals(0.5D, vaultRespawnFallback.z());
        assertEquals(180.0F, vaultRespawnFallback.yaw());
        assertEquals(0, bridge.findRespawnCalls);

        // Missing bed / empty respawn position falls back to overworld shared spawn.
        bridge.respawnDimension = Level.OVERWORLD;
        bridge.respawnResult = Optional.empty();
        DeadVaultLoginRescue.RescueDestination missingBedFallback =
                DeadVaultLoginRescue.resolveSafeDestination(bridge);
        assertNotNull(missingBedFallback);
        assertFalse(missingBedFallback.fromRespawn());
        assertEquals(Level.OVERWORLD, missingBedFallback.dimension());
        assertEquals(1, bridge.findRespawnCalls);
    }

    @Test
    void pendingRescueMapCleansUpOnConsumeLogoutAndServerStop() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID playerC = UUID.randomUUID();
        DeadVaultLoginRescue.RescueDestination destA =
                new DeadVaultLoginRescue.RescueDestination(Level.OVERWORLD, 1.5D, 65.0D, 2.5D, 90.0F, true);
        DeadVaultLoginRescue.RescueDestination destB =
                new DeadVaultLoginRescue.RescueDestination(Level.OVERWORLD, 3.5D, 66.0D, 4.5D, 0.0F, false);

        DeadVaultLoginRescue.markPendingRescue(playerA, destA);
        DeadVaultLoginRescue.markPendingRescue(playerB, destB);
        DeadVaultLoginRescue.markPendingRescue(playerC, destB);
        assertEquals(3, DeadVaultLoginRescue.pendingRescueCount());

        // Login consumes once and returns the stored rescue destination.
        assertEquals(destA, DeadVaultLoginRescue.consumePendingRescue(playerA));
        assertNull(DeadVaultLoginRescue.consumePendingRescue(playerA));
        assertFalse(DeadVaultLoginRescue.isPendingRescue(playerA));
        assertEquals(2, DeadVaultLoginRescue.pendingRescueCount());

        // Aborted login / logout clears entry.
        DeadVaultLoginRescue.clearPendingRescue(playerB);
        assertFalse(DeadVaultLoginRescue.isPendingRescue(playerB));
        assertEquals(1, DeadVaultLoginRescue.pendingRescueCount());

        // Server stop clears remaining entries across singleplayer world switches.
        DeadVaultLoginRescue.onServerStopped(new ServerStoppedEvent(null));
        assertEquals(0, DeadVaultLoginRescue.pendingRescueCount());
        assertFalse(DeadVaultLoginRescue.isPendingRescue(playerC));
    }

    @Test
    void postLoginRescueRestoresAdventureModeDismountsPassengerAndSendsNotice() {
        final class FakeLoginBridge implements DeadVaultLoginRescue.LoginPostRescueBridge {
            boolean passenger;
            GameType currentGameMode = GameType.SURVIVAL;
            GameType defaultGameMode = GameType.SURVIVAL;
            int dismountCalls;
            DeadVaultLoginRescue.RescueDestination teleportedTo;
            GameType appliedGameMode;
            int noticeCalls;

            @Override
            public boolean isPassenger() {
                return passenger;
            }

            @Override
            public void dismountAndCleanupVehicle() {
                dismountCalls++;
                passenger = false;
            }

            @Override
            public void teleportTo(DeadVaultLoginRescue.RescueDestination destination) {
                teleportedTo = destination;
            }

            @Override
            public GameType currentGameMode() {
                return currentGameMode;
            }

            @Override
            public GameType defaultGameMode() {
                return defaultGameMode;
            }

            @Override
            public void setGameMode(GameType gameMode) {
                appliedGameMode = gameMode;
                currentGameMode = gameMode;
            }

            @Override
            public void sendRescueNotice() {
                noticeCalls++;
            }
        }

        // Case 1: Adventure mode (e.g., Rebirth vault) restored to server default (Survival).
        UUID adventurePlayer = UUID.randomUUID();
        DeadVaultLoginRescue.RescueDestination spawnDest =
                new DeadVaultLoginRescue.RescueDestination(Level.OVERWORLD, 10.5D, 70.0D, -19.5D, 45.0F, true);
        DeadVaultLoginRescue.markPendingRescue(adventurePlayer, spawnDest);
        FakeLoginBridge adventureBridge = new FakeLoginBridge();
        adventureBridge.currentGameMode = GameType.ADVENTURE;
        adventureBridge.defaultGameMode = GameType.SURVIVAL;

        assertTrue(DeadVaultLoginRescue.applyPostLoginRescue(adventurePlayer, adventureBridge));
        assertEquals(GameType.SURVIVAL, adventureBridge.appliedGameMode);
        assertEquals(0, adventureBridge.dismountCalls);
        assertNull(adventureBridge.teleportedTo);
        assertEquals(1, adventureBridge.noticeCalls);

        // Case 2: Creative mode is left untouched.
        UUID creativePlayer = UUID.randomUUID();
        DeadVaultLoginRescue.markPendingRescue(creativePlayer, spawnDest);
        FakeLoginBridge creativeBridge = new FakeLoginBridge();
        creativeBridge.currentGameMode = GameType.CREATIVE;
        assertTrue(DeadVaultLoginRescue.applyPostLoginRescue(creativePlayer, creativeBridge));
        assertNull(creativeBridge.appliedGameMode);
        assertEquals(1, creativeBridge.noticeCalls);

        // Case 3: Mounted passenger (RootVehicle re-attached at vault coords) is dismounted and re-teleported.
        UUID mountedPlayer = UUID.randomUUID();
        DeadVaultLoginRescue.markPendingRescue(mountedPlayer, spawnDest);
        FakeLoginBridge mountedBridge = new FakeLoginBridge();
        mountedBridge.passenger = true;
        mountedBridge.currentGameMode = GameType.ADVENTURE;
        mountedBridge.defaultGameMode = GameType.SURVIVAL;

        assertTrue(DeadVaultLoginRescue.applyPostLoginRescue(mountedPlayer, mountedBridge));
        assertEquals(1, mountedBridge.dismountCalls);
        assertEquals(spawnDest, mountedBridge.teleportedTo);
        assertEquals(GameType.SURVIVAL, mountedBridge.appliedGameMode);
        assertEquals(1, mountedBridge.noticeCalls);

        // Case 4: Non-rescued player triggers nothing.
        FakeLoginBridge normalBridge = new FakeLoginBridge();
        normalBridge.passenger = true;
        normalBridge.currentGameMode = GameType.ADVENTURE;
        assertFalse(DeadVaultLoginRescue.applyPostLoginRescue(UUID.randomUUID(), normalBridge));
        assertEquals(0, normalBridge.dismountCalls);
        assertNull(normalBridge.teleportedTo);
        assertNull(normalBridge.appliedGameMode);
        assertEquals(0, normalBridge.noticeCalls);
    }

    @Test
    void layoutsPreflightPassesAllElevenShippedVaultJarsAndRejectsMutations() throws Exception {
        int checkedJars = 0;
        Map<String, ClassNode> sampleNodes = null;
        try (var files = Files.list(Path.of("libs"))) {
            List<Path> vaultJars = files
                    .filter(path -> path.getFileName().toString().startsWith("the_vault-")
                            && path.toString().endsWith(".jar"))
                    .sorted()
                    .toList();
            for (Path jarPath : vaultJars) {
                Map<String, ClassNode> nodes = readVaultClasses(jarPath);
                MixinTargetPreflight.ClassLookup lookup = nodes::get;
                assertEquals(
                        List.of(),
                        DeadVaultLoginRescueLayouts.problems(lookup),
                        "DeadVaultLoginRescueLayouts must accept " + jarPath.getFileName()
                );
                if (sampleNodes == null) {
                    sampleNodes = nodes;
                }
                checkedJars++;
            }
        }
        assertEquals(11, checkedJars, "all 11 shipped the_vault JARs in libs/ must be verified");
        assertNotNull(sampleNodes);

        // Mutation 1: missing VirtualWorld.isMarkedForDeletion
        Map<String, ClassNode> missingDeletionFlag = copyNodes(sampleNodes);
        missingDeletionFlag.get(DeadVaultLoginRescueLayouts.VIRTUAL_WORLD).methods
                .removeIf(method -> "isMarkedForDeletion".equals(method.name));
        assertTrue(DeadVaultLoginRescueLayouts.problems(missingDeletionFlag::get).stream()
                .anyMatch(p -> p.contains("isMarkedForDeletion")));

        // Mutation 2: missing Vault.FINISHED
        Map<String, ClassNode> missingFinished = copyNodes(sampleNodes);
        missingFinished.get(DeadVaultLoginRescueLayouts.VAULT).fields
                .removeIf(field -> "FINISHED".equals(field.name));
        assertTrue(DeadVaultLoginRescueLayouts.problems(missingFinished::get).stream()
                .anyMatch(p -> p.contains("FINISHED")));

        // Mutation 3: missing ServerVaults class
        Map<String, ClassNode> missingServerVaults = copyNodes(sampleNodes);
        missingServerVaults.remove(DeadVaultLoginRescueLayouts.SERVER_VAULTS);
        assertTrue(DeadVaultLoginRescueLayouts.problems(missingServerVaults::get).stream()
                .anyMatch(p -> p.contains(DeadVaultLoginRescueLayouts.SERVER_VAULTS)));

        // Mutation 4: missing IDataObject.has
        Map<String, ClassNode> missingHas = copyNodes(sampleNodes);
        missingHas.get(DeadVaultLoginRescueLayouts.IDATA_OBJECT).methods
                .removeIf(method -> "has".equals(method.name));
        assertTrue(DeadVaultLoginRescueLayouts.problems(missingHas::get).stream()
                .anyMatch(p -> p.contains(".has")));
    }

    private static ResourceKey<Level> dim(String namespace, String path) {
        return ResourceKey.create(Registry.DIMENSION_REGISTRY, new ResourceLocation(namespace, path));
    }

    private static Map<String, ClassNode> readVaultClasses(Path jarPath) throws Exception {
        List<String> names = List.of(
                DeadVaultLoginRescueLayouts.VIRTUAL_WORLD,
                DeadVaultLoginRescueLayouts.SERVER_VAULTS,
                DeadVaultLoginRescueLayouts.VAULT,
                DeadVaultLoginRescueLayouts.IDATA_OBJECT
        );
        Map<String, ClassNode> nodes = new HashMap<>();
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            for (String internalName : names) {
                ZipEntry entry = zip.getEntry(internalName + ".class");
                if (entry == null) {
                    continue;
                }
                try (var in = zip.getInputStream(entry)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(in.readAllBytes()).accept(node, ClassReader.SKIP_CODE);
                    nodes.put(internalName, node);
                }
            }
        }
        return nodes;
    }

    private static Map<String, ClassNode> copyNodes(Map<String, ClassNode> original) {
        Map<String, ClassNode> copy = new HashMap<>();
        for (Map.Entry<String, ClassNode> entry : original.entrySet()) {
            ClassNode src = entry.getValue();
            ClassNode dst = new ClassNode();
            dst.name = src.name;
            dst.superName = src.superName;
            dst.access = src.access;
            dst.fields.addAll(src.fields);
            dst.methods.addAll(src.methods);
            copy.put(entry.getKey(), dst);
        }
        return copy;
    }

    private static ServerLevel allocateFakeServerLevel() {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            var field = unsafeClass.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object unsafe = field.get(null);
            var allocateInstance = unsafeClass.getMethod("allocateInstance", Class.class);
            return (ServerLevel) allocateInstance.invoke(unsafe, ServerLevel.class);
        } catch (Exception failure) {
            throw new AssertionError("Failed to allocate ServerLevel stub for unit test", failure);
        }
    }
}
