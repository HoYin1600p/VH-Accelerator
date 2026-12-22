package dev.hoyin1600p.vhaccelerator.client.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ServerPackReuseCacheTest {
    private static final String URL = "https://example.invalid/pack.zip";
    private static final String SHA1 = "0123456789abcdef0123456789abcdef01234567";
    private static final String OTHER = "fedcba9876543210fedcba9876543210fedcba98";

    private static ServerPackReuseCache applied() {
        ServerPackReuseCache cache = new ServerPackReuseCache(true);
        cache.markApplied(cache.beginApply(), URL, SHA1);
        return cache;
    }

    @Test
    void offByDefault() {
        ServerPackReuseCache cache = ServerPackReuseCache.shared();
        cache.markApplied(cache.beginApply(), URL, SHA1);

        assertFalse(cache.canReuse(SHA1));
        assertTrue(cache.applied().isEmpty());
    }

    @Test
    void sameHashIsReusedInEitherCase() {
        ServerPackReuseCache cache = applied();

        assertTrue(cache.canReuse(SHA1));
        assertTrue(cache.canReuse(SHA1.toUpperCase()));
        assertEquals(URL, cache.applied().orElseThrow().url());
    }

    @Test
    void differentOrMalformedHashIsNotReused() {
        ServerPackReuseCache cache = applied();

        assertFalse(cache.canReuse(OTHER));
        assertFalse(cache.canReuse(""));
        assertFalse(cache.canReuse(null));
    }

    @Test
    void packWithoutHashIsNeverRemembered() {
        ServerPackReuseCache cache = new ServerPackReuseCache(true);
        cache.markApplied(cache.beginApply(), URL, "");

        assertTrue(cache.applied().isEmpty());
    }

    @Test
    void clearForgetsThePack() {
        ServerPackReuseCache cache = applied();
        cache.clear();

        assertFalse(cache.canReuse(SHA1));
    }

    @Test
    void newApplyForgetsThePreviousPack() {
        ServerPackReuseCache cache = applied();
        cache.beginApply();

        assertFalse(cache.canReuse(SHA1));
    }

    @Test
    void lateCompletionIsIgnored() {
        ServerPackReuseCache cache = new ServerPackReuseCache(true);
        long beforeClear = cache.beginApply();
        cache.clear();
        cache.markApplied(beforeClear, URL, SHA1);
        assertFalse(cache.canReuse(SHA1));

        long superseded = cache.beginApply();
        cache.beginApply();
        cache.markApplied(superseded, URL, SHA1);
        assertFalse(cache.canReuse(SHA1));
    }
}
