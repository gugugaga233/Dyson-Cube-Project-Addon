package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.TestItems;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactFluidStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.registries.RegistryObject;
import org.junit.jupiter.api.Test;

class DysonCellRecipeCategoryTest {
    @Test
    void loadedExactCellRecipesRenderTheActualLevelTwentyGrid() throws ReflectiveOperationException {
        var gold = TestItems.compressed("jei_cell_compressed_gold");
        var fixtures = Map.of(
                DCPContent.Items.COMPRESSED_GOLD_BLOCK, gold,
                AE2Integration.DYSON_STORAGE_CELL, registerCell(AE2Integration.DYSON_STORAGE_CELL),
                AE2Integration.DYSON_FLUID_STORAGE_CELL, registerCell(AE2Integration.DYSON_FLUID_STORAGE_CELL),
                AE2Integration.DYSON_EXACT_STORAGE_CELL, registerCell(AE2Integration.DYSON_EXACT_STORAGE_CELL),
                AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL, registerCell(AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL));
        var registryValue = RegistryObject.class.getDeclaredField("value");
        registryValue.setAccessible(true);
        Map<RegistryObject<?>, Object> original = new HashMap<>();
        for (var fixture : fixtures.entrySet()) {
            original.put(fixture.getKey(), registryValue.get(fixture.getKey()));
        }
        try {
            for (var fixture : fixtures.entrySet()) registryValue.set(fixture.getKey(), fixture.getValue());
            var recipeCategory = CraftingBookCategory.MISC;
            var exact = new DysonExactStorageCellRecipe(recipeId(AE2Integration.DYSON_EXACT_STORAGE_CELL), recipeCategory);
            var exactFluid = new DysonExactFluidStorageCellRecipe(
                    recipeId(AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL), recipeCategory);
            var centers = Map.of(
                    exact.getId(), fixtures.get(AE2Integration.DYSON_STORAGE_CELL),
                    exactFluid.getId(), fixtures.get(AE2Integration.DYSON_FLUID_STORAGE_CELL));
            var manager = new RecipeManager();
            manager.replaceRecipes(List.of(exact, exactFluid));
            var display = DysonCellRecipeCategory.collect(manager, RegistryAccess.EMPTY);
            assertEquals(2, display.size());
            var helper = (IGuiHelper) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{IGuiHelper.class}, (proxy, method, args) -> null);
            var category = new DysonCellRecipeCategory(helper);
            for (var recipe : display) {
                var slots = new ArrayList<SlotPlacement>();
                category.setRecipe(builder(slots), recipe, null);
                assertEquals(10, slots.size());
                for (int index = 0; index < 9; index++) {
                    var slot = slots.get(index);
                    assertEquals(RecipeIngredientRole.INPUT, slot.role());
                    assertEquals(1 + index % 3 * 18, slot.x());
                    assertEquals(1 + index / 3 * 18, slot.y());
                    var stack = slot.stacks().get(0);
                    if (index == 4) {
                        assertSame(centers.get(recipe.id()), stack.getItem());
                    } else {
                        assertSame(gold, stack.getItem());
                        assertEquals(BigInteger.valueOf(20), CompressedItem.getLevel(stack));
                    }
                }
                assertEquals(RecipeIngredientRole.OUTPUT, slots.get(9).role());
                assertTrue(ItemStack.matches(manager.byKey(recipe.id()).orElseThrow().getResultItem(RegistryAccess.EMPTY),
                        slots.get(9).stacks().get(0)));
            }
            manager.replaceRecipes(List.of(exact));
            assertEquals(List.of(exact.getId()), DysonCellRecipeCategory.collect(manager, RegistryAccess.EMPTY)
                    .stream().map(category::getRegistryName).toList());
        } finally {
            for (var entry : original.entrySet()) registryValue.set(entry.getKey(), entry.getValue());
        }
    }

    private static IRecipeLayoutBuilder builder(List<SlotPlacement> slots) {
        return (IRecipeLayoutBuilder) Proxy.newProxyInstance(IRecipeLayoutBuilder.class.getClassLoader(),
                new Class<?>[]{IRecipeLayoutBuilder.class}, (builder, method, args) -> {
                    var placement = new SlotPlacement((RecipeIngredientRole) args[0], (int) args[1],
                            (int) args[2], new ArrayList<>());
                    slots.add(placement);
                    return Proxy.newProxyInstance(IRecipeSlotBuilder.class.getClassLoader(),
                            new Class<?>[]{IRecipeSlotBuilder.class}, (slot, action, values) -> {
                                if (action.getName().equals("addItemStacks")) {
                                    for (var stack : (List<?>) values[0]) placement.stacks().add((ItemStack) stack);
                                } else if (action.getName().equals("addItemStack")) {
                                    placement.stacks().add((ItemStack) values[0]);
                                }
                                return slot;
                            });
                });
    }

    private static Item registerCell(RegistryObject<?> cell) {
        return TestItems.register(cell.getId().toString(), () -> new Item(new Item.Properties()));
    }

    private static ResourceLocation recipeId(RegistryObject<?> cell) {
        return new ResourceLocation("dysoncubeproject", cell.getId().getPath());
    }

    private record SlotPlacement(RecipeIngredientRole role, int x, int y, List<ItemStack> stacks) { }
}
