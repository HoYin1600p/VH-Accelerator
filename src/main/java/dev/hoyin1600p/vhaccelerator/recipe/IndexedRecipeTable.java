package dev.hoyin1600p.vhaccelerator.recipe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;

/**
 * Immutable, order-preserving, item-indexed lookup table for vanilla crafting,
 * cooking, and stonecutting {@link RecipeType}s.
 *
 * <p>Soundness guarantees:
 * <ul>
 *   <li>Only exact vanilla recipe classes ({@link ShapedRecipe}, {@link ShapelessRecipe},
 *       {@link SmeltingRecipe}, {@link BlastingRecipe}, {@link SmokingRecipe},
 *       {@link CampfireCookingRecipe}, {@link StonecutterRecipe}) are placed into item
 *       buckets; every custom or modded subclass stays in {@code alwaysCheck} and is
 *       always evaluated.</li>
 *   <li>Only exact vanilla {@link Ingredient} instances ({@code isVanilla()}) whose
 *       resolved {@code getItems()} contain at least one non-empty item (and no empty
 *       stacks) are used as bucket anchors. Empty tags or custom {@link Ingredient}
 *       subclasses are never assumed to require a specific item.</li>
 *   <li>Every indexed recipe is keyed by its single most selective (smallest distinct
 *       item count) anchor ingredient, minimizing bucket fan-out and memory use.</li>
 *   <li>Every entry retains its original {@code order} index from {@code byType(type)} so
 *       {@link #findFirst} returns the exact same minimum-order recipe as vanilla
 *       {@code RecipeManager.getRecipeFor} and {@link #findAll} returns the exact same
 *       stable-sorted list as vanilla {@code RecipeManager.getRecipesFor}.</li>
 * </ul>
 */
public final class IndexedRecipeTable {
    private static final Entry[] EMPTY_ENTRIES = new Entry[0];
    private static final Item[] NO_ITEMS = new Item[0];
    /** Per-manager bumps, keyed weakly; {@code RecipeManager} keeps identity equality. */
    private static final Map<Object, Long> MANAGER_EPOCHS = Collections.synchronizedMap(new WeakHashMap<>());
    // Located by declared type so no obfuscated field names are needed.
    private static final Field INGREDIENT_VALUES = findField(Ingredient.class, type ->
            type.isArray() && type.getComponentType().getDeclaringClass() == Ingredient.class);
    private static final Field INGREDIENT_STACKS = findField(Ingredient.class, type -> type == ItemStack[].class);
    private static final Comparator<Recipe<?>> RESULT_DESCRIPTION_ORDER =
            Comparator.comparing(recipe -> recipe.getResultItem().getDescriptionId());

    private final Map<ResourceLocation, Recipe<?>> sourceMapRef;
    private final int sourceMapSize;
    private final long epoch;
    private final boolean singleSlotOnly;
    private final int totalRecipes;
    private final IdentityHashMap<Item, Entry[]> byItem;
    private final Entry[] alwaysCheck;

    private IndexedRecipeTable(
            Map<ResourceLocation, Recipe<?>> sourceMapRef,
            int sourceMapSize,
            long epoch,
            boolean singleSlotOnly,
            int totalRecipes,
            IdentityHashMap<Item, Entry[]> byItem,
            Entry[] alwaysCheck
    ) {
        this.sourceMapRef = sourceMapRef;
        this.sourceMapSize = sourceMapSize;
        this.epoch = epoch;
        this.singleSlotOnly = singleSlotOnly;
        this.totalRecipes = totalRecipes;
        this.byItem = byItem;
        this.alwaysCheck = alwaysCheck;
    }

    public static boolean isSupportedType(RecipeType<?> type) {
        return type == RecipeType.CRAFTING
                || type == RecipeType.SMELTING
                || type == RecipeType.BLASTING
                || type == RecipeType.SMOKING
                || type == RecipeType.CAMPFIRE_COOKING
                || type == RecipeType.STONECUTTING;
    }

