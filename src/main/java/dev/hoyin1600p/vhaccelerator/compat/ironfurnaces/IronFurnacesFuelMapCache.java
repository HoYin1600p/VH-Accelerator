package dev.hoyin1600p.vhaccelerator.compat.ironfurnaces;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Read-only copy of the vanilla fuel map, which {@code getFuel()} otherwise rebuilds
 * on every call. Dropped whenever tags reload.
 */
public final class IronFurnacesFuelMapCache {
    private static volatile Map<Item, Integer> fuelMap;
    private static boolean listening;

    private IronFurnacesFuelMapCache() {
    }

    public static Map<Item, Integer> getFuelMap() {
        Map<Item, Integer> current = fuelMap;
        if (current != null) {
            return current;
        }
        listenForTagReloads();
        return load(AbstractFurnaceBlockEntity::getFuel);
    }

    public static synchronized void clear() {
        fuelMap = null;
    }

    public static void onTagsUpdated(TagsUpdatedEvent event) {
        clear();
    }

    static synchronized Map<Item, Integer> load(Supplier<Map<Item, Integer>> source) {
        if (fuelMap == null) {
            fuelMap = Collections.unmodifiableMap(new LinkedHashMap<>(source.get()));
        }
        return fuelMap;
    }

    private static synchronized void listenForTagReloads() {
        if (!listening) {
            // HIGHEST so other tag listeners (JEI) never read the pre-reload map.
            MinecraftForge.EVENT_BUS.addListener(
                    EventPriority.HIGHEST,
                    false,
                    TagsUpdatedEvent.class,
                    IronFurnacesFuelMapCache::onTagsUpdated
            );
            listening = true;
        }
    }
}
