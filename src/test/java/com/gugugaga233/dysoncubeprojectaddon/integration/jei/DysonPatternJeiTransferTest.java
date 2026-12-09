package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternEncodingMenu;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import org.junit.jupiter.api.Test;

class DysonPatternJeiTransferTest {
    @Test
    void keepsTheDisplayedJeiColumnForOneByTwoShapedRecipes() {
        Ingredient planks = Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS);
        List<ItemStack> displayed = emptyGrid();
        displayed.set(1, new ItemStack(Items.BIRCH_PLANKS, 64));
        displayed.set(4, new ItemStack(Items.BIRCH_PLANKS, 32));

        List<ItemStack> selected = DysonPatternJeiTransfer.craftingInputs(
                craftingSlots(displayed), Map.of(1, planks, 4, planks));

        assertEquals(9, selected.size());
        assertTrue(selected.get(1).is(Items.BIRCH_PLANKS));
        assertTrue(selected.get(4).is(Items.BIRCH_PLANKS));
        assertTrue(selected.get(0).isEmpty());
        assertTrue(selected.get(3).isEmpty());
        assertEquals(1, selected.get(1).getCount());
        assertTrue(sticks().matches(CraftingInput.ofPositioned(3, 3, selected).input(), null));
    }

    @Test
    void usesDrawableCoordinatesWhenSlotCreationOrderDiffersFromDisplayOrder() {
        Ingredient planks = Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS);
        List<IRecipeSlotView> views = new ArrayList<>();
        for (int gridSlot = 0; gridSlot < 9; gridSlot++) {
            ItemStack selected = gridSlot == 1 || gridSlot == 4
                    ? new ItemStack(Items.BIRCH_PLANKS) : ItemStack.EMPTY;
            views.add(drawable(selected, new Rect2i(gridSlot % 3 * 18, gridSlot / 3 * 18, 16, 16)));
        }
        Collections.reverse(views);

        List<ItemStack> selected = DysonPatternJeiTransfer.craftingInputs(
                slots(views), Map.of(1, planks, 4, planks));

        assertTrue(selected.get(1).is(Items.BIRCH_PLANKS));
        assertTrue(selected.get(4).is(Items.BIRCH_PLANKS));
        assertTrue(selected.get(7).isEmpty());
        assertTrue(sticks().matches(CraftingInput.ofPositioned(3, 3, selected).input(), null));
    }

    @Test
    void refusesAmbiguousDrawableCoordinates() {
        List<IRecipeSlotView> views = new ArrayList<>();
        Map<Integer, Ingredient> ingredients = new LinkedHashMap<>();
        for (int gridSlot = 0; gridSlot < 9; gridSlot++) {
            views.add(drawable(new ItemStack(Items.IRON_INGOT), new Rect2i(0, 0, 16, 16)));
            ingredients.put(gridSlot, Ingredient.of(Items.IRON_INGOT));
        }

        assertThrows(IllegalArgumentException.class,
                () -> DysonPatternJeiTransfer.craftingInputs(slots(views), ingredients));
    }

    @Test
    void keepsHolesInTwoByTwoShapedRecipes() {
        Ingredient iron = Ingredient.of(Items.IRON_INGOT);
        Ingredient gold = Ingredient.of(Items.GOLD_INGOT);
        var recipe = new ShapedRecipe("", CraftingBookCategory.MISC,
                ShapedRecipePattern.of(Map.of('I', iron, 'G', gold), "I ", " G"),
                new ItemStack(Items.CLOCK));
        List<ItemStack> displayed = emptyGrid();
        displayed.set(0, new ItemStack(Items.IRON_INGOT));
        displayed.set(4, new ItemStack(Items.GOLD_INGOT));

        List<ItemStack> selected = DysonPatternJeiTransfer.craftingInputs(
                craftingSlots(displayed), Map.of(0, iron, 4, gold));

        assertTrue(selected.get(1).isEmpty());
        assertTrue(selected.get(3).isEmpty());
        assertTrue(selected.get(4).is(Items.GOLD_INGOT));
        assertTrue(recipe.matches(CraftingInput.ofPositioned(3, 3, selected).input(), null));
    }

    @Test
    void preservesTheDisplayedComponentsInAllNineInputsWithoutMutatingThem() {
        List<ItemStack> displayed = emptyGrid();
        Map<Integer, Ingredient> ingredients = new LinkedHashMap<>();
        for (int gridSlot = 0; gridSlot < 9; gridSlot++) {
            ItemStack stack = new ItemStack(Items.IRON_BLOCK, 64);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("selected " + gridSlot));
            displayed.set(gridSlot, stack);
            ingredients.put(gridSlot, Ingredient.of(Items.IRON_BLOCK));
        }

        List<ItemStack> selected = DysonPatternJeiTransfer.craftingInputs(craftingSlots(displayed), ingredients);

        for (int gridSlot = 0; gridSlot < 9; gridSlot++) {
            assertEquals(1, selected.get(gridSlot).getCount());
            assertEquals(64, displayed.get(gridSlot).getCount());
            assertTrue(ItemStack.isSameItemSameComponents(displayed.get(gridSlot), selected.get(gridSlot)));
            assertNotSame(displayed.get(gridSlot), selected.get(gridSlot));
        }
    }

    @Test
    void refusesMissingDisplayedIngredientsInsteadOfChoosingAnAlternative() {
        Ingredient planks = Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS);

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> DysonPatternJeiTransfer.craftingInputs(craftingSlots(emptyGrid()), Map.of(4, planks)));

        assertTrue(failure.getMessage().contains("选择有效材料"));
    }

    @Test
    void refusesDisplayedItemsOutsideTheRecipeMap() {
        List<ItemStack> displayed = emptyGrid();
        displayed.set(0, new ItemStack(Items.DIRT));
        displayed.set(4, new ItemStack(Items.OAK_PLANKS));

        assertThrows(IllegalArgumentException.class, () -> DysonPatternJeiTransfer.craftingInputs(
                craftingSlots(displayed), Map.of(4, Ingredient.of(Items.OAK_PLANKS))));
    }

    @Test
    void refusesOutOfRangeAndCompactLayoutsInsteadOfShiftingIngredients() {
        Ingredient iron = Ingredient.of(Items.IRON_INGOT);

        assertThrows(IllegalArgumentException.class, () -> DysonPatternJeiTransfer.craftingInputs(
                craftingSlots(emptyGrid()), Map.of(9, iron)));
        assertThrows(IllegalArgumentException.class, () -> DysonPatternJeiTransfer.craftingInputs(
                slots(List.of(input(new ItemStack(Items.IRON_INGOT)))), Map.of(4, iron)));
    }

    @Test
    void cookingCopiesExactlyOneDisplayedInputAndIgnoresOutputAndFuelViews() {
        ItemStack displayed = new ItemStack(Items.RAW_IRON, 64);
        displayed.set(DataComponents.CUSTOM_NAME, Component.literal("selected input"));
        IRecipeSlotsView views = slots(List.of(
                new SlotView(RecipeIngredientRole.OUTPUT, new ItemStack(Items.COMMAND_BLOCK)),
                new SlotView(RecipeIngredientRole.RENDER_ONLY, new ItemStack(Items.COAL)),
                input(displayed)));

        List<ItemStack> selected = DysonPatternJeiTransfer.cookingInputs(
                views, Ingredient.of(Items.IRON_ORE, Items.RAW_IRON));

        assertEquals(1, selected.size());
        assertEquals(1, selected.getFirst().getCount());
        assertEquals(64, displayed.getCount());
        assertTrue(ItemStack.isSameItemSameComponents(displayed, selected.getFirst()));
        assertNotSame(displayed, selected.getFirst());
    }

    @Test
    void cookingRefusesMissingInvalidOrMultipleInputs() {
        Ingredient iron = Ingredient.of(Items.RAW_IRON);

        assertThrows(IllegalArgumentException.class,
                () -> DysonPatternJeiTransfer.cookingInputs(slots(List.of()), iron));
        assertThrows(IllegalArgumentException.class,
                () -> DysonPatternJeiTransfer.cookingInputs(slots(List.of(input(ItemStack.EMPTY))), iron));
        assertThrows(IllegalArgumentException.class, () -> DysonPatternJeiTransfer.cookingInputs(
                slots(List.of(input(new ItemStack(Items.DIRT)))), iron));
        assertThrows(IllegalArgumentException.class, () -> DysonPatternJeiTransfer.cookingInputs(
                slots(List.of(input(new ItemStack(Items.RAW_IRON)), input(new ItemStack(Items.RAW_IRON)))), iron));
    }

    @Test
    void craftingPreflightAcceptsTheDisplayWithoutTouchingAMenu() {
        Ingredient planks = Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS);
        var handler = new DysonPatternJeiTransfer<>(RecipeTypes.CRAFTING, menuType(),
                helper(Map.of(1, planks, 4, planks)), DysonPatternJeiTransfer.InputKind.CRAFTING);
        List<ItemStack> displayed = emptyGrid();
        displayed.set(1, new ItemStack(Items.BIRCH_PLANKS));
        displayed.set(4, new ItemStack(Items.BIRCH_PLANKS));

        for (boolean maxTransfer : List.of(false, true)) {
            assertNull(handler.transferRecipe(null, new RecipeHolder<>(recipeId(), sticks()),
                    craftingSlots(displayed), null, maxTransfer, false));
        }
    }

    @Test
    void cookingPreflightAcceptsBothSupportedTypesWithoutTouchingAMenu() {
        Ingredient iron = Ingredient.of(Items.RAW_IRON);
        var smelting = new DysonPatternJeiTransfer<>(RecipeTypes.SMELTING, menuType(),
                helper(Map.of()), DysonPatternJeiTransfer.InputKind.SMELTING);
        var blasting = new DysonPatternJeiTransfer<>(RecipeTypes.BLASTING, menuType(),
                helper(Map.of()), DysonPatternJeiTransfer.InputKind.BLASTING);
        IRecipeSlotsView views = slots(List.of(input(new ItemStack(Items.RAW_IRON, 64))));

        for (boolean maxTransfer : List.of(false, true)) {
            assertNull(smelting.transferRecipe(null, new RecipeHolder<>(recipeId(),
                    new SmeltingRecipe("", CookingBookCategory.MISC, iron, new ItemStack(Items.IRON_INGOT), 0, 200)),
                    views, null, maxTransfer, false));
            assertNull(blasting.transferRecipe(null, new RecipeHolder<>(recipeId(),
                    new BlastingRecipe("", CookingBookCategory.MISC, iron, new ItemStack(Items.IRON_INGOT), 0, 100)),
                    views, null, maxTransfer, false));
        }
    }

    @Test
    void failedPreflightReturnsAReadableErrorWithoutTouchingAMenu() {
        Ingredient planks = Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS);
        var handler = new DysonPatternJeiTransfer<>(RecipeTypes.CRAFTING, menuType(),
                helper(Map.of(1, planks, 4, planks)), DysonPatternJeiTransfer.InputKind.CRAFTING);

        IRecipeTransferError error = handler.transferRecipe(null, new RecipeHolder<>(recipeId(), sticks()),
                craftingSlots(emptyGrid()), null, false, false);

        assertNotNull(error);
        assertEquals(IRecipeTransferError.Type.USER_FACING, error.getType());
        assertFalse(error.getTooltip().getFirst().getString().isBlank());
    }

    private static ShapedRecipe sticks() {
        return new ShapedRecipe("", CraftingBookCategory.MISC, ShapedRecipePattern.of(
                Map.of('P', Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS)), "P", "P"),
                new ItemStack(Items.STICK, 4));
    }

    private static ResourceLocation recipeId() {
        return ResourceLocation.fromNamespaceAndPath("dyson_jei_test", "selected");
    }

    private static MenuType<DysonPatternEncodingMenu> menuType() {
        return new MenuType<>((containerId, inventory) -> {
            throw new AssertionError("Preflight must not create a menu");
        }, FeatureFlags.VANILLA_SET);
    }

    private static List<ItemStack> emptyGrid() {
        return new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
    }

    private static IRecipeSlotsView craftingSlots(List<ItemStack> displayed) {
        List<IRecipeSlotView> views = new ArrayList<>();
        views.add(new SlotView(RecipeIngredientRole.OUTPUT, new ItemStack(Items.COMMAND_BLOCK)));
        displayed.forEach(stack -> views.add(input(stack)));
        return slots(views);
    }

    private static IRecipeSlotsView slots(List<IRecipeSlotView> views) {
        return () -> views;
    }

    private static IRecipeSlotView input(ItemStack stack) {
        return new SlotView(RecipeIngredientRole.INPUT, stack);
    }

    private static IRecipeSlotView drawable(ItemStack stack, Rect2i area) {
        return (IRecipeSlotView) Proxy.newProxyInstance(IRecipeSlotDrawable.class.getClassLoader(),
                new Class<?>[]{IRecipeSlotDrawable.class}, (proxy, method, arguments) -> switch (method.getName()) {
                    case "getRole" -> RecipeIngredientRole.INPUT;
                    case "getRect" -> area;
                    case "getDisplayedItemStack" -> stack.isEmpty() ? Optional.empty() : Optional.of(stack);
                    default -> throw new AssertionError("Unexpected drawable call: " + method.getName());
                });
    }

    private static IRecipeTransferHandlerHelper helper(Map<Integer, Ingredient> ingredients) {
        return (IRecipeTransferHandlerHelper) Proxy.newProxyInstance(
                IRecipeTransferHandlerHelper.class.getClassLoader(),
                new Class<?>[]{IRecipeTransferHandlerHelper.class}, (proxy, method, arguments) -> {
                    return switch (method.getName()) {
                        case "getGuiSlotIndexToIngredientMap" -> ingredients;
                        case "createUserErrorWithTooltip" -> new UserError((Component) arguments[0]);
                        default -> throw new AssertionError("Unexpected JEI helper call: " + method.getName());
                    };
                });
    }

    private record SlotView(RecipeIngredientRole role, ItemStack displayed) implements IRecipeSlotView {
        @Override
        public RecipeIngredientRole getRole() {
            return role;
        }

        @Override
        public Optional<ItemStack> getDisplayedItemStack() {
            return displayed.isEmpty() ? Optional.empty() : Optional.of(displayed);
        }

        @Override
        public Stream<ITypedIngredient<?>> getAllIngredients() {
            throw new AssertionError("Transfer must use the displayed selection");
        }

        @Override
        public List<ITypedIngredient<?>> getAllIngredientsList() {
            throw new AssertionError("Transfer must use the displayed selection");
        }

        @Override
        public Optional<ITypedIngredient<?>> getDisplayedIngredient() {
            throw new AssertionError("Transfer must read the displayed item stack");
        }

        @Override
        public void drawHighlight(GuiGraphics graphics, int color) {
            throw new AssertionError("Transfer must not draw slot highlights");
        }

        @Override
        public Optional<String> getSlotName() {
            return Optional.empty();
        }
    }

    private record UserError(Component message) implements IRecipeTransferError {
        @Override
        public Type getType() {
            return Type.USER_FACING;
        }

        @Override
        public List<Component> getTooltip() {
            return List.of(message);
        }
    }
}