    public static boolean isSingleSlotType(RecipeType<?> type) {
        return type == RecipeType.SMELTING
                || type == RecipeType.BLASTING
                || type == RecipeType.SMOKING
                || type == RecipeType.CAMPFIRE_COOKING
                || type == RecipeType.STONECUTTING;
    }

    /**
     * Epoch for one recipe manager: the shared tag/ingredient epoch plus that manager's own
     * bumps. Both only grow, so any change yields a new value.
     */
    public static long epochFor(Object recipeManager) {
        return RecipeIndexEpoch.current() + MANAGER_EPOCHS.getOrDefault(recipeManager, 0L);
    }

    /** Invalidates tables and cached recipes of one manager without touching any other. */
    public static void invalidateManager(Object recipeManager) {
        MANAGER_EPOCHS.merge(recipeManager, 1L, Long::sum);
        RecipeIndexMetrics.recordInvalidation();
    }

    public boolean isValidFor(Map<ResourceLocation, Recipe<?>> currentMap, long currentEpoch) {
        return this.sourceMapRef == currentMap
                && this.sourceMapSize == currentMap.size()
                && this.epoch == currentEpoch;
    }

    public static IndexedRecipeTable build(
            RecipeType<?> type,
            Map<ResourceLocation, Recipe<?>> sourceMap,
            long epoch
    ) {
        boolean singleSlot = isSingleSlotType(type);
        IdentityHashMap<Item, ArrayList<Entry>> buckets = new IdentityHashMap<>();
        ArrayList<Entry> always = new ArrayList<>();

        int order = 0;
        int indexedCount = 0;
        for (Recipe<?> recipe : sourceMap.values()) {
            if (recipe == null) {
                order++;
                continue;
            }
            if (singleSlot) {
                Item[] anchor = extractSingleSlotAnchor(recipe);
                Entry entry = new Entry(order, recipe, (byte) 0, (byte) 0, (short) -1);
                if (anchor != null) {
                    indexedCount++;
                    for (Item item : anchor) {
                        buckets.computeIfAbsent(item, k -> new ArrayList<>(4)).add(entry);
                    }
                } else {
                    always.add(entry);
                }
            } else {
                CraftingAnalysis analysis = analyzeCraftingRecipe(recipe);
                Entry entry = new Entry(
                        order,
                        recipe,
                        analysis.minWidth,
                        analysis.minHeight,
                        analysis.exactNonEmptySlots
                );
                if (analysis.anchor != null) {
                    indexedCount++;
                    for (Item item : analysis.anchor) {
                        buckets.computeIfAbsent(item, k -> new ArrayList<>(4)).add(entry);
                    }
                } else {
                    always.add(entry);
                }
            }
            order++;
        }

        IdentityHashMap<Item, Entry[]> frozenBuckets = new IdentityHashMap<>(buckets.size());
        int totalBucketEntries = 0;
        for (Map.Entry<Item, ArrayList<Entry>> e : buckets.entrySet()) {
            Entry[] arr = e.getValue().toArray(EMPTY_ENTRIES);
            totalBucketEntries += arr.length;
            frozenBuckets.put(e.getKey(), arr);
        }
        Entry[] frozenAlways = always.isEmpty() ? EMPTY_ENTRIES : always.toArray(EMPTY_ENTRIES);

        RecipeIndexMetrics.recordTableBuilt(
                String.valueOf(type),
                indexedCount,
                frozenBuckets.size(),
                frozenAlways.length,
                totalBucketEntries
        );

        return new IndexedRecipeTable(
                sourceMap,
                sourceMap.size(),
                epoch,
                singleSlot,
                order,
                frozenBuckets,
                frozenAlways
        );
    }

    @SuppressWarnings("unchecked")
    public <C extends Container, T extends Recipe<C>> Optional<T> findFirst(
            RecipeType<T> type,
            C container,
            Level level
    ) {
        if (totalRecipes == 0) {
            return Optional.empty();
        }
        if (singleSlotOnly) {
            return findFirstSingleSlot(type, container, level);
        }
        return findFirstCrafting(type, container, level);
    }

