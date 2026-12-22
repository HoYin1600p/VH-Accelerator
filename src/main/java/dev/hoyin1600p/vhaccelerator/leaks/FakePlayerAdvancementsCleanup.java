package dev.hoyin1600p.vhaccelerator.leaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.mixin.leaks.PlayerAdvancementsAccessor;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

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
@Mod.EventBusSubscriber(modid = VHAccelerator.MOD_ID)
public final class FakePlayerAdvancementsCleanup {
    static final int MAX_TRACKED = 512;

    /** Access-ordered, so the least recently used tracker is first. Guarded by itself. */
    private static final Map<UUID, PlayerAdvancements> FAKE_ADVANCEMENTS =
            new LinkedHashMap<>(16, 0.75F, true);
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
        PlayerAdvancements advancements = lookup(uuid);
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
            track(uuid, advancements);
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

    static PlayerAdvancements lookup(UUID uuid) {
        synchronized (FAKE_ADVANCEMENTS) {
            return FAKE_ADVANCEMENTS.get(uuid);
        }
    }

    /**
     * Evicted trackers only stop listening: a live FakePlayer may still hold one, so its player
     * must stay set.
     */
    static void track(UUID uuid, PlayerAdvancements advancements) {
        List<PlayerAdvancements> evicted = new ArrayList<>(1);
        synchronized (FAKE_ADVANCEMENTS) {
            FAKE_ADVANCEMENTS.put(uuid, advancements);
            Iterator<PlayerAdvancements> oldest = FAKE_ADVANCEMENTS.values().iterator();
            while (FAKE_ADVANCEMENTS.size() > MAX_TRACKED) {
                evicted.add(oldest.next());
                oldest.remove();
            }
        }
        evicted.forEach(FakePlayerAdvancementsCleanup::stopListeningQuietly);
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        // A null player means /reload; a non-null one is a single login.
        if (event.getPlayer() == null) {
            clearOnDatapackReload();
        }
    }

    /** Drops every tracker, since each still refers to the pre-reload advancement tree. */
    public static void clearOnDatapackReload() {
        List<PlayerAdvancements> stale = drain();
        stale.forEach(FakePlayerAdvancementsCleanup::stopListeningQuietly);
        if (!stale.isEmpty()) {
            CoreLeakFixMetrics.recordFakePlayerAdvancementsDetached(stale.size());
        }
    }

    private static List<PlayerAdvancements> drain() {
        synchronized (FAKE_ADVANCEMENTS) {
            List<PlayerAdvancements> all = new ArrayList<>(FAKE_ADVANCEMENTS.values());
            FAKE_ADVANCEMENTS.clear();
            return all;
        }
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
        List<PlayerAdvancements> leaving = new ArrayList<>();
        synchronized (FAKE_ADVANCEMENTS) {
            Iterator<PlayerAdvancements> iterator = FAKE_ADVANCEMENTS.values().iterator();
            while (iterator.hasNext()) {
                PlayerAdvancements advancements = iterator.next();
                ServerPlayer owner = ((PlayerAdvancementsAccessor) advancements).vhaccelerator$getPlayer();
                if (owner == null || owner.level == unloadingLevel) {
                    leaving.add(advancements);
                    iterator.remove();
                }
            }
        }
        leaving.forEach(FakePlayerAdvancementsCleanup::detachEntry);
        return leaving.size();
    }

    static int detachAll() {
        List<PlayerAdvancements> all = drain();
        all.forEach(FakePlayerAdvancementsCleanup::detachEntry);
        return all.size();
    }

    private static void stopListeningQuietly(PlayerAdvancements advancements) {
        try {
            advancements.stopListening();
        } catch (RuntimeException ignored) {
            // Best-effort cleanup.
        }
    }

    private static void detachEntry(PlayerAdvancements advancements) {
        stopListeningQuietly(advancements);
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
        synchronized (FAKE_ADVANCEMENTS) {
            return FAKE_ADVANCEMENTS.size();
        }
    }

    public static void clearForTests() {
        synchronized (FAKE_ADVANCEMENTS) {
            FAKE_ADVANCEMENTS.clear();
        }
    }
}
