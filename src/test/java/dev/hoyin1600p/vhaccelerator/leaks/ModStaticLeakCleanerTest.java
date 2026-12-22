package dev.hoyin1600p.vhaccelerator.leaks;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModStaticLeakCleanerTest {
    private static final Object GONE = new Object();
    private static final Object KEPT = new Object();

    static final class Tile {
        final Object level;

        Tile(Object level) {
            this.level = level;
        }
    }

    static final class Wires {
        static Object lastClientWorld;
        static Object lastClientNet;
    }

    static final class Events {
        static final Map<String, Tile> crusherMap = new HashMap<>();
    }

    static final class Backups {
        static Object minecraftServer;
    }

    static final class Cables {
        static final Map<String, Object> loadedCables = new HashMap<>();
    }

    static final class Interceptors {
        static final Set<Tile> interceptors = new HashSet<>();
    }

    static final class Network {
        static final Multimap<String, String> clientReceivables = HashMultimap.create();
    }

    static final class MobCache {
        static final AtomicInteger unloads = new AtomicInteger();

        static void unloadLevel() {
            unloads.incrementAndGet();
        }
    }

    /** Stands for a mod version whose fields were renamed. */
    static final class Reshaped {
    }

    private static final Map<String, Class<?>> FAKES = Map.of(
            "blusunrize.immersiveengineering.api.wires.GlobalWireNetwork", Wires.class,
            "blusunrize.immersiveengineering.common.EventHandler", Events.class,
            "net.creeperhost.ftbbackups.FTBBackups", Backups.class,
            "owmii.powah.block.cable.CableNet", Cables.class,
            "vazkii.botania.common.block.tile.string.TileRedStringInterceptor", Interceptors.class,
            "dev.architectury.networking.forge.NetworkManagerImpl", Network.class,
            "net.mehvahdjukaar.supplementaries.client.renderers.CapturedMobCache", MobCache.class);

    @BeforeEach
    void fill() {
        Wires.lastClientWorld = GONE;
        Wires.lastClientNet = new Object();
        Events.crusherMap.clear();
        Events.crusherMap.put("gone", new Tile(GONE));
        Events.crusherMap.put("kept", new Tile(KEPT));
        Backups.minecraftServer = new Object();
        Cables.loadedCables.clear();
        Cables.loadedCables.put("vault", new Object());
        Cables.loadedCables.put("overworld", new Object());
        Interceptors.interceptors.clear();
        Interceptors.interceptors.add(new Tile(GONE));
        Interceptors.interceptors.add(new Tile(KEPT));
        Network.clientReceivables.clear();
        Network.clientReceivables.put("player", "channel");
        MobCache.unloads.set(0);
    }

    private static ModStaticLeakCleaner allLoaded() {
        return new ModStaticLeakCleaner(modId -> true, FAKES::get);
    }

    @Test
    void serverLevelUnloadRemovesOnlyThatLevel() {
        allLoaded().serverLevelUnload(GONE, "vault", "example:vault");

        assertEquals(Set.of("kept"), Events.crusherMap.keySet());
        assertEquals(Set.of("overworld"), Cables.loadedCables.keySet());
        assertEquals(1, Interceptors.interceptors.size());
        assertNotNull(Backups.minecraftServer);
        assertNotNull(Wires.lastClientWorld);
        assertEquals(0, MobCache.unloads.get());
    }

    @Test
    void serverStopClearsServerReferences() {
        allLoaded().serverStopped();

        assertTrue(Events.crusherMap.isEmpty());
        assertTrue(Cables.loadedCables.isEmpty());
        assertTrue(Interceptors.interceptors.isEmpty());
        assertTrue(Network.clientReceivables.isEmpty());
        assertNull(Backups.minecraftServer);
        assertNotNull(Wires.lastClientWorld);
    }

    @Test
    void clientLevelUnloadKeepsAnotherLevelsWireNetwork() {
        ModStaticLeakCleaner cleaner = allLoaded();

        cleaner.clientLevelUnload(KEPT);
        assertNotNull(Wires.lastClientNet);

        cleaner.clientLevelUnload(GONE);
        assertNull(Wires.lastClientWorld);
        assertNull(Wires.lastClientNet);
        assertEquals(2, MobCache.unloads.get());
        assertEquals(2, Events.crusherMap.size());
    }

    @Test
    void clientDisconnectClearsClientReferences() {
        allLoaded().clientDisconnect();

        assertNull(Wires.lastClientWorld);
        assertNull(Wires.lastClientNet);
        assertEquals(1, MobCache.unloads.get());
        assertNotNull(Backups.minecraftServer);
    }

    @Test
    void absentModsAreNeverResolved() {
        AtomicInteger lookups = new AtomicInteger();
        ModStaticLeakCleaner cleaner = new ModStaticLeakCleaner(modId -> false, name -> {
            lookups.incrementAndGet();
            return FAKES.get(name);
        });

        cleaner.serverStopped();
        cleaner.clientDisconnect();

        assertEquals(0, lookups.get());
        assertNotNull(Backups.minecraftServer);
    }

    @Test
    void changedFieldsAreSkippedAndLookedUpOnce() {
        AtomicInteger lookups = new AtomicInteger();
        ModStaticLeakCleaner cleaner = new ModStaticLeakCleaner("ftbbackups2"::equals, name -> {
            lookups.incrementAndGet();
            return Reshaped.class;
        });

        assertDoesNotThrow(cleaner::serverStopped);
        assertDoesNotThrow(cleaner::serverStopped);

        assertEquals(1, lookups.get());
    }
}