    @SuppressWarnings("unchecked")
    public <C extends Container, T extends Recipe<C>> List<T> findAll(
            RecipeType<T> type,
            C container,
            Level level
    ) {
        if (totalRecipes == 0) {
            return new ArrayList<>();
        }
        if (singleSlotOnly) {
            return findAllSingleSlot(type, container, level);
        }
        return findAllCrafting(type, container, level);
    }

    @SuppressWarnings("unchecked")
    private <C extends Container, T extends Recipe<C>> Optional<T> findFirstSingleSlot(
            RecipeType<T> type,
            C container,
            Level level
    ) {
        ItemStack first = container.getContainerSize() > 0 ? container.getItem(0) : ItemStack.EMPTY;
        Entry[] bucket = first.isEmpty() ? null : byItem.get(first.getItem());

        int bestOrder = Integer.MAX_VALUE;
        T bestRecipe = null;
        int tested = 0;

        if (bucket != null) {
            for (Entry entry : bucket) {
                if (entry.order >= bestOrder) {
                    break;
                }
                tested++;
                Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
                if (matched.isPresent()) {
                    bestOrder = entry.order;
                    bestRecipe = matched.get();
                    break;
                }
            }
        }
        for (Entry entry : alwaysCheck) {
            if (entry.order >= bestOrder) {
                break;
            }
            tested++;
            Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
            if (matched.isPresent()) {
                bestOrder = entry.order;
                bestRecipe = matched.get();
                break;
            }
        }

        RecipeIndexMetrics.recordLookup(false, tested, totalRecipes);
        return Optional.ofNullable(bestRecipe);
    }

    @SuppressWarnings("unchecked")
    private <C extends Container, T extends Recipe<C>> List<T> findAllSingleSlot(
            RecipeType<T> type,
            C container,
            Level level
    ) {
        ItemStack first = container.getContainerSize() > 0 ? container.getItem(0) : ItemStack.EMPTY;
        Entry[] bucket = first.isEmpty() ? null : byItem.get(first.getItem());

        ArrayList<OrderedMatch<T>> matches = new ArrayList<>(4);
        int tested = 0;

        if (bucket != null) {
            for (Entry entry : bucket) {
                tested++;
                Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
                if (matched.isPresent()) {
                    matches.add(new OrderedMatch<>(entry.order, matched.get()));
                }
            }
        }
        for (Entry entry : alwaysCheck) {
            tested++;
            Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
            if (matched.isPresent()) {
                matches.add(new OrderedMatch<>(entry.order, matched.get()));
            }
        }

        RecipeIndexMetrics.recordLookup(true, tested, totalRecipes);
        return finalizeSortedMatches(matches, bucket != null && alwaysCheck.length > 0);
    }

    @SuppressWarnings("unchecked")
    private <C extends Container, T extends Recipe<C>> Optional<T> findFirstCrafting(
            RecipeType<T> type,
            C container,
            Level level
    ) {
        int containerSize = container.getContainerSize();
        int gridWidth = Integer.MAX_VALUE;
        int gridHeight = Integer.MAX_VALUE;
        if (container instanceof CraftingContainer cc) {
            gridWidth = cc.getWidth();
            gridHeight = cc.getHeight();
        }

        Item[] distinct = new Item[Math.min(Math.max(containerSize, 1), 16)];
        int distinctCount = 0;
        int nonEmptySlots = 0;
        for (int i = 0; i < containerSize; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                nonEmptySlots++;
                Item item = stack.getItem();
                if (!containsIdentity(distinct, distinctCount, item)) {
                    if (distinctCount == distinct.length) {
                        distinct = Arrays.copyOf(distinct, distinct.length * 2);
                    }
                    distinct[distinctCount++] = item;
                }
            }
        }

        int bestOrder = Integer.MAX_VALUE;
        T bestRecipe = null;
        int tested = 0;

