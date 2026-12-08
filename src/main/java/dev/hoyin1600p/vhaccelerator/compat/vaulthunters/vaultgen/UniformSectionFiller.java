package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

/**
 * Duck interface exposed on {@link net.minecraft.world.level.chunk.PalettedContainer}
 * to replace the entire container with a single uniform value in O(1) time using a
 * 0-bit {@code SingleValuePalette} + {@code ZeroBitStorage}.
 */
public interface UniformSectionFiller<T> {
    /**
     * Replaces this container's data with a 0-bit single-value representation holding
     * {@code value}. Caller must hold the container lock ({@code synchronized (states)} +
     * {@code acquire()}).
     */
    void vha$fillUniform(T value);
}
