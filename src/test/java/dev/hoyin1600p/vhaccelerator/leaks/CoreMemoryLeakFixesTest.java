package dev.hoyin1600p.vhaccelerator.leaks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraftforge.common.util.FakePlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

class CoreMemoryLeakFixesTest {
    @BeforeAll
    static void fakeBootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Field guard = Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
        // Touch Registry.REGISTRY first (matching Bootstrap.bootStrap order) so Level/ServerLevel
        // initialize without a circular <clinit>.
        if (net.minecraft.core.Registry.REGISTRY.keySet().isEmpty()) {
            throw new IllegalStateException("Expected built-in registries");
        }
    }

    @BeforeEach
    void resetMetrics() {
        CoreLeakFixMetrics.resetForTests();
    }

    @Test
    void clearBrainMemoryMapEmptiesPresentValuesWithoutRemovingKeys() {
        Map<String, Optional<? extends ExpirableValue<?>>> memories = new LinkedHashMap<>();
        memories.put("home", Optional.of(ExpirableValue.of("sentinel-home")));
        memories.put("job_site", Optional.empty());
        memories.put("target", Optional.of(ExpirableValue.of("sentinel-target")));

        int cleared = CoreLeakFixes.clearBrainMemoryMap(memories);

        assertEquals(2, cleared);
        assertEquals(3, memories.size(), "Brain memory keys must stay present so Brain#getMemory never NPEs");
        assertEquals(Optional.empty(), memories.get("home"));
        assertEquals(Optional.empty(), memories.get("job_site"));
        assertEquals(Optional.empty(), memories.get("target"));
        assertEquals(0, CoreLeakFixes.clearBrainMemoryMap(memories));
    }

    @Test
    void metricsTrackEveryLeakCategoryAndClaimFirstLogOnce() {
        CoreLeakFixMetrics.recordEntityTickListCleared(7);
        CoreLeakFixMetrics.recordEntityTickListCleared(3);
        CoreLeakFixMetrics.recordFakePlayerAdvancementsIsolated();
        CoreLeakFixMetrics.recordFakePlayerAdvancementsDetached(1);
        CoreLeakFixMetrics.recordBrainMemoriesCleared(4);
        CoreLeakFixMetrics.recordClientTargetCleared();
        CoreLeakFixMetrics.recordTextureBufferFreed();

        assertEquals(2, CoreLeakFixMetrics.entityTickListClears());
        assertEquals(10, CoreLeakFixMetrics.entityTickListEntriesCleared());
        assertEquals(1, CoreLeakFixMetrics.fakePlayerAdvancementsIsolated());
        assertEquals(1, CoreLeakFixMetrics.fakePlayerAdvancementsDetached());
        assertEquals(1, CoreLeakFixMetrics.brainMemoriesCleared());
        assertEquals(4, CoreLeakFixMetrics.brainMemoryEntriesCleared());
        assertEquals(1, CoreLeakFixMetrics.clientTargetRefsCleared());
        assertEquals(1, CoreLeakFixMetrics.textureBuffersFreedOnError());

        assertTrue(CoreLeakFixMetrics.claimFirstEntityTickClearLog());
        assertFalse(CoreLeakFixMetrics.claimFirstEntityTickClearLog());
        assertTrue(CoreLeakFixMetrics.claimFirstBrainClearLog());
        assertFalse(CoreLeakFixMetrics.claimFirstBrainClearLog());
        assertTrue(CoreLeakFixMetrics.claimFirstFakePlayerLog());
        assertFalse(CoreLeakFixMetrics.claimFirstFakePlayerLog());

        String summary = CoreLeakFixMetrics.formatSummary();
        assertTrue(summary.contains("entityTickListClears=2 (entries=10)"), summary);
        assertTrue(summary.contains("fakePlayerAdvancements=1/1"), summary);
        assertTrue(summary.contains("brainMemories=1 (entries=4)"), summary);
        assertTrue(summary.contains("clientTargetClears=1"), summary);
        assertTrue(summary.contains("textureBuffersFreed=1"), summary);
    }

    @Test
    void clearDummyConnectionReplacesListenerWithNonNullNoopSentinelWithoutThrowing() throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe) unsafeField.get(null);

        ServerLevel unloadingLevel = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        ServerLevel otherLevel = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        FakePlayer fakePlayer = (FakePlayer) unsafe.allocateInstance(FakePlayer.class);
        Field levelField = Entity.class.getDeclaredField("level");
        levelField.setAccessible(true);
        levelField.set(fakePlayer, unloadingLevel);

        ServerGamePacketListenerImpl fakeHandler =
                (ServerGamePacketListenerImpl) unsafe.allocateInstance(ServerGamePacketListenerImpl.class);
        fakeHandler.player = fakePlayer;

        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        connection.setListener(fakeHandler);

        // Unloading a different level must leave the listener intact.
        assertFalse(FakePlayerAdvancementsCleanup.clearDummyConnectionIfMatching(connection, otherLevel));
        assertSame(fakeHandler, connection.getPacketListener());

        // Unloading the FakePlayer's level must replace the listener with the non-null no-op sentinel
        // without throwing Validate.notNull(packetListener) or nulling fakeHandler.player.
        assertTrue(FakePlayerAdvancementsCleanup.clearDummyConnectionIfMatching(connection, unloadingLevel));
        assertNotNull(connection.getPacketListener());
        assertNotSame(fakeHandler, connection.getPacketListener());
        assertSame(FakePlayerAdvancementsCleanup.noopPacketListenerForTests(), connection.getPacketListener());
        assertSame(fakePlayer, fakeHandler.player, "Existing handler player field must remain intact during unload");

        // Second call (e.g. server stop) is a safe no-op.
        assertFalse(FakePlayerAdvancementsCleanup.clearDummyConnectionIfMatching(connection, null));

        // Server stop (unloadingLevel == null) clears any active FakePlayer listener cleanly too.
        connection.setListener(fakeHandler);
        assertTrue(FakePlayerAdvancementsCleanup.clearDummyConnectionIfMatching(connection, null));
        assertSame(FakePlayerAdvancementsCleanup.noopPacketListenerForTests(), connection.getPacketListener());
    }

    @Test
    void commonCoreLeakClassesContainNoClientBytecodeReferences() throws Exception {
        for (String classPath : List.of(
                "leaks/CoreLeakFixMetrics",
                "leaks/CoreLeakFixes",
                "leaks/FakePlayerAdvancementsCleanup",
                "mixin/leaks/EntityTickListLeakMixin",
                "mixin/leaks/PlayerAdvancementsAccessor",
                "mixin/leaks/PlayerListFakeAdvancementsMixin",
                "mixin/leaks/BrainMemoryAccessor",
                "mixin/leaks/LivingEntityLeakAccessor",
                "mixin/leaks/EntityBrainMemoryLeakMixin")) {
            try (InputStream stream = getClass().getResourceAsStream(
                    "/dev/hoyin1600p/vhaccelerator/" + classPath + ".class")) {
                assertNotNull(stream, "Missing compiled class: " + classPath);
                String raw = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
                assertFalse(raw.contains("net/minecraft/client/"),
                        "Client class reference leaked into common class " + classPath);
                assertFalse(raw.contains("com/mojang/blaze3d/"),
                        "Blaze3d reference leaked into common class " + classPath);
            }
        }
    }
}
