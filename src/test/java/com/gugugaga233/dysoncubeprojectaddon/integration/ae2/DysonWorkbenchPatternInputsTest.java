package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class DysonWorkbenchPatternInputsTest {
    @Test
    void discoversRealEncodedShapedPatternWithAnUnusedDurabilityAlternative() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var recipe = DysonWorkbenchPatternTestSupport.shaped("sticks_with_alternatives",
                new ItemStack(Items.STICK, 4), Map.of('P', Ingredient.of(
                        Items.OAK_PLANKS, Items.IRON_PICKAXE)), "P", "P");
        ItemStack[] grid = DysonWorkbenchPatternTestSupport.grid();
        grid[4] = new ItemStack(Items.OAK_PLANKS);
        grid[7] = new ItemStack(Items.OAK_PLANKS);
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, recipe, true, grid);

        var discovered = DysonWorkbenchPatterns.describe(pattern, level);

        org.junit.jupiter.api.Assertions.assertNotNull(discovered);
        assertEquals(AEItemKey.of(Items.STICK), discovered.output());
        assertEquals(CraftingQuantity.of(4), discovered.outputAmount());
        assertEquals(Map.of(AEItemKey.of(Items.OAK_PLANKS), CraftingQuantity.of(2)), discovered.inputs());
        grid[4] = new ItemStack(Items.IRON_PICKAXE);
        grid[7] = new ItemStack(Items.IRON_PICKAXE);
        assertNull(DysonWorkbenchPatterns.describe(
                DysonWorkbenchPatternTestSupport.encode(level, recipe, true, grid), level));
    }

    @Test
    void matchesUnorderedIngredientsAndRejectsAnExtraIngredient() {
        var ingredients = NonNullList.of(Ingredient.EMPTY,
                Ingredient.of(Items.IRON_INGOT), Ingredient.of(Items.GOLD_INGOT));
        var recipe = new ShapelessRecipe("", CraftingBookCategory.MISC,
                new ItemStack(Items.DIAMOND, 2), ingredients);
        var grid = Arrays.asList(new ItemStack(Items.GOLD_INGOT), ItemStack.EMPTY, ItemStack.EMPTY,
                ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT));

        assertTrue(DysonWorkbenchPatterns.matchesResult(
                recipe, grid, new ItemStack(Items.DIAMOND, 2), null, null));
        grid.set(4, new ItemStack(Items.STONE));
        assertFalse(DysonWorkbenchPatterns.matchesResult(
                recipe, grid, new ItemStack(Items.DIAMOND, 2), null, null));
    }

    @Test
    void matchesShiftedOneByTwoRecipeUsingTheSameTrimmedGridAsAe2() {
        var recipe = sticks();
        var grid = Arrays.asList(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY,
                ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY);

        assertTrue(DysonWorkbenchPatterns.matchesResult(
                recipe, grid, new ItemStack(Items.STICK, 4), null, null));
        assertFalse(DysonWorkbenchPatterns.matchesResult(
                recipe, grid, new ItemStack(Items.STICK, 8), null, null));
        assertFalse(DysonWorkbenchPatterns.matchesResult(
                recipe, grid, new ItemStack(Items.BLAZE_ROD, 4), null, null));
    }

    @Test
    void acceptsSubstitutionPatternsUsingTheirEncodedConcreteInputs() {
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey gold = AEItemKey.of(Items.GOLD_INGOT);
        List<GenericStack> sparse = sparse(iron, iron);

        Map<AEItemKey, CraftingQuantity> inputs = DysonWorkbenchPatterns.declaredInputs(sparse,
                new IPatternDetails.IInput[]{input(new GenericStack[]{
                        new GenericStack(iron, 1), new GenericStack(gold, 1)}, 2, null)});

        assertEquals(Map.of(iron, CraftingQuantity.of(2)), inputs);
    }

    @Test
    void rejectsPatternsWhoseDeclaredConcreteInputsDifferFromEncodedGrid() {
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey gold = AEItemKey.of(Items.GOLD_INGOT);

        Map<AEItemKey, CraftingQuantity> inputs = DysonWorkbenchPatterns.declaredInputs(sparse(iron),
                new IPatternDetails.IInput[]{input(new GenericStack[]{
                        new GenericStack(gold, 1), new GenericStack(iron, 1)}, 1, null)});

        assertNull(inputs);
    }

    @Test
    void rejectsPatternsThatReturnItemsToPreventFreeContainerCrafting() {
        AEItemKey waterBucket = AEItemKey.of(Items.WATER_BUCKET);
        AEItemKey bucket = AEItemKey.of(Items.BUCKET);

        Map<AEItemKey, CraftingQuantity> inputs = DysonWorkbenchPatterns.declaredInputs(sparse(waterBucket),
                new IPatternDetails.IInput[]{input(new GenericStack[]{
                        new GenericStack(waterBucket, 1)}, 1, bucket)});

        assertNull(inputs);
    }

    @Test
    void rejectsDurabilityInputsForTheNormalAeCraftingPath() {
        AEItemKey tool = AEItemKey.of(Items.IRON_PICKAXE);
        assertNull(DysonWorkbenchPatterns.declaredInputs(sparse(tool),
                new IPatternDetails.IInput[]{input(new GenericStack[]{
                        new GenericStack(tool, 1)}, 1, null)}));
    }

    private static List<GenericStack> sparse(AEItemKey... keys) {
        GenericStack[] inputs = new GenericStack[9];
        for (int index = 0; index < keys.length; index++) {
            inputs[index] = new GenericStack(keys[index], 1);
        }
        return Arrays.asList(inputs);
    }

    private static ShapedRecipe sticks() {
        return new ShapedRecipe("", CraftingBookCategory.MISC,
                ShapedRecipePattern.of(Map.of('P', Ingredient.of(Items.OAK_PLANKS)), "P", "P"),
                new ItemStack(Items.STICK, 4));
    }

    private static IPatternDetails.IInput input(
            GenericStack[] choices, long multiplier, AEKey remaining) {
        return new IPatternDetails.IInput() {
            @Override
            public GenericStack[] getPossibleInputs() {
                return choices;
            }

            @Override
            public long getMultiplier() {
                return multiplier;
            }

            @Override
            public boolean isValid(AEKey input, Level level) {
                return Arrays.stream(choices).anyMatch(choice -> choice.what().equals(input));
            }

            @Override
            public AEKey getRemainingKey(AEKey template) {
                return remaining;
            }
        };
    }
}