        for (int i = 0; i < distinctCount; i++) {
            Entry[] bucket = byItem.get(distinct[i]);
            if (bucket == null) {
                continue;
            }
            for (Entry entry : bucket) {
                if (entry.order >= bestOrder) {
                    break;
                }
                if (!entry.passesPrefilter(nonEmptySlots, gridWidth, gridHeight)) {
                    continue;
                }
                tested++;
                Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
                if (matched.isPresent()) {
                    bestOrder = entry.order;
                    bestRecipe = matched.get();
                    break;
                }
            }
        }

        for (Entry entry : alwaysCheck) {
            if (entry.order >= bestOrder) {
                break;
            }
            if (!entry.passesPrefilter(nonEmptySlots, gridWidth, gridHeight)) {
                continue;
            }
            tested++;
            Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
            if (matched.isPresent()) {
                bestOrder = entry.order;
                bestRecipe = matched.get();
                break;
            }
        }

        RecipeIndexMetrics.recordLookup(false, tested, totalRecipes);
        return Optional.ofNullable(bestRecipe);
    }

    @SuppressWarnings("unchecked")
    private <C extends Container, T extends Recipe<C>> List<T> findAllCrafting(
            RecipeType<T> type,
            C container,
            Level level
    ) {
        int containerSize = container.getContainerSize();
        int gridWidth = Integer.MAX_VALUE;
        int gridHeight = Integer.MAX_VALUE;
        if (container instanceof CraftingContainer cc) {
            gridWidth = cc.getWidth();
            gridHeight = cc.getHeight();
        }

        Item[] distinct = new Item[Math.min(Math.max(containerSize, 1), 16)];
        int distinctCount = 0;
        int nonEmptySlots = 0;
        for (int i = 0; i < containerSize; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                nonEmptySlots++;
                Item item = stack.getItem();
                if (!containsIdentity(distinct, distinctCount, item)) {
                    if (distinctCount == distinct.length) {
                        distinct = Arrays.copyOf(distinct, distinct.length * 2);
                    }
                    distinct[distinctCount++] = item;
                }
            }
        }

        ArrayList<OrderedMatch<T>> matches = new ArrayList<>(4);
        int tested = 0;
        boolean needDedup = distinctCount > 1;

        for (int i = 0; i < distinctCount; i++) {
            Entry[] bucket = byItem.get(distinct[i]);
            if (bucket == null) {
                continue;
            }
            for (Entry entry : bucket) {
                if (!entry.passesPrefilter(nonEmptySlots, gridWidth, gridHeight)) {
                    continue;
                }
                if (needDedup && alreadyMatched(matches, entry.order)) {
                    continue;
                }
                tested++;
                Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
                if (matched.isPresent()) {
                    matches.add(new OrderedMatch<>(entry.order, matched.get()));
                }
            }
        }

        for (Entry entry : alwaysCheck) {
            if (!entry.passesPrefilter(nonEmptySlots, gridWidth, gridHeight)) {
                continue;
            }
            tested++;
            Optional<T> matched = type.tryMatch((Recipe<C>) entry.recipe, level, container);
            if (matched.isPresent()) {
                matches.add(new OrderedMatch<>(entry.order, matched.get()));
            }
        }

        RecipeIndexMetrics.recordLookup(true, tested, totalRecipes);
        return finalizeSortedMatches(matches, distinctCount > 1 || (distinctCount > 0 && alwaysCheck.length > 0));
    }

    private static <T extends Recipe<?>> List<T> finalizeSortedMatches(
            ArrayList<OrderedMatch<T>> matches,
            boolean multiSource
    ) {
        int size = matches.size();
        if (size == 0) {
            return new ArrayList<>(0);
        }
        if (size == 1) {
            ArrayList<T> single = new ArrayList<>(1);
            single.add(matches.get(0).recipe);
            return single;
        }
        if (multiSource) {
            // Preserve exact vanilla stable-sort input order before comparing description IDs.
            matches.sort(Comparator.comparingInt(m -> m.order));
        }
        ArrayList<T> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            result.add(matches.get(i).recipe);
        }
        result.sort(RESULT_DESCRIPTION_ORDER);
        return result;
    }

    private static <T> boolean alreadyMatched(ArrayList<OrderedMatch<T>> matches, int order) {
        for (int i = 0, n = matches.size(); i < n; i++) {
            if (matches.get(i).order == order) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIdentity(Item[] items, int count, Item target) {
        for (int i = 0; i < count; i++) {
            if (items[i] == target) {
                return true;
            }
        }
        return false;
    }

    private static Item[] extractSingleSlotAnchor(Recipe<?> recipe) {
        Class<?> cls = recipe.getClass();
        if (cls != SmeltingRecipe.class
                && cls != BlastingRecipe.class
                && cls != SmokingRecipe.class
                && cls != CampfireCookingRecipe.class
                && cls != StonecutterRecipe.class) {
            return null;
        }
        NonNullList<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.size() != 1) {
            return null;
        }
        return extractVanillaAnchorItems(ingredients.get(0));
    }

    private static CraftingAnalysis analyzeCraftingRecipe(Recipe<?> recipe) {
        Class<?> cls = recipe.getClass();
        if (cls == ShapedRecipe.class) {
            ShapedRecipe shaped = (ShapedRecipe) recipe;
            NonNullList<Ingredient> ingredients = shaped.getIngredients();
            boolean allVanillaStrict = true;
            int requiredSlots = 0;
            Item[] bestAnchor = null;

            for (int i = 0, n = ingredients.size(); i < n; i++) {
                Ingredient ing = ingredients.get(i);
                if (ing == null || !ing.isVanilla()) {
                    allVanillaStrict = false;
                    continue;
                }
                Item[] items = resolveVanillaItems(ing);
                if (items == NO_ITEMS) {
                    continue;
                }
                if (items == null) {
                    allVanillaStrict = false;
                    continue;
                }
                requiredSlots++;
                if (bestAnchor == null || items.length < bestAnchor.length) {
                    bestAnchor = items;
                }
            }
            byte minW = (byte) Math.min(Byte.MAX_VALUE, Math.max(0, shaped.getWidth()));
            byte minH = (byte) Math.min(Byte.MAX_VALUE, Math.max(0, shaped.getHeight()));
            short exactSlots = allVanillaStrict ? (short) requiredSlots : (short) -1;
            return new CraftingAnalysis(bestAnchor, minW, minH, exactSlots);
        }

        if (cls == ShapelessRecipe.class) {
            ShapelessRecipe shapeless = (ShapelessRecipe) recipe;
            NonNullList<Ingredient> ingredients = shapeless.getIngredients();
            Item[] bestAnchor = null;
            for (int i = 0, n = ingredients.size(); i < n; i++) {
                Item[] items = extractVanillaAnchorItems(ingredients.get(i));
                if (items != null && (bestAnchor == null || items.length < bestAnchor.length)) {
                    bestAnchor = items;
                }
            }
            short exactSlots = (short) Math.min(Short.MAX_VALUE, ingredients.size());
            return new CraftingAnalysis(bestAnchor, (byte) 0, (byte) 0, exactSlots);
        }

        return CraftingAnalysis.UNINDEXED;
    }

    private static Item[] extractVanillaAnchorItems(Ingredient ingredient) {
        if (ingredient == null || !ingredient.isVanilla()) {
            return null;
        }
        Item[] items = resolveVanillaItems(ingredient);
        return items == NO_ITEMS ? null : items;
    }

    /**
     * Items of a vanilla ingredient: {@link #NO_ITEMS} when it expands to nothing,
     * {@code null} when it cannot safely anchor a bucket.
     */
    private static Item[] resolveVanillaItems(Ingredient ingredient) {
        Item[] tagged = readSingleTag(ingredient);
        if (tagged != null) {
            return tagged;
        }
        ItemStack[] stacks = ingredient.getItems();
        return stacks.length == 0 ? NO_ITEMS : extractDistinctNonAirItems(stacks);
    }

    /**
     * Reads the bound holders of an unresolved single-tag ingredient without building its
     * stack array. Returns {@code null} (use {@code getItems()}) for anything else, including
     * empty tags, whose placeholder behaviour belongs to {@code getItems()}.
     */
    @SuppressWarnings("unchecked")
    private static Item[] readSingleTag(Ingredient ingredient) {
        if (INGREDIENT_VALUES == null || INGREDIENT_STACKS == null) {
            return null;
        }
        try {
            if (INGREDIENT_STACKS.get(ingredient) != null) {
                return null;
            }
            Object[] values = (Object[]) INGREDIENT_VALUES.get(ingredient);
            if (values == null || values.length != 1
                    || values[0].getClass().getDeclaringClass() != Ingredient.class) {
                return null;
            }
            Field tagField = findField(values[0].getClass(), type -> type == TagKey.class);
            if (tagField == null) {
                return null;
            }
            ArrayList<Item> items = new ArrayList<>();
            for (Holder<Item> holder : Registry.ITEM.getTagOrEmpty((TagKey<Item>) tagField.get(values[0]))) {
                Item item = holder.value();
                if (item == Items.AIR) {
                    return null;
                }
                items.add(item);
            }
            return items.isEmpty() ? null : items.toArray(NO_ITEMS);
        } catch (IllegalAccessException exception) {
            return null;
        }
    }

    private static Field findField(Class<?> owner, java.util.function.Predicate<Class<?>> typeTest) {
        for (Field field : owner.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && typeTest.test(field.getType())) {
                return field.trySetAccessible() ? field : null;
            }
        }
        return null;
    }

    /**
     * Returns the deduplicated array of non-air {@link Item}s in {@code stacks}, or
     * {@code null} if any stack is empty/air (in which case the ingredient could match an
     * empty slot and must not be used as a non-empty anchor).
     */
    private static Item[] extractDistinctNonAirItems(ItemStack[] stacks) {
        if (stacks.length == 0) {
            return null;
        }
        if (stacks.length == 1) {
            ItemStack s = stacks[0];
            if (s == null || s.isEmpty()) {
                return null;
            }
            Item item = s.getItem();
            return item == Items.AIR ? null : new Item[] {item};
        }
        Item[] items = new Item[stacks.length];
        int count = 0;
        for (ItemStack s : stacks) {
            if (s == null || s.isEmpty()) {
                return null;
            }
            Item item = s.getItem();
            if (item == Items.AIR) {
                return null;
            }
            if (!containsIdentity(items, count, item)) {
                items[count++] = item;
            }
        }
        if (count == 0) {
            return null;
        }
        return count == items.length ? items : Arrays.copyOf(items, count);
    }

    private static final class Entry {
        final int order;
        final Recipe<?> recipe;
        final byte minWidth;
        final byte minHeight;
        final short exactNonEmptySlots;

        Entry(int order, Recipe<?> recipe, byte minWidth, byte minHeight, short exactNonEmptySlots) {
            this.order = order;
            this.recipe = recipe;
            this.minWidth = minWidth;
            this.minHeight = minHeight;
            this.exactNonEmptySlots = exactNonEmptySlots;
        }

        boolean passesPrefilter(int nonEmptySlots, int gridWidth, int gridHeight) {
            if (exactNonEmptySlots >= 0 && nonEmptySlots != exactNonEmptySlots) {
                return false;
            }
            if (minWidth > 0 && (gridWidth < minWidth || gridHeight < minHeight)) {
                return false;
            }
            return true;
        }
    }

    private record CraftingAnalysis(Item[] anchor, byte minWidth, byte minHeight, short exactNonEmptySlots) {
        static final CraftingAnalysis UNINDEXED = new CraftingAnalysis(null, (byte) 0, (byte) 0, (short) -1);
    }

    private record OrderedMatch<T>(int order, T recipe) {
    }
}
