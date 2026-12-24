package dev.hoyin1600p.vhaccelerator.tick;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ActiveNavigationIndexTest {

    /** Stands in for a mob, which cannot be built without a level. */
    private static final class FakeMob {
        final FakeNavigation ground = new FakeNavigation(this);
        final FakeNavigation water = new FakeNavigation(this);
        FakeNavigation own = ground;
        FakeMob vehicle;

        FakeNavigation getNavigation() {
            return vehicle != null ? vehicle.getNavigation() : own;
        }
    }

    /** Mirrors the reporting rule in {@code PathNavigationActiveTrackingMixin}. */
    private static final class FakeNavigation {
        private final FakeMob mob;
        private boolean hasPath;
        private boolean markedActive;

        FakeNavigation(FakeMob mob) {
            this.mob = mob;
        }

        void setPath(boolean path, ActiveNavigationIndex<FakeMob, FakeNavigation> index) {
            this.hasPath = path;
            sync(index);
        }

        void sync(ActiveNavigationIndex<FakeMob, FakeNavigation> index) {
            if (hasPath || markedActive) {
                markedActive = index.report(mob, this, hasPath);
            }
        }
    }

    private final ActiveNavigationIndex<FakeMob, FakeNavigation> index = new ActiveNavigationIndex<>();

    private void track(FakeMob mob) {
        index.track(mob);
        mob.getNavigation().sync(index);
    }

    @Test
    void drownedSwapKeepsTheMobListedForTheNewNavigation() {
        FakeMob drowned = new FakeMob();
        track(drowned);
        assertTrue(index.activeMobs().isEmpty());

        drowned.own = drowned.water;
        drowned.water.setPath(true, index);
        assertEquals(Set.of(drowned), index.activeMobs());

        // Swap to the idle ground navigation and back before either one ticks.
        drowned.own = drowned.ground;
        drowned.ground.sync(index);
        drowned.own = drowned.water;
        assertEquals(Set.of(drowned), index.activeMobs());

        drowned.water.setPath(false, index);
        assertTrue(index.activeMobs().isEmpty());
    }

    @Test
    void oneNavigationStoppingDoesNotDropAnotherActiveOne() {
        FakeMob drowned = new FakeMob();
        track(drowned);
        drowned.ground.setPath(true, index);
        drowned.water.setPath(true, index);

        drowned.ground.setPath(false, index);
        assertEquals(Set.of(drowned), index.activeMobs());
    }

    @Test
    void removingAMountedMobKeepsTheVehicleListed() {
        FakeMob vehicle = new FakeMob();
        FakeMob rider = new FakeMob();
        track(vehicle);
        vehicle.ground.setPath(true, index);

        rider.vehicle = vehicle;
        track(rider);
        assertEquals(Set.of(vehicle), index.activeMobs());

        index.untrack(rider);
        assertEquals(Set.of(vehicle), index.activeMobs());
    }

    @Test
    void mobSpawnedMountedIsListedForItsOwnNavigationAfterDismounting() {
        FakeMob vehicle = new FakeMob();
        FakeMob rider = new FakeMob();
        track(vehicle);
        rider.vehicle = vehicle;
        track(rider);

        rider.vehicle = null;
        rider.getNavigation().setPath(true, index);
        assertEquals(Set.of(rider), index.activeMobs());
    }

    @Test
    void retrackedMobIsListedAgainOnItsNextSync() {
        FakeMob mob = new FakeMob();
        track(mob);
        mob.ground.setPath(true, index);

        index.untrack(mob);
        assertTrue(index.activeMobs().isEmpty());

        index.track(mob);
        mob.ground.sync(index);
        assertEquals(Set.of(mob), index.activeMobs());
    }

    @Test
    void untrackedMobsAreNeverListed() {
        FakeMob mob = new FakeMob();
        assertFalse(index.report(mob, mob.ground, true));
        assertTrue(index.activeMobs().isEmpty());
    }
}
