package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import com.mojang.authlib.GameProfile;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import iskallia.vault.core.vault.Vault;
import iskallia.vault.core.world.storage.VirtualWorld;
import iskallia.vault.world.data.ServerVaults;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

/**
 * Rescues players logging in whose saved dimension is a dead, missing, deleting, or finished
 * Vault Hunters dimension ({@code the_vault:vault_<uuid>}).
 *
 * <p>Without this guard, vanilla {@code PlayerList#placeNewPlayer} falls back to
 * {@link Level#OVERWORLD} while keeping the player's raw Vault coordinates, causing void
 * deaths on Sky Vaults or suffocation inside terrain in normal worlds.
 *
 * <p>Direct {@code iskallia.vault.*} bytecode references are isolated in a lazy nested class
 * ({@link VaultHuntersProbe}) so this class can safely be loaded and registered on
 * {@code MinecraftForge.EVENT_BUS} even if Vault Hunters is not present.
 */
public final class DeadVaultLoginRescue {
    public static final String VAULT_NAMESPACE = "the_vault";
    public static final String VAULT_PATH_PREFIX = "vault_";
    public static final String RESCUE_NOTICE_TEXT =
            "Your previous vault has ended, so you were returned to a safe spawn point.";

    private static final int CANONICAL_UUID_LENGTH = 36;
    private static final Map<UUID, RescueDestination> PENDING_RESCUES = new ConcurrentHashMap<>();
    private static final LongAdder RESCUED_COUNT = new LongAdder();

    private DeadVaultLoginRescue() {
    }

    enum DeadVaultReason {
        MISSING_LEVEL("dimension not loaded"),
        MARKED_FOR_DELETION("virtual world marked for deletion"),
        MISSING_VAULT("no active ServerVaults entry"),
        FINISHED_VAULT("vault already finished");

        private final String description;

        DeadVaultReason(String description) {
            this.description = description;
        }

        String description() {
            return description;
        }
    }

    @FunctionalInterface
    interface VaultWorldProbe {
        DeadVaultReason inspectLoadedVaultLevel(ServerLevel level, UUID vaultUuid);
    }

    record RescueDestination(
            ResourceKey<Level> dimension,
            double x,
            double y,
            double z,
            float yaw,
            boolean fromRespawn
    ) {
    }

    interface DestinationBridge {
        ResourceKey<Level> respawnDimension();

        BlockPos respawnPosition();

        float respawnAngle();

        boolean isRespawnForced();

        boolean isDimensionLoaded(ResourceKey<Level> dimension);

        Optional<Vec3> findRespawnPosition(
                ResourceKey<Level> dimension,
                BlockPos respawnPos,
                float angle,
                boolean forced
        );

        ResourceKey<Level> overworldDimension();

        BlockPos overworldSharedSpawnPos();

        float overworldSharedSpawnAngle();
    }

    interface LoginPostRescueBridge {
        boolean isPassenger();

        void dismountAndCleanupVehicle();

        void teleportTo(RescueDestination destination);

        GameType currentGameMode();

        GameType defaultGameMode();

        void setGameMode(GameType gameMode);

        void sendRescueNotice();
    }

    /**
     * Extracts the canonical vault {@link UUID} from a {@code the_vault:vault_<uuid>}
     * dimension key, or returns {@code null} for any non-vault dimension.
     */
    public static UUID extractVaultUuid(ResourceKey<Level> dimension) {
        return dimension == null ? null : extractVaultUuid(dimension.location());
    }

