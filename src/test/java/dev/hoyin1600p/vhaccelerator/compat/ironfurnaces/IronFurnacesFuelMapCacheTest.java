package dev.hoyin1600p.vhaccelerator.compat.ironfurnaces;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IronFurnacesFuelMapCacheTest {
    private final AtomicInteger builds = new AtomicInteger();

    // A null key avoids bootstrapping the item registry; only map behaviour is under test.
    private final Supplier<Map<Item, Integer>> source = () -> {
        Map<Item, Integer> map = new HashMap<>();
        map.put(null, builds.incrementAndGet());
        return map;
    };

    @BeforeEach
    @AfterEach
    void reset() {
        IronFurnacesFuelMapCache.clear();
    }

    @Test
    void buildsOnceAndReusesTheMap() {
        Map<Item, Integer> first = IronFurnacesFuelMapCache.load(source);

        assertSame(first, IronFurnacesFuelMapCache.load(source));
        assertSame(first, IronFurnacesFuelMapCache.getFuelMap());
        assertEquals(1, builds.get());
    }

    @Test
    void cachedMapIsReadOnly() {
        Map<Item, Integer> map = IronFurnacesFuelMapCache.load(source);

        assertThrows(UnsupportedOperationException.class, () -> map.put(null, 5));
        assertThrows(UnsupportedOperationException.class, map::clear);
    }

    @Test
    void clearForcesARebuild() {
        assertEquals(1, IronFurnacesFuelMapCache.load(source).get(null));

        IronFurnacesFuelMapCache.clear();

        assertEquals(2, IronFurnacesFuelMapCache.load(source).get(null));
    }
}
