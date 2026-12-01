package dev.hoyin1600p.vhaccelerator.leaks;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;

/**
 * Lightweight, lock-free counters for vanilla and Forge core memory-leak fixes
 * so server operators and diagnostics can confirm each hook is active and
 * measure how many leaked references were reclaimed without per-tick log spam.
 */
public final class CoreLeakFixMetrics {
    private static final AtomicLong ENTITY_TICK_LIST_CLEARS = new AtomicLong();
    private static final AtomicLong ENTITY_TICK_LIST_ENTRIES = new AtomicLong();
    private static final AtomicLong FAKE_PLAYER_ADVANCEMENTS_ISOLATED = new AtomicLong();
    private static final AtomicLong FAKE_PLAYER_ADVANCEMENTS_DETACHED = new AtomicLong();
    private static final AtomicLong BRAIN_MEMORIES_CLEARED = new AtomicLong();
    private static final AtomicLong BRAIN_MEMORY_ENTRIES_CLEARED = new AtomicLong();
    private static final AtomicLong CLIENT_TARGET_REFS_CLEARED = new AtomicLong();
    private static final AtomicLong TEXTURE_BUFFERS_FREED_ON_ERROR = new AtomicLong();
    private static final AtomicBoolean LOGGED_FIRST_ENTITY_TICK_CLEAR = new AtomicBoolean();
    private static final AtomicBoolean LOGGED_FIRST_BRAIN_CLEAR = new AtomicBoolean();
    private static final AtomicBoolean LOGGED_FIRST_FAKE_PLAYER = new AtomicBoolean();

    private CoreLeakFixMetrics() {
    }

    public static void recordEntityTickListCleared(int entries) {
        ENTITY_TICK_LIST_CLEARS.incrementAndGet();
        if (entries > 0) {
            ENTITY_TICK_LIST_ENTRIES.addAndGet(entries);
        }
    }

    public static boolean claimFirstEntityTickClearLog() {
        return LOGGED_FIRST_ENTITY_TICK_CLEAR.compareAndSet(false, true);
    }

    public static void recordFakePlayerAdvancementsIsolated() {
        FAKE_PLAYER_ADVANCEMENTS_ISOLATED.incrementAndGet();
    }

    public static boolean claimFirstFakePlayerLog() {
        return LOGGED_FIRST_FAKE_PLAYER.compareAndSet(false, true);
    }

    public static void recordFakePlayerAdvancementsDetached(int count) {
        if (count > 0) {
            FAKE_PLAYER_ADVANCEMENTS_DETACHED.addAndGet(count);
        }
    }

    public static void recordBrainMemoriesCleared(int entries) {
        BRAIN_MEMORIES_CLEARED.incrementAndGet();
        if (entries > 0) {
            BRAIN_MEMORY_ENTRIES_CLEARED.addAndGet(entries);
        }
    }

    public static boolean claimFirstBrainClearLog() {
        return LOGGED_FIRST_BRAIN_CLEAR.compareAndSet(false, true);
    }

    public static void recordClientTargetCleared() {
        CLIENT_TARGET_REFS_CLEARED.incrementAndGet();
    }

    public static void recordTextureBufferFreed() {
        TEXTURE_BUFFERS_FREED_ON_ERROR.incrementAndGet();
    }

    public static long entityTickListClears() {
        return ENTITY_TICK_LIST_CLEARS.get();
    }

    public static long entityTickListEntriesCleared() {
        return ENTITY_TICK_LIST_ENTRIES.get();
    }

    public static long fakePlayerAdvancementsIsolated() {
        return FAKE_PLAYER_ADVANCEMENTS_ISOLATED.get();
    }

    public static long fakePlayerAdvancementsDetached() {
        return FAKE_PLAYER_ADVANCEMENTS_DETACHED.get();
    }

    public static long brainMemoriesCleared() {
        return BRAIN_MEMORIES_CLEARED.get();
    }

    public static long brainMemoryEntriesCleared() {
        return BRAIN_MEMORY_ENTRIES_CLEARED.get();
    }

    public static long clientTargetRefsCleared() {
        return CLIENT_TARGET_REFS_CLEARED.get();
    }

    public static long textureBuffersFreedOnError() {
        return TEXTURE_BUFFERS_FREED_ON_ERROR.get();
    }

    public static String formatSummary() {
        return "entityTickListClears=" + ENTITY_TICK_LIST_CLEARS.get()
                + " (entries=" + ENTITY_TICK_LIST_ENTRIES.get() + ")"
                + ", fakePlayerAdvancements=" + FAKE_PLAYER_ADVANCEMENTS_ISOLATED.get()
                + "/" + FAKE_PLAYER_ADVANCEMENTS_DETACHED.get()
                + ", brainMemories=" + BRAIN_MEMORIES_CLEARED.get()
                + " (entries=" + BRAIN_MEMORY_ENTRIES_CLEARED.get() + ")"
                + ", clientTargetClears=" + CLIENT_TARGET_REFS_CLEARED.get()
                + ", textureBuffersFreed=" + TEXTURE_BUFFERS_FREED_ON_ERROR.get();
    }

    public static void logSummary(Logger logger, String trigger) {
        if (logger != null) {
            logger.info("[VHA][CoreLeaks] ({}) {}", trigger, formatSummary());
        }
    }

    public static void resetForTests() {
        ENTITY_TICK_LIST_CLEARS.set(0);
        ENTITY_TICK_LIST_ENTRIES.set(0);
        FAKE_PLAYER_ADVANCEMENTS_ISOLATED.set(0);
        FAKE_PLAYER_ADVANCEMENTS_DETACHED.set(0);
        BRAIN_MEMORIES_CLEARED.set(0);
        BRAIN_MEMORY_ENTRIES_CLEARED.set(0);
        CLIENT_TARGET_REFS_CLEARED.set(0);
        TEXTURE_BUFFERS_FREED_ON_ERROR.set(0);
        LOGGED_FIRST_ENTITY_TICK_CLEAR.set(false);
        LOGGED_FIRST_BRAIN_CLEAR.set(false);
        LOGGED_FIRST_FAKE_PLAYER.set(false);
    }
}
