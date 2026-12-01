package dev.hoyin1600p.vhaccelerator.lighting;

/** Internal bridge implemented by {@code LayerLightSectionStorageMixin}. */
public interface LightSectionStorageAccess {
    /**
     * Returns {@code true} when this light storage belongs to a client level,
     * checked via common {@code Level.isClientSide()} so dedicated servers
     * never reference client classes.
     */
    boolean vhaccelerator$isClientLightStorage();
}
