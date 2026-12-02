package dev.hoyin1600p.vhaccelerator.leaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.mixin.leaks.PlayerAdvancementsAccessor;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.world.WorldEvent;

/**
 * Isolates Forge {@link FakePlayer} advancement trackers out of
 * {@link PlayerList}'s persistent advancements map, stops them from registering
 * permanent listeners on {@code CriteriaTriggers}, and detaches them when their
 * level unloads or the server stops.
 *
 * <p>Also clears Forge's static {@code FakePlayerNetHandler.DUMMY_CONNECTION}
 * packet listener when it points to a {@link FakePlayer} in an unloading level
 * or stopped server so old levels are not pinned across dimension/world unloads.</p>
 */
public final class FakePlayerAdvancementsCleanup {
    private static final Map<UUID, PlayerAdvancements> FAKE_ADVANCEMENTS = new ConcurrentHashMap<>();
    private static volatile boolean dummyConnectionLookupAttempted;
    private static volatile Connection dummyConnection;

    /**
     * Stateless sentinel installed on Forge's static {@code FakePlayerNetHandler.DUMMY_CONNECTION}
     * when detaching a {@link FakePlayer} from an unloading level. {@link Connection#setListener}
     * rejects {@code null} via {@code Validate.notNull}, so installing this sentinel breaks the
     * strong reference chain to the old {@code FakePlayerNetHandler}/{@link FakePlayer}/level
     * without throwing or leaving {@code getPacketListener()} null.
     */
    private static final PacketListener NOOP_PACKET_LISTENER = new PacketListener() {
        @Override
        public void onDisconnect(Component reason) {
        }

        @Override
        public Connection getConnection() {
            return dummyConnection;
        }
    };

    private FakePlayerAdvancementsCleanup() {
    }

    public static PlayerAdvancements getOrCreate(
            PlayerList playerList,
            MinecraftServer server,
            ServerPlayer player) {
        UUID uuid = player.getUUID();
        PlayerAdvancements advancements = FAKE_ADVANCEMENTS.get(uuid);
        if (advancements == null) {
            File dir = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).toFile();
            File file = new File(dir, uuid + ".json");
            advancements = new PlayerAdvancements(
                    server.getFixerUpper(),
                    playerList,
                    server.getAdvancements(),
                    file,
                    player);
            advancements.stopListening();
            FAKE_ADVANCEMENTS.put(uuid, advancements);
            CoreLeakFixMetrics.recordFakePlayerAdvancementsIsolated();
            if (CoreLeakFixMetrics.claimFirstFakePlayerLog()) {
                VHAccelerator.LOGGER.info(
                        "[VHA][CoreLeaks] FakePlayer advancements isolation active (uuid={})",
                        uuid);
            }
        } else {
            advancements.setPlayer(player);
        }
        return advancements;
    }

    public static void onWorldUnload(WorldEvent.Unload event) {
        LevelAccessor level = event.getWorld();
        if (level == null || level.isClientSide()) {
            return;
        }
        int detached = detachForLevel(level);
        if (detached > 0) {
            CoreLeakFixMetrics.recordFakePlayerAdvancementsDetached(detached);
        }
        clearDummyConnectionIfMatching(level);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        int detached = detachAll();
        if (detached > 0) {
            CoreLeakFixMetrics.recordFakePlayerAdvancementsDetached(detached);
        }
        clearDummyConnectionIfMatching(null);
        CoreLeakFixMetrics.logSummary(VHAccelerator.LOGGER, "server_stopped");
    }

    static int detachForLevel(LevelAccessor unloadingLevel) {
        int detached = 0;
        Iterator<Map.Entry<UUID, PlayerAdvancements>> iterator = FAKE_ADVANCEMENTS.entrySet().iterator();
        while (iterator.hasNext()) {
            PlayerAdvancements advancements = iterator.next().getValue();
            ServerPlayer owner = ((PlayerAdvancementsAccessor) advancements).vhaccelerator$getPlayer();
            if (owner == null || owner.level == unloadingLevel) {
                detachEntry(advancements);
                iterator.remove();
                detached++;
            }
        }
        return detached;
    }

    static int detachAll() {
        int detached = 0;
        Iterator<Map.Entry<UUID, PlayerAdvancements>> iterator = FAKE_ADVANCEMENTS.entrySet().iterator();
        while (iterator.hasNext()) {
            detachEntry(iterator.next().getValue());
            iterator.remove();
            detached++;
        }
        return detached;
    }

    private static void detachEntry(PlayerAdvancements advancements) {
        try {
            advancements.stopListening();
        } catch (RuntimeException ignored) {
            // Best-effort cleanup during shutdown.
        }
        ((PlayerAdvancementsAccessor) advancements).vhaccelerator$setPlayer(null);
    }

    /**
     * Forge's {@code FakePlayer.FakePlayerNetHandler.DUMMY_CONNECTION} is a static
     * final {@link Connection} whose {@code packetListener} retains the most
     * recently constructed {@code FakePlayerNetHandler} (and its {@code FakePlayer}
     * and {@code ServerLevel}). Clear that listener if it points to the unloading
     * level (or unconditionally when {@code unloadingLevel == null} at server stop).
     */
    private static void clearDummyConnectionIfMatching(LevelAccessor unloadingLevel) {
        clearDummyConnectionIfMatching(resolveDummyConnection(), unloadingLevel);
    }

    static boolean clearDummyConnectionIfMatching(Connection connection, LevelAccessor unloadingLevel) {
        if (connection == null) {
            return false;
        }
        try {
            PacketListener listener = connection.getPacketListener();
            if (listener instanceof ServerGamePacketListenerImpl gameListener) {
                ServerPlayer player = gameListener.player;
                if (player instanceof FakePlayer
                        && (unloadingLevel == null || player.level == unloadingLevel)) {
                    connection.setListener(NOOP_PACKET_LISTENER);
                    return true;
                }
            }
        } catch (RuntimeException failure) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][CoreLeaks] Skipped FakePlayer dummy-connection cleanup on world unload: {}",
                    failure.toString());
        }
        return false;
    }

    static PacketListener noopPacketListenerForTests() {
        return NOOP_PACKET_LISTENER;
    }

    private static Connection resolveDummyConnection() {
        if (dummyConnectionLookupAttempted) {
            return dummyConnection;
        }
        dummyConnectionLookupAttempted = true;
        try {
            Class<?> handlerClass = Class.forName(
                    "net.minecraftforge.common.util.FakePlayer$FakePlayerNetHandler");
            Field field = handlerClass.getDeclaredField("DUMMY_CONNECTION");
            field.setAccessible(true);
            Object value = field.get(null);
            if (value instanceof Connection conn) {
                dummyConnection = conn;
            }
        } catch (ReflectiveOperationException ignored) {
            // Forge internal layout changed; keep safe no-op.
        }
        return dummyConnection;
    }

    public static int trackedCountForTests() {
        return FAKE_ADVANCEMENTS.size();
    }

    public static void clearForTests() {
        FAKE_ADVANCEMENTS.clear();
    }
}
