package dev.hoyin1600p.vhaccelerator.tick;

/** Bridge implemented on {@code PathNavigation} to keep {@link ActiveNavigationTracker} in sync. */
public interface TrackableNavigation {
    void vha$onMobRegistered(ActiveNavigationTracker tracker);

    void vha$onMobUnregistered();

    boolean vha$shouldTrackAsActive();
}
