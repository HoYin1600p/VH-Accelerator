package dev.hoyin1600p.vhaccelerator.client.cache.optin;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AtlasRectCacheTest {
    private static final ResourceLocation ATLAS = new ResourceLocation("textures/atlas/blocks.png");
    private static final ResourceLocation STONE = new ResourceLocation("block/stone");

    @TempDir
    Path directory;

    private AtlasRectCache cache() {
        return new AtlasRectCache(directory, true, AtlasRectCache.MAX_FILE_BYTES);
    }

    private static AtlasRectCache.Layout layout() {
        return new AtlasRectCache.Layout(64, 32, Map.of(STONE, new int[] {16, 0, 16, 16}));
    }

    @Test
    void offByDefault() {
        AtlasRectCache cache = new AtlasRectCache(directory);

        assertFalse(AtlasRectCache.enabled());
        assertFalse(cache.store(ATLAS, "hash", layout()));
        assertTrue(cache.load(ATLAS, "hash").isEmpty());
        assertFalse(Files.exists(cache.file(ATLAS)));
    }

    @Test
    void storedLayoutLoadsBack() {
        assertTrue(cache().store(ATLAS, "hash", layout()));
        AtlasRectCache.Layout loaded = cache().load(ATLAS, "hash").orElseThrow();

        assertEquals(64, loaded.width());
        assertEquals(32, loaded.height());
        assertEquals(1, loaded.rects().size());
        assertArrayEquals(new int[] {16, 0, 16, 16}, loaded.rects().get(STONE));
    }

    @Test
    void differentHashOrAtlasMisses() {
        assertTrue(cache().store(ATLAS, "hash", layout()));

        assertTrue(cache().load(ATLAS, "other").isEmpty());
        assertTrue(cache().load(new ResourceLocation("textures/atlas/signs.png"), "hash").isEmpty());
    }

    @Test
    void damagedOrTruncatedFileMisses() throws IOException {
        AtlasRectCache cache = cache();
        assertTrue(cache.store(ATLAS, "hash", layout()));
        byte[] good = Files.readAllBytes(cache.file(ATLAS));

        Files.write(cache.file(ATLAS), Arrays.copyOf(good, good.length - 4));
        assertTrue(cache.load(ATLAS, "hash").isEmpty());

        byte[] badChecksum = good.clone();
        badChecksum[good.length - 8] ^= 1;
        Files.write(cache.file(ATLAS), badChecksum);
        assertTrue(cache.load(ATLAS, "hash").isEmpty());

        Files.write(cache.file(ATLAS), new byte[] {1, 2, 3});
        assertTrue(cache.load(ATLAS, "hash").isEmpty());
    }

    @Test
    void rectOutsideTheAtlasIsNotStored() {
        AtlasRectCache.Layout outside = new AtlasRectCache.Layout(
                16, 16, Map.of(STONE, new int[] {8, 0, 16, 16}));

        assertFalse(cache().store(ATLAS, "hash", outside));
        assertFalse(Files.exists(cache().file(ATLAS)));
    }

    @Test
    void sizeCapAppliesToWritesAndReads() {
        AtlasRectCache small = new AtlasRectCache(directory, true, 16);

        assertFalse(small.store(ATLAS, "hash", layout()));
        assertTrue(cache().store(ATLAS, "hash", layout()));
        assertTrue(small.load(ATLAS, "hash").isEmpty());
    }

    @Test
    void contentHashFollowsPackingInputs() {
        Map<ResourceLocation, int[]> sizes = Map.of(STONE, new int[] {16, 16});
        String hash = AtlasRectCache.contentHash(sizes, 4, 1024, 1024);

        assertEquals(hash, AtlasRectCache.contentHash(sizes, 4, 1024, 1024));
        assertNotEquals(hash, AtlasRectCache.contentHash(sizes, 3, 1024, 1024));
        assertNotEquals(hash, AtlasRectCache.contentHash(
                Map.of(STONE, new int[] {32, 32}), 4, 1024, 1024));
    }
}
