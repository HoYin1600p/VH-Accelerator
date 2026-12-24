package dev.hoyin1600p.vhaccelerator.tick;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Dynamic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServerTickSupportTest {

    private static class CustomRecomputeNav extends GroundPathNavigation {
        CustomRecomputeNav(Mob mob, Level level) {
            super(mob, level);
        }

        @Override
        public boolean shouldRecomputePath(BlockPos pos) {
            return true;
        }
    }

    private static class SubclassOfCustomRecomputeNav extends CustomRecomputeNav {
        SubclassOfCustomRecomputeNav(Mob mob, Level level) {
            super(mob, level);
        }
    }

    @BeforeEach
    void resetMetrics() {
        ServerTickMetrics.resetForTests();
    }

    @Test
    void enumCachesMatchVanillaValuesExactly() {
        assertArrayEquals(Direction.values(), ServerTickSupport.DIRECTIONS);
        assertArrayEquals(EquipmentSlot.values(), ServerTickSupport.EQUIPMENT_SLOTS);
    }

    @Test
    void detectsCustomShouldRecomputePathOverridesAccurately() {
        assertFalse(ServerTickSupport.overridesShouldRecomputePath(PathNavigation.class));
        assertFalse(ServerTickSupport.overridesShouldRecomputePath(GroundPathNavigation.class));
        assertFalse(ServerTickSupport.overridesShouldRecomputePath(FlyingPathNavigation.class));
        assertFalse(ServerTickSupport.overridesShouldRecomputePath(WaterBoundPathNavigation.class));
        assertFalse(ServerTickSupport.overridesShouldRecomputePath(WallClimberNavigation.class));

        assertTrue(ServerTickSupport.overridesShouldRecomputePath(CustomRecomputeNav.class));
        assertTrue(ServerTickSupport.overridesShouldRecomputePath(SubclassOfCustomRecomputeNav.class));
    }

    @Test
    void brainCodecBypassOnlyAcceptsEmptyMemoryPayloads() {
        CompoundTag empty = new CompoundTag();
        assertTrue(ServerTickSupport.canBypassBrainCodecParse(new Dynamic<>(NbtOps.INSTANCE, empty)));

        CompoundTag noMemoriesKey = new CompoundTag();
        noMemoriesKey.putInt("other", 1);
        assertTrue(ServerTickSupport.canBypassBrainCodecParse(new Dynamic<>(NbtOps.INSTANCE, noMemoriesKey)));

        CompoundTag emptyMemories = new CompoundTag();
        emptyMemories.put("memories", new CompoundTag());
        assertTrue(ServerTickSupport.canBypassBrainCodecParse(new Dynamic<>(NbtOps.INSTANCE, emptyMemories)));

        CompoundTag populatedMemories = new CompoundTag();
        CompoundTag mems = new CompoundTag();
        mems.put("minecraft:home", new CompoundTag());
        populatedMemories.put("memories", mems);
        assertFalse(ServerTickSupport.canBypassBrainCodecParse(new Dynamic<>(NbtOps.INSTANCE, populatedMemories)));

        CompoundTag nonCompoundMemories = new CompoundTag();
        nonCompoundMemories.putString("memories", "invalid");
        assertFalse(ServerTickSupport.canBypassBrainCodecParse(new Dynamic<>(NbtOps.INSTANCE, nonCompoundMemories)));

        assertFalse(ServerTickSupport.canBypassBrainCodecParse(null));
        assertFalse(ServerTickSupport.canBypassBrainCodecParse(new Dynamic<>(NbtOps.INSTANCE, StringTag.valueOf("x"))));
    }

    @Test
    void metricsAccumulateAndResetCleanly() {
        boolean prevDebug = dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics.enabled();
        dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics.set(true);
        try {
            ServerTickMetrics.recordBlockUpdateSkippedEmpty(40);
            ServerTickMetrics.recordBlockUpdateScanned(3, 40);
            ServerTickMetrics.recordEquipmentEnumCloneElided();
            ServerTickMetrics.recordDirectionEnumCloneElided();
            ServerTickMetrics.recordEmptyBrainProviderReused();
            ServerTickMetrics.recordBrainCodecParseBypassed();

            ServerTickMetrics.Snapshot snap = ServerTickMetrics.snapshot();
            assertTrue(snap.anyActivity());
            assertEquals(1, snap.blockUpdatesSkippedEmpty());
            assertEquals(40, snap.mobsSkippedEmpty());
            assertEquals(1, snap.blockUpdatesScanned());
            assertEquals(3, snap.activeMobsScanned());
            assertEquals(40, snap.totalNavMobsSeen());
            assertEquals(1, snap.equipmentEnumClonesElided());
            assertEquals(1, snap.directionEnumClonesElided());
            assertEquals(1, snap.emptyBrainProviderReused());
            assertEquals(1, snap.brainCodecParseBypassed());
        } finally {
            dev.hoyin1600p.vhaccelerator.bootstrap.BootstrapDebugDiagnostics.set(prevDebug);
        }
    }
}
