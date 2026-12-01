package dev.hoyin1600p.vhaccelerator.lighting;

/**
 * Packed per-section occupancy and 26-neighbor counter backported from
 * Minecraft 1.20's {@code LayerLightSectionStorage.SectionState}.
 *
 * <p>Bit 5 ({@code 0x20}) records whether the section itself contains non-air
 * blocks ({@code LIGHT_AND_DATA}); bits 0..4 ({@code 0x1F}) store how many of
 * its 26 immediate neighbors contain non-air blocks ({@code 0..26}). A packed
 * value of {@code 0} means {@code EMPTY} (legacy level {@code 2}); a non-zero
 * value with bit 5 clear means {@code LIGHT_ONLY} (legacy level {@code 1});
 * bit 5 set means {@code LIGHT_AND_DATA} (legacy level {@code 0}).
 */
public final class LightSectionState {
    public static final byte EMPTY = 0;
    public static final int MAX_NEIGHBORS = 26;
    private static final byte HAS_DATA_BIT = 32;
    private static final byte NEIGHBOR_COUNT_MASK = 31;

    private LightSectionState() {
    }

    public static byte withHasData(byte state, boolean hasData) {
        return (byte) (hasData ? (state | HAS_DATA_BIT) : (state & ~HAS_DATA_BIT));
    }

    public static boolean hasData(byte state) {
        return (state & HAS_DATA_BIT) != 0;
    }

    public static int neighborCount(byte state) {
        return state & NEIGHBOR_COUNT_MASK;
    }

    public static byte withNeighborCount(byte state, int count) {
        if (count < 0 || count > MAX_NEIGHBORS) {
            throw new IllegalArgumentException(
                    "Neighbor count out of range [0, 26]: " + count
            );
        }
        return (byte) ((state & ~NEIGHBOR_COUNT_MASK) | (count & NEIGHBOR_COUNT_MASK));
    }

    /** Maps a packed state to 1.18.2's {@code SectionTracker} level ({@code 0, 1, 2}). */
    public static int toLegacyLevel(byte state) {
        if (state == EMPTY) {
            return 2;
        }
        return hasData(state) ? 0 : 1;
    }
}
