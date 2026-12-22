package dev.hoyin1600p.vhaccelerator.leaks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.hoyin1600p.vhaccelerator.mixin.leaks.PlayerAdvancementsAccessor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

class FakePlayerAdvancementsCleanupCapTest {
    /** Allocated without running a constructor; stands in for a woven tracker. */
    static final class CountingAdvancements extends PlayerAdvancements
            implements PlayerAdvancementsAccessor {
        int stops;
        int playerClears;

        private CountingAdvancements() {
            super(null, null, null, null, null);
        }

        @Override
        public void stopListening() {
            stops++;
        }

        @Override
        public ServerPlayer vhaccelerator$getPlayer() {
            return null;
        }

        @Override
        public void vhaccelerator$setPlayer(ServerPlayer player) {
            playerClears++;
        }
    }

    @BeforeAll
    static void fakeBootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Field guard = Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
        if (net.minecraft.core.Registry.REGISTRY.keySet().isEmpty()) {
            throw new IllegalStateException("Expected built-in registries");
        }
    }

    @BeforeEach
    @AfterEach
    void reset() {
        FakePlayerAdvancementsCleanup.clearForTests();
        CoreLeakFixMetrics.resetForTests();
    }

    private static CountingAdvancements allocate() throws ReflectiveOperationException {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (CountingAdvancements) ((Unsafe) field.get(null)).allocateInstance(CountingAdvancements.class);
    }

    private static List<CountingAdvancements> fill(int count) throws ReflectiveOperationException {
        List<CountingAdvancements> tracked = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            CountingAdvancements advancements = allocate();
            FakePlayerAdvancementsCleanup.track(new UUID(0L, i), advancements);
            tracked.add(advancements);
        }
        return tracked;
    }

    @Test
    void capEvictsLeastRecentlyUsedAndOnlyStopsItListening() throws Exception {
        assertEquals(512, FakePlayerAdvancementsCleanup.MAX_TRACKED);
        List<CountingAdvancements> tracked = fill(FakePlayerAdvancementsCleanup.MAX_TRACKED);

        // Touching the oldest makes the second oldest the next to go.
        assertSame(tracked.get(0), FakePlayerAdvancementsCleanup.lookup(new UUID(0L, 0L)));
        FakePlayerAdvancementsCleanup.track(new UUID(1L, 0L), allocate());

        assertEquals(FakePlayerAdvancementsCleanup.MAX_TRACKED,
                FakePlayerAdvancementsCleanup.trackedCountForTests());
        assertNull(FakePlayerAdvancementsCleanup.lookup(new UUID(0L, 1L)));
        assertEquals(1, tracked.get(1).stops);
        assertEquals(0, tracked.get(1).playerClears);
        assertEquals(0, tracked.get(0).stops);
    }

    @Test
    void datapackReloadDropsEveryTracker() throws Exception {
        List<CountingAdvancements> tracked = fill(3);

        FakePlayerAdvancementsCleanup.clearOnDatapackReload();

        assertEquals(0, FakePlayerAdvancementsCleanup.trackedCountForTests());
        for (CountingAdvancements advancements : tracked) {
            assertEquals(1, advancements.stops);
            assertEquals(0, advancements.playerClears);
        }
    }

    @Test
    void detachAllStopsAndUnbindsEveryTracker() throws Exception {
        List<CountingAdvancements> tracked = fill(2);

        assertEquals(2, FakePlayerAdvancementsCleanup.detachAll());

        for (CountingAdvancements advancements : tracked) {
            assertEquals(1, advancements.stops);
            assertEquals(1, advancements.playerClears);
        }
    }
}
