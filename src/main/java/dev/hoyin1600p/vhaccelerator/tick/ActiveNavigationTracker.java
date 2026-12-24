package dev.hoyin1600p.vhaccelerator.tick;

import net.minecraft.world.entity.Mob;

/** Bridge implemented on {@code ServerLevel} to track mobs with active {@code PathNavigation}s. */
public interface ActiveNavigationTracker {
    void vha$onMobTrackingStart(Mob mob);

    void vha$onMobTrackingEnd(Mob mob);

    /** Returns whether the navigation is now held as active; false for untracked mobs. */
    boolean vha$reportNavigation(Mob mob, TrackableNavigation navigation, boolean active);
}
