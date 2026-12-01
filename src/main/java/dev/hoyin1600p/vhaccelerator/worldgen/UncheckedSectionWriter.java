package dev.hoyin1600p.vhaccelerator.worldgen;

/** Bridge on {@code PalettedContainer} for unlocked direct writes during chunk noise fill. */
public interface UncheckedSectionWriter<T> {
    void vha$setUnchecked(int x, int y, int z, T value);
}
