package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LegacySpawnerTileBridgeTest {
    private static final String LEGACY_SPAWNER_ID = "ispawner:spawner";
    private static final String VAULT_SPAWNER_ID = "the_vault:vault_spawner";
    private static final String STONE_ID = "minecraft:stone";

    private static final AtomicInteger UPGRADE_CALLS = new AtomicInteger();

    private record FakeTile(String blockId, boolean powered, boolean hasEntityNbt, boolean championFlag) {
    }

    public static FakeTile fakeUpgrade(FakeTile tile) {
        UPGRADE_CALLS.incrementAndGet();
        if (!LEGACY_SPAWNER_ID.equals(tile.blockId())) {
            return tile;
        }
        return new FakeTile(VAULT_SPAWNER_ID, false, true, tile.powered());
    }

    public static FakeTile throwingUpgrade(FakeTile tile) {
        throw new IllegalStateException("simulated upgrade failure");
    }

    public static String wrongReturnType(FakeTile tile) {
        return "invalid";
    }

    public static int primitiveSignature(int value) {
        return value;
    }

    private static MethodHandle fakeUpgradeHandle() throws Exception {
        return MethodHandles.lookup().findStatic(
                LegacySpawnerTileBridgeTest.class,
                "fakeUpgrade",
                MethodType.methodType(FakeTile.class, FakeTile.class)
        );
    }

    @Test
    void absentPre7271BridgeIsInactiveAndNotFailClosed() {
        LegacySpawnerTileBridge bridge = LegacySpawnerTileBridge.forTest(false, null, null);
        assertFalse(bridge.isDeclaredInstance());
        assertFalse(bridge.isAvailableInstance());
        assertFalse(bridge.isUnavailableWhenDeclared());
        assertFalse(bridge.hasPalettePreFilter());
        assertFalse(bridge.stateMayUpgrade(LEGACY_SPAWNER_ID));

        FakeTile tile = new FakeTile(LEGACY_SPAWNER_ID, true, false, false);
        assertSame(tile, bridge.upgradeObject(tile));
    }

    @Test
    void defaultProbeIsSafeWithoutRuntimeVaultClasspath() {
        // Vault is compileOnly; on the default test classpath LegacySpawnerTiles is absent,
        // so the default bridge stays inactive without throwing or failing closed.
        assertFalse(LegacySpawnerTileBridge.isDeclared());
        assertFalse(LegacySpawnerTileBridge.isActive());
        assertFalse(LegacySpawnerTileBridge.isFailClosed());
    }

    @Test
    void activeBridgeWithPalettePreFilterUpgradesOnlyLegacySpawnersAndPreservesConvertedNbt() throws Exception {
        UPGRADE_CALLS.set(0);
        LegacySpawnerTileBridge bridge = LegacySpawnerTileBridge.forTest(
                true, fakeUpgradeHandle(), LEGACY_SPAWNER_ID::equals);

        assertTrue(bridge.isDeclaredInstance());
        assertTrue(bridge.isAvailableInstance());
        assertFalse(bridge.isUnavailableWhenDeclared());
        assertTrue(bridge.hasPalettePreFilter());

        assertFalse(bridge.stateMayUpgrade(STONE_ID), "Non-spawner palette entry must skip upgrade");
        assertFalse(bridge.stateMayUpgrade(null));
        assertTrue(bridge.stateMayUpgrade(LEGACY_SPAWNER_ID), "Legacy spawner palette entry must match");

        // Upgrade a bare legacy spawner (no input NBT) and confirm it receives converted NBT + champion flag.
        FakeTile bareSpawner = new FakeTile(LEGACY_SPAWNER_ID, true, false, false);
        FakeTile upgraded = (FakeTile) bridge.upgradeObject(bareSpawner);
        assertEquals(1, UPGRADE_CALLS.get());
        assertNotSame(bareSpawner, upgraded);
        assertEquals(VAULT_SPAWNER_ID, upgraded.blockId());
        assertTrue(upgraded.hasEntityNbt(),
                "Fake upgrade handler result must be returned unmodified by upgradeObject");
        assertTrue(upgraded.championFlag());
    }

    @Test
    void activeBridgeWithoutLegacyIdPreFilterStillUpgradesSafely() throws Exception {
        UPGRADE_CALLS.set(0);
        LegacySpawnerTileBridge bridge = LegacySpawnerTileBridge.forTest(true, fakeUpgradeHandle(), null);

        assertTrue(bridge.isAvailableInstance());
        assertFalse(bridge.hasPalettePreFilter());
        assertTrue(bridge.stateMayUpgrade(STONE_ID),
                "Without LEGACY_SPAWNER_ID pre-filter, bridge must conservatively allow upgrade check");

        FakeTile stoneTile = new FakeTile(STONE_ID, false, false, false);
        assertSame(stoneTile, bridge.upgradeObject(stoneTile));
        assertEquals(1, UPGRADE_CALLS.get());
    }

    @Test
    void declaredButUnboundOrWrongSignatureFailsClosed() throws Exception {
        LegacySpawnerTileBridge missingHandle = LegacySpawnerTileBridge.forTest(true, null, null);
        assertTrue(missingHandle.isDeclaredInstance());
        assertFalse(missingHandle.isAvailableInstance());
        assertTrue(missingHandle.isUnavailableWhenDeclared());
        assertFalse(missingHandle.hasPalettePreFilter());

        MethodHandle wrongHandle = MethodHandles.lookup().findStatic(
                LegacySpawnerTileBridgeTest.class,
                "wrongReturnType",
                MethodType.methodType(String.class, FakeTile.class));
        LegacySpawnerTileBridge badSignature = LegacySpawnerTileBridge.forTest(
                true, wrongHandle, LEGACY_SPAWNER_ID::equals);
        assertTrue(badSignature.isDeclaredInstance());
        assertFalse(badSignature.isAvailableInstance());
        assertTrue(badSignature.isUnavailableWhenDeclared());
        assertFalse(badSignature.hasPalettePreFilter());

        MethodHandle primitiveHandle = MethodHandles.lookup().findStatic(
                LegacySpawnerTileBridgeTest.class,
                "primitiveSignature",
                MethodType.methodType(int.class, int.class));
        LegacySpawnerTileBridge primitiveBridge = LegacySpawnerTileBridge.forTest(true, primitiveHandle, null);
        assertTrue(primitiveBridge.isUnavailableWhenDeclared());
    }

    @Test
    void propagatesRuntimeExceptionsFromUpgradeHandle() throws Exception {
        MethodHandle throwingHandle = MethodHandles.lookup().findStatic(
                LegacySpawnerTileBridgeTest.class,
                "throwingUpgrade",
                MethodType.methodType(FakeTile.class, FakeTile.class));
        LegacySpawnerTileBridge bridge = LegacySpawnerTileBridge.forTest(true, throwingHandle, null);
        FakeTile tile = new FakeTile(LEGACY_SPAWNER_ID, false, false, false);
        assertThrows(IllegalStateException.class, () -> bridge.upgradeObject(tile));
    }
}