    /**
     * Extracts the canonical vault {@link UUID} from a {@code the_vault:vault_<uuid>}
     * dimension location, or returns {@code null} for any non-vault dimension.
     */
    public static UUID extractVaultUuid(ResourceLocation location) {
        if (location == null || !VAULT_NAMESPACE.equals(location.getNamespace())) {
            return null;
        }
        String path = location.getPath();
        if (path == null || !path.startsWith(VAULT_PATH_PREFIX)) {
            return null;
        }
        String rawUuid = path.substring(VAULT_PATH_PREFIX.length());
        if (rawUuid.length() != CANONICAL_UUID_LENGTH) {
            return null;
        }
        try {
            return UUID.fromString(rawUuid);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public static boolean isVaultDimension(ResourceKey<Level> dimension) {
        return extractVaultUuid(dimension) != null;
    }

    public static boolean isVaultDimension(ResourceLocation location) {
        return extractVaultUuid(location) != null;
    }

    /**
     * Called from {@code PlayerList#placeNewPlayer} immediately after the saved dimension key
     * is resolved and before {@code server.getLevel(dimension)} is looked up.
     */
    public static ResourceKey<Level> resolveLoginDimension(
            MinecraftServer server,
            ServerPlayer player,
            ResourceKey<Level> savedDimension
    ) {
        if (server == null || player == null || savedDimension == null) {
            return savedDimension;
        }
        DeadVaultReason reason = classifyVaultDimension(
                savedDimension,
                server::getLevel,
                VaultHuntersProbe.INSTANCE
        );
        if (reason == null) {
            return savedDimension;
        }

        RescueDestination destination = resolveSafeDestination(new ServerDestinationBridge(server, player));
        if (destination == null) {
            return Level.OVERWORLD;
        }

        player.moveTo(destination.x(), destination.y(), destination.z(), destination.yaw(), 0.0F);
        if (!destination.fromRespawn()) {
            ServerLevel targetLevel = server.getLevel(destination.dimension());
            if (targetLevel != null) {
                while (!targetLevel.noCollision(player) && player.getY() < targetLevel.getMaxBuildHeight()) {
                    player.setPos(player.getX(), player.getY() + 1.0D, player.getZ());
                }
            }
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;

        RescueDestination finalDestination = new RescueDestination(
                destination.dimension(),
                player.getX(),
                player.getY(),
                player.getZ(),
                destination.yaw(),
                destination.fromRespawn()
        );
        markPendingRescue(player.getUUID(), finalDestination);
        RESCUED_COUNT.increment();
        VHAccelerator.LOGGER.warn(
                "[VHA][VaultCompat] Rescued player {} from dead vault dimension {} ({}) to {} at ({}, {}, {})",
                resolvePlayerName(player),
                savedDimension.location(),
                reason.description(),
                destination.dimension().location(),
                String.format(Locale.ROOT, "%.2f", player.getX()),
                String.format(Locale.ROOT, "%.2f", player.getY()),
                String.format(Locale.ROOT, "%.2f", player.getZ())
        );
        return destination.dimension();
    }

    static DeadVaultReason classifyVaultDimension(
            ResourceKey<Level> dimension,
            Function<ResourceKey<Level>, ServerLevel> levelLookup,
            VaultWorldProbe probe
    ) {
        UUID vaultUuid = extractVaultUuid(dimension);
        if (vaultUuid == null) {
            return null;
        }
        ServerLevel level = levelLookup.apply(dimension);
        if (level == null) {
            return DeadVaultReason.MISSING_LEVEL;
        }
        if (probe == null) {
            return null;
        }
        try {
            return probe.inspectLoadedVaultLevel(level, vaultUuid);
        } catch (RuntimeException | LinkageError failure) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][VaultCompat] Skipped vault state inspection for {}: {}",
                    dimension.location(),
                    failure.toString()
            );
            return null;
        }
    }

    static RescueDestination resolveSafeDestination(DestinationBridge bridge) {
        ResourceKey<Level> respawnDim = bridge.respawnDimension();
        BlockPos respawnPos = bridge.respawnPosition();
        if (respawnDim != null
                && respawnPos != null
                && !isVaultDimension(respawnDim)
                && bridge.isDimensionLoaded(respawnDim)) {
            float angle = bridge.respawnAngle();
            Optional<Vec3> safePos = bridge.findRespawnPosition(
                    respawnDim,
                    respawnPos,
                    angle,
                    bridge.isRespawnForced()
            );
            if (safePos.isPresent()) {
                Vec3 pos = safePos.get();
                return new RescueDestination(respawnDim, pos.x, pos.y, pos.z, angle, true);
            }
        }

        ResourceKey<Level> overworldDim = bridge.overworldDimension();
        BlockPos sharedSpawn = bridge.overworldSharedSpawnPos();
        if (overworldDim == null || sharedSpawn == null) {
            return null;
        }
        return new RescueDestination(
                overworldDim,
                sharedSpawn.getX() + 0.5D,
                sharedSpawn.getY() + 0.1D,
                sharedSpawn.getZ() + 0.5D,
                bridge.overworldSharedSpawnAngle(),
                false
        );
    }

