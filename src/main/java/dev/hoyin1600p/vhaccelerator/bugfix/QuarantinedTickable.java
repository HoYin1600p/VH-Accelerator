package dev.hoyin1600p.vhaccelerator.bugfix;

/**
 * Duck interface mixed into {@code Entity} when {@code guardTickingCrashExceptions}
 * is enabled, storing a zero-allocation per-entity quarantine flag that is reclaimed
 * automatically when the entity unloads.
 */
public interface QuarantinedTickable {
    boolean vha$isTickQuarantined();

    void vha$setTickQuarantined(boolean quarantined);
}
