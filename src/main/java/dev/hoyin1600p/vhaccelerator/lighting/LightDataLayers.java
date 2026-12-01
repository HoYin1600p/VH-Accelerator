package dev.hoyin1600p.vhaccelerator.lighting;

import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Small helpers for inspecting and constructing {@link DataLayer} instances
 * without allocating when checking for homogeneous full-sky-light sections.
 */
public final class LightDataLayers {
    private static final int LAYER_BYTE_LENGTH = 2048;
    private static final byte FULL_LIGHT_BYTE = (byte) -1;

    private LightDataLayers() {
    }

    /**
     * Returns {@code true} when {@code layer} is non-null, allocated, and every
     * nibble in the 16x16x16 section already stores light level 15 ({@code 0xFF}).
     */
    public static boolean isAllFullLight(@Nullable DataLayer layer) {
        if (layer == null || layer.isEmpty()) {
            return false;
        }
        byte[] data = layer.getData();
        if (data.length != LAYER_BYTE_LENGTH) {
            return false;
        }
        for (int i = 0; i < LAYER_BYTE_LENGTH; ++i) {
            if (data[i] != FULL_LIGHT_BYTE) {
                return false;
            }
        }
        return true;
    }

    /** Creates a fresh {@link DataLayer} filled with light level 15 ({@code 0xFF}). */
    public static DataLayer fullLightLayer() {
        byte[] data = new byte[LAYER_BYTE_LENGTH];
        Arrays.fill(data, FULL_LIGHT_BYTE);
        return new DataLayer(data);
    }
}