    /**
     * Forge event handler registered on {@code MinecraftForge.EVENT_BUS}.
     * Completes post-login rescue housekeeping for players redirected from a dead vault:
     * dismounts and re-teleports players whose saved {@code RootVehicle} pulled them back to raw
     * vault coordinates, restores Adventure mode (e.g., Rebirth vaults) to the server default game
     * type, and sends the gold chat notice.
     */
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event == null || !(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        applyPostLoginRescue(player.getUUID(), new ServerLoginPostRescueBridge(player));
    }

    static boolean applyPostLoginRescue(UUID playerId, LoginPostRescueBridge bridge) {
        RescueDestination destination = consumePendingRescue(playerId);
        if (destination == null) {
            return false;
        }
        if (bridge.isPassenger()) {
            bridge.dismountAndCleanupVehicle();
            bridge.teleportTo(destination);
        }
        if (bridge.currentGameMode() == GameType.ADVENTURE) {
            GameType defaultMode = bridge.defaultGameMode();
            if (defaultMode != null && defaultMode != GameType.ADVENTURE) {
                bridge.setGameMode(defaultMode);
            }
        }
        bridge.sendRescueNotice();
        return true;
    }

    /**
     * Forge event handler registered on {@code MinecraftForge.EVENT_BUS}.
     * Cleans up pending rescue entries if a rescued player disconnects before login completes.
     */
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event == null || event.getPlayer() == null) {
            return;
        }
        clearPendingRescue(event.getPlayer().getUUID());
    }

    /**
     * Forge event handler registered on {@code MinecraftForge.EVENT_BUS}.
     * Clears pending state across integrated-server world switches.
     */
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAllPendingRescues();
    }

    static void markPendingRescue(UUID playerId, RescueDestination destination) {
        if (playerId != null && destination != null) {
            PENDING_RESCUES.put(playerId, destination);
        }
    }

    static RescueDestination consumePendingRescue(UUID playerId) {
        return playerId == null ? null : PENDING_RESCUES.remove(playerId);
    }

    static void clearPendingRescue(UUID playerId) {
        if (playerId != null) {
            PENDING_RESCUES.remove(playerId);
        }
    }

    static void clearAllPendingRescues() {
        PENDING_RESCUES.clear();
    }

    static boolean isPendingRescue(UUID playerId) {
        return playerId != null && PENDING_RESCUES.containsKey(playerId);
    }

    static int pendingRescueCount() {
        return PENDING_RESCUES.size();
    }

    public static long rescuedPlayers() {
        return RESCUED_COUNT.sum();
    }

    public static void resetForTest() {
        PENDING_RESCUES.clear();
        RESCUED_COUNT.reset();
    }

    private static String resolvePlayerName(ServerPlayer player) {
        GameProfile profile = player.getGameProfile();
        if (profile != null && profile.getName() != null && !profile.getName().isEmpty()) {
            return profile.getName();
        }
        return player.getStringUUID();
    }

    private static final class ServerDestinationBridge implements DestinationBridge {
        private final MinecraftServer server;
        private final ServerPlayer player;

        private ServerDestinationBridge(MinecraftServer server, ServerPlayer player) {
            this.server = server;
            this.player = player;
        }

        @Override
        public ResourceKey<Level> respawnDimension() {
            return player.getRespawnDimension();
        }

        @Override
        public BlockPos respawnPosition() {
            return player.getRespawnPosition();
        }

        @Override
        public float respawnAngle() {
            return player.getRespawnAngle();
        }

        @Override
        public boolean isRespawnForced() {
            return player.isRespawnForced();
        }

        @Override
        public boolean isDimensionLoaded(ResourceKey<Level> dimension) {
            return server.getLevel(dimension) != null;
        }

        @Override
        public Optional<Vec3> findRespawnPosition(
                ResourceKey<Level> dimension,
                BlockPos respawnPos,
                float angle,
                boolean forced
        ) {
            ServerLevel level = server.getLevel(dimension);
            if (level == null) {
                return Optional.empty();
            }
            return Player.findRespawnPositionAndUseSpawnBlock(level, respawnPos, angle, forced, true);
        }

        @Override
        public ResourceKey<Level> overworldDimension() {
            ServerLevel overworld = server.overworld();
            return overworld == null ? null : overworld.dimension();
        }

        @Override
        public BlockPos overworldSharedSpawnPos() {
            ServerLevel overworld = server.overworld();
            return overworld == null ? null : overworld.getSharedSpawnPos();
        }

        @Override
        public float overworldSharedSpawnAngle() {
            ServerLevel overworld = server.overworld();
            return overworld == null ? 0.0F : overworld.getSharedSpawnAngle();
        }
    }

    private static final class ServerLoginPostRescueBridge implements LoginPostRescueBridge {
        private final ServerPlayer player;

        private ServerLoginPostRescueBridge(ServerPlayer player) {
            this.player = player;
        }

        @Override
        public boolean isPassenger() {
            return player.isPassenger();
        }

        @Override
        public void dismountAndCleanupVehicle() {
            Entity current = player.getVehicle();
            player.stopRiding();
            for (int depth = 0; depth < 16 && current != null; depth++) {
                if (current instanceof Player || !current.getPassengers().isEmpty()) {
                    break;
                }
                Entity parent = current.getVehicle();
                current.stopRiding();
                current.discard();
                current = parent;
            }
        }

        @Override
        public void teleportTo(RescueDestination destination) {
            MinecraftServer server = player.getServer();
            ServerLevel targetLevel = server != null ? server.getLevel(destination.dimension()) : null;
            if (targetLevel != null) {
                player.teleportTo(
                        targetLevel,
                        destination.x(),
                        destination.y(),
                        destination.z(),
                        destination.yaw(),
                        0.0F
                );
            } else {
                player.teleportTo(destination.x(), destination.y(), destination.z());
            }
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0.0F;
        }

        @Override
        public GameType currentGameMode() {
            return player.gameMode != null ? player.gameMode.getGameModeForPlayer() : null;
        }

        @Override
        public GameType defaultGameMode() {
            MinecraftServer server = player.getServer();
            return server != null ? server.getDefaultGameType() : null;
        }

        @Override
        public void setGameMode(GameType gameMode) {
            player.setGameMode(gameMode);
        }

        @Override
        public void sendRescueNotice() {
            player.displayClientMessage(
                    new TextComponent(RESCUE_NOTICE_TEXT).withStyle(ChatFormatting.GOLD),
                    false
            );
        }
    }

    /**
     * Isolated holder for direct Vault Hunters API references so outer class loading
     * does not require {@code the_vault} to be present on the classpath.
     */
    private static final class VaultHuntersProbe implements VaultWorldProbe {
        static final VaultHuntersProbe INSTANCE = new VaultHuntersProbe();

        @Override
        public DeadVaultReason inspectLoadedVaultLevel(ServerLevel level, UUID vaultUuid) {
            if (level instanceof VirtualWorld virtualWorld && virtualWorld.isMarkedForDeletion()) {
                return DeadVaultReason.MARKED_FOR_DELETION;
            }
            Optional<Vault> vault = ServerVaults.get(level);
            if (vault.isEmpty() && vaultUuid != null) {
                vault = ServerVaults.get(vaultUuid);
            }
            if (vault.isEmpty()) {
                return DeadVaultReason.MISSING_VAULT;
            }
            if (vault.get().has(Vault.FINISHED)) {
                return DeadVaultReason.FINISHED_VAULT;
            }
            return null;
        }
    }
}
