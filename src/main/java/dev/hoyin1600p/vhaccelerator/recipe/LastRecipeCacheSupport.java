package dev.hoyin1600p.vhaccelerator.recipe;

import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

/**
 * Remembers the last recipe matched by each crafting grid or furnace so it can be re-tested
 * before the recipe book is searched again. Entries are per thread, weak, size bounded, and
 * tied to one recipe manager epoch. Recipes are never modified.
 */
public final class LastRecipeCacheSupport {
    static final int MAX_ENTRIES = 256;

    private static final ThreadLocal<WeakHashMap<Object, Slot>> SLOTS =
            ThreadLocal.withInitial(WeakHashMap::new);
    private static final ThreadLocal<Object> SCANNING = new ThreadLocal<>();

    private LastRecipeCacheSupport() {
    }

    public static boolean isCacheable(Container container) {
        return container instanceof CraftingContainer || container instanceof AbstractFurnaceBlockEntity;
    }

    /** True while {@link #scanAndRemember} is running the real lookup for this container. */
    public static boolean isScanning(Object container) {
        return SCANNING.get() == container;
    }

    /** The remembered recipe if it still matches, otherwise {@code null}. */
    @SuppressWarnings("unchecked")
    public static <C extends Container, T extends Recipe<C>> T findMatching(
            RecipeManager manager,
            RecipeType<T> type,
            C container,
            Level level
    ) {
        T recipe = (T) candidate(manager, type, container);
        return recipe != null && recipe.matches(container, level) ? recipe : null;
    }

    public static <C extends Container, T extends Recipe<C>> Optional<T> scanAndRemember(
            RecipeManager manager,
            RecipeType<T> type,
            C container,
            Level level
    ) {
        Object previous = SCANNING.get();
        SCANNING.set(container);
        try {
            Optional<T> result = manager.getRecipeFor(type, container, level);
            result.ifPresent(recipe -> remember(manager, type, container, recipe));
            return result;
        } finally {
            SCANNING.set(previous);
        }
    }

    static Object candidate(Object manager, Object type, Object container) {
        Slot slot = SLOTS.get().get(container);
        if (slot == null
                || slot.type != type
                || slot.manager.get() != manager
                || slot.epoch != IndexedRecipeTable.epochFor(manager)) {
            return null;
        }
        return slot.recipe.get();
    }

    static void remember(Object manager, Object type, Object container, Object recipe) {
        WeakHashMap<Object, Slot> slots = SLOTS.get();
        if (slots.size() >= MAX_ENTRIES && !slots.containsKey(container)) {
            slots.clear();
        }
        slots.put(container, new Slot(
                new WeakReference<>(manager),
                type,
                IndexedRecipeTable.epochFor(manager),
                new WeakReference<>(recipe)));
    }

    static int size() {
        return SLOTS.get().size();
    }

    static void clear() {
        SLOTS.get().clear();
    }

    private record Slot(WeakReference<Object> manager, Object type, long epoch, WeakReference<Object> recipe) {
    }
}
