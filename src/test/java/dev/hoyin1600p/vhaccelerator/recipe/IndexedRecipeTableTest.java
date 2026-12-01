package dev.hoyin1600p.vhaccelerator.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IndexedRecipeTableTest {

    private static Item[] ITEMS;

    @BeforeAll
    static void fakeBootstrap() throws Exception {
        SharedConstants.tryDetectVersion();
        Field guard = Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
        // Touch Registry.REGISTRY first (matching Bootstrap.bootStrap order) so GameData and Registry
        // initialize without a circular <clinit>, giving us real registered vanilla Items for StackedContents.
        if (net.minecraft.core.Registry.REGISTRY.keySet().isEmpty()) {
            throw new IllegalStateException("Expected built-in registries");
        }
        List<Item> collected = new java.util.ArrayList<>(60);
        for (Item item : net.minecraft.core.Registry.ITEM) {
            if (item != net.minecraft.world.item.Items.AIR) {
                collected.add(item);
                if (collected.size() == 60) {
                    break;
                }
            }
        }
        assertEquals(60, collected.size());
        ITEMS = collected.toArray(new Item[0]);
    }

    @BeforeEach
    void resetMetrics() {
        RecipeIndexMetrics.resetForTests();
    }

    @Test
    void craftingTableMatchesVanillaBitForBitIncludingConflictsCustomAndEmptyGrids() {
        Map<ResourceLocation, Recipe<?>> recipes = new LinkedHashMap<>();

        // 1. Add 450 background shaped/shapeless noise recipes across various items.
        for (int i = 0; i < 450; i++) {
            Item a = ITEMS[10 + (i % 45)];
            Item b = ITEMS[10 + ((i * 7 + 3) % 45)];
            Item out = ITEMS[10 + ((i * 13) % 45)];
            ResourceLocation rl = new ResourceLocation("vha", "bg_" + i);
            if ((i & 1) == 0) {
                NonNullList<Ingredient> list = NonNullList.of(
                        Ingredient.EMPTY,
                        Ingredient.of(a),
                        Ingredient.of(b),
                        Ingredient.EMPTY,
                        Ingredient.of(a)
                );
                recipes.put(rl, new ShapedRecipe(rl, "", 2, 2, list, new ItemStack(out)));
            } else {
                NonNullList<Ingredient> list = NonNullList.create();
                list.add(Ingredient.of(a));
                list.add(Ingredient.of(b));
                list.add(Ingredient.of(a));
                recipes.put(rl, new ShapelessRecipe(rl, "", new ItemStack(out), list));
            }
        }

        // 2. Multi-match conflict (Polymorph case) + exact order preservation:
        //    ITEMS[0] + ITEMS[1] matches three recipes: shaped(out=ITEMS[5]), custom(out=ITEMS[2]), shapeless(out=ITEMS[3]).
        ResourceLocation shapedConflict = new ResourceLocation("vha", "conflict_shaped");
        recipes.put(
                shapedConflict,
                new ShapedRecipe(
                        shapedConflict,
                        "",
                        2,
                        1,
                        NonNullList.of(Ingredient.EMPTY, Ingredient.of(ITEMS[0]), Ingredient.of(ITEMS[1])),
                        new ItemStack(ITEMS[5])
                )
        );
        ResourceLocation customConflict = new ResourceLocation("vha", "conflict_custom");
        recipes.put(
                customConflict,
                new CustomRecipe(customConflict) {
                    @Override
                    public boolean matches(CraftingContainer inv, Level level) {
                        return countItem(inv, ITEMS[0]) == 1 && countItem(inv, ITEMS[1]) == 1 && nonEmptyCount(inv) == 2;
                    }

                    @Override
                    public ItemStack assemble(CraftingContainer inv) {
                        return new ItemStack(ITEMS[2]);
                    }

                    @Override
                    public ItemStack getResultItem() {
                        return new ItemStack(ITEMS[2]);
                    }

                    @Override
                    public boolean canCraftInDimensions(int w, int h) {
                        return w * h >= 2;
                    }

                    @Override
                    public RecipeSerializer<?> getSerializer() {
                        return null;
                    }
                }
        );
        ResourceLocation shapelessConflict = new ResourceLocation("vha", "conflict_shapeless");
        NonNullList<Ingredient> slConflict = NonNullList.create();
        slConflict.add(Ingredient.of(ITEMS[0]));
        slConflict.add(Ingredient.of(ITEMS[1]));
        recipes.put(shapelessConflict, new ShapelessRecipe(shapelessConflict, "", new ItemStack(ITEMS[3]), slConflict));

        // 3. Multi-item anchor ingredient (tag-like): putting BOTH ITEMS[6] and ITEMS[7] in the same grid
        //    must NOT duplicate the recipe in findAll().
        ResourceLocation multiAnchor = new ResourceLocation("vha", "multi_anchor_pair");
        Ingredient woodLike = Ingredient.of(ITEMS[6], ITEMS[7]);
        recipes.put(
                multiAnchor,
                new ShapedRecipe(
                        multiAnchor,
                        "",
                        2,
                        1,
                        NonNullList.of(Ingredient.EMPTY, woodLike, woodLike),
                        new ItemStack(ITEMS[8])
                )
        );

        // 4. 3x3-only recipe (must NOT match a 2x2 grid).
        ResourceLocation threeByThree = new ResourceLocation("vha", "big_3x3");
        NonNullList<Ingredient> grid9 = NonNullList.withSize(9, Ingredient.of(ITEMS[9]));
        recipes.put(threeByThree, new ShapedRecipe(threeByThree, "", 3, 3, grid9, new ItemStack(ITEMS[4])));

        // 5. Recipe with a non-vanilla custom Ingredient subclass (must still match!).
        ResourceLocation customIngRecipe = new ResourceLocation("vha", "custom_ingredient");
        Ingredient customIng = new Ingredient(Stream.empty()) {
            @Override
            public boolean test(ItemStack stack) {
                return stack != null && !stack.isEmpty() && stack.getItem() == ITEMS[4];
            }
        };
        recipes.put(
                customIngRecipe,
                new ShapedRecipe(
                        customIngRecipe,
                        "",
                        1,
                        1,
                        NonNullList.of(Ingredient.EMPTY, customIng),
                        new ItemStack(ITEMS[5])
                )
        );

        IndexedRecipeTable table = IndexedRecipeTable.build(
                RecipeType.CRAFTING,
                recipes,
                RecipeIndexEpoch.current()
        );

        // Build test grids covering every edge case.
        List<CraftingContainer> testGrids = List.of(
                grid(3, 3), // empty
                grid(3, 3, 0, ITEMS[0], 1, ITEMS[1]), // 3-way conflict (shaped first, then custom, then shapeless)
                grid(3, 3, 0, ITEMS[1], 1, ITEMS[0]), // mirrored shaped + custom + shapeless
                grid(3, 3, 0, ITEMS[0], 4, ITEMS[1]), // non-adjacent -> custom + shapeless only!
                grid(3, 3, 0, ITEMS[6], 1, ITEMS[7]), // two different items in same anchor bucket -> no dup!
                grid(2, 2, 0, ITEMS[9], 1, ITEMS[9], 2, ITEMS[9], 3, ITEMS[9]), // 2x2 miss for 3x3 recipe
                grid(3, 3, 0, ITEMS[9], 1, ITEMS[9], 2, ITEMS[9], 3, ITEMS[9], 4, ITEMS[9], 5, ITEMS[9], 6, ITEMS[9], 7, ITEMS[9], 8, ITEMS[9]), // 3x3 hit
                grid(3, 3, 4, ITEMS[4]), // custom non-vanilla Ingredient subclass
                grid(3, 3, 0, ITEMS[55], 1, ITEMS[56], 2, ITEMS[57]) // total miss
        );

        for (CraftingContainer container : testGrids) {
            Optional<CraftingRecipe> vanillaFirst = vanillaGetRecipeFor(RecipeType.CRAFTING, recipes, container);
            Optional<CraftingRecipe> indexedFirst = table.findFirst(RecipeType.CRAFTING, container, null);
            assertEquals(vanillaFirst, indexedFirst, "findFirst mismatch for grid");

            List<CraftingRecipe> vanillaAll = vanillaGetRecipesFor(RecipeType.CRAFTING, recipes, container);
            List<CraftingRecipe> indexedAll = table.findAll(RecipeType.CRAFTING, container, null);
            assertEquals(vanillaAll, indexedAll, "findAll mismatch for grid");
        }

        // Verify massive scan reduction on the 450+ recipe book.
        RecipeIndexMetrics.Snapshot snap = RecipeIndexMetrics.snapshot();
        assertEquals(1, snap.tablesBuilt());
        assertEquals(testGrids.size(), snap.singleLookups());
        assertEquals(testGrids.size(), snap.multiLookups());
        double skippedPct = 100.0 * (1.0 - (double) snap.candidatesTested() / snap.vanillaScanTotal());
        assertTrue(skippedPct > 95.0, "Expected >95% candidates skipped, got " + skippedPct + "%");
    }

    @Test
    void smeltingAndStonecuttingSingleSlotIndexMatchesVanillaAndInvalidatesCleanly() {
        Map<ResourceLocation, Recipe<?>> smelting = new LinkedHashMap<>();
        for (int i = 0; i < 40; i++) {
            ResourceLocation rl = new ResourceLocation("vha", "smelt_" + i);
            smelting.put(rl, new SmeltingRecipe(rl, "", Ingredient.of(ITEMS[i]), new ItemStack(ITEMS[(i + 1) % 40]), 0.1f, 200));
        }
        // Duplicate input recipe to verify multi-match sorting & order preservation.
        ResourceLocation dup = new ResourceLocation("vha", "smelt_dup_0");
        smelting.put(dup, new SmeltingRecipe(dup, "", Ingredient.of(ITEMS[0]), new ItemStack(ITEMS[0]), 0.1f, 200));

        long epoch = RecipeIndexEpoch.current();
        IndexedRecipeTable table = IndexedRecipeTable.build(RecipeType.SMELTING, smelting, epoch);
        assertTrue(table.isValidFor(smelting, epoch));

        for (Item probe : new Item[] {ITEMS[0], ITEMS[17], ITEMS[55]}) {
            SimpleContainer c = new SimpleContainer(new ItemStack(probe));
            assertEquals(
                    vanillaGetRecipeFor(RecipeType.SMELTING, smelting, c),
                    table.findFirst(RecipeType.SMELTING, c, null)
            );
            assertEquals(
                    vanillaGetRecipesFor(RecipeType.SMELTING, smelting, c),
                    table.findAll(RecipeType.SMELTING, c, null)
            );
        }

        // Empty furnace container.
        SimpleContainer empty = new SimpleContainer(1);
        assertEquals(Optional.empty(), table.findFirst(RecipeType.SMELTING, empty, null));
        assertEquals(List.of(), table.findAll(RecipeType.SMELTING, empty, null));

        // Stonecutter parity check.
        Map<ResourceLocation, Recipe<?>> stone = new LinkedHashMap<>();
        for (int i = 0; i < 10; i++) {
            ResourceLocation rl = new ResourceLocation("vha", "cut_" + i);
            stone.put(rl, new StonecutterRecipe(rl, "", Ingredient.of(ITEMS[0]), new ItemStack(ITEMS[10 - i])));
        }
        IndexedRecipeTable stoneTable = IndexedRecipeTable.build(RecipeType.STONECUTTING, stone, epoch);
        SimpleContainer sc = new SimpleContainer(new ItemStack(ITEMS[0]));
        assertEquals(
                vanillaGetRecipesFor(RecipeType.STONECUTTING, stone, sc),
                stoneTable.findAll(RecipeType.STONECUTTING, sc, null)
        );

        // Epoch invalidation & map-size mutation invalidation.
        RecipeIndexEpoch.invalidate();
        assertFalse(table.isValidFor(smelting, RecipeIndexEpoch.current()));
        smelting.remove(dup);
        assertFalse(table.isValidFor(smelting, epoch));
    }

    @SuppressWarnings("unchecked")
    private static <C extends Container, T extends Recipe<C>> Optional<T> vanillaGetRecipeFor(
            RecipeType<T> type,
            Map<ResourceLocation, Recipe<?>> recipes,
            C container
    ) {
        return recipes.values().stream()
                .flatMap(r -> type.tryMatch((Recipe<C>) r, null, container).stream())
                .findFirst();
    }

    @SuppressWarnings("unchecked")
    private static <C extends Container, T extends Recipe<C>> List<T> vanillaGetRecipesFor(
            RecipeType<T> type,
            Map<ResourceLocation, Recipe<?>> recipes,
            C container
    ) {
        return recipes.values().stream()
                .flatMap(r -> type.tryMatch((Recipe<C>) r, null, container).stream())
                .sorted(Comparator.comparing(r -> r.getResultItem().getDescriptionId()))
                .collect(Collectors.toList());
    }

    private static CraftingContainer grid(int w, int h, Object... slotItemPairs) {
        AbstractContainerMenu dummyMenu = new AbstractContainerMenu(null, 0) {
            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        };
        CraftingContainer cc = new CraftingContainer(dummyMenu, w, h);
        for (int i = 0; i < slotItemPairs.length; i += 2) {
            int slot = (Integer) slotItemPairs[i];
            Item item = (Item) slotItemPairs[i + 1];
            cc.setItem(slot, new ItemStack(item));
        }
        return cc;
    }

    private static int countItem(CraftingContainer inv, Item item) {
        int c = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.getItem() == item) {
                c++;
            }
        }
        return c;
    }

    private static int nonEmptyCount(CraftingContainer inv) {
        int c = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (!inv.getItem(i).isEmpty()) {
                c++;
            }
        }
        return c;
    }
}
