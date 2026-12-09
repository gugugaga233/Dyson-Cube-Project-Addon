package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.ProcessingBatchPlanner;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.ProcessingPatternSpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;

@Isolated("Uses globally registered AE2 encoded pattern items")
class CookingProcessingPatternAdmissionTest {
    @Test
    void admitsOnlyTheMatchingRealSmeltingOutput() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("iron", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);

        var admitted = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1), level, recipe.id());

        assertNotNull(admitted);
        assertEquals(recipe.id(), admitted.recipeId());
        assertEquals(CookingProcessingPatternAdmission.RecipeKind.SMELTING, admitted.kind());
        assertEquals(ResourceLocation.parse("dysoncubeproject_addon:vanilla_cooking"), admitted.adapterId());
        assertEquals(AEItemKey.of(Items.IRON_ORE), admitted.input());
        assertEquals(1, admitted.inputAmount());
        assertEquals(AEItemKey.of(Items.IRON_INGOT), admitted.output());
        assertEquals(1, admitted.outputAmount());
    }

    @Test
    void admitsARealBlastingRecipeByItsExactServerId() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<BlastingRecipe> recipe = blasting("raw_iron", Items.RAW_IRON, Items.IRON_INGOT);
        level.add(recipe);

        var admitted = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.RAW_IRON, Items.IRON_INGOT, 1), level, recipe.id());

        assertNotNull(admitted);
        assertEquals(recipe.id(), admitted.recipeId());
        assertEquals(CookingProcessingPatternAdmission.RecipeKind.BLASTING, admitted.kind());
    }

    @Test
    void doesNotSubstituteARecipeWithMatchingInputsWhenTheRequestedIdDiffers() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> smelting = smelting("iron_smelting", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(blasting("iron_blasting", Items.IRON_ORE, Items.GOLD_INGOT));
        level.add(smelting);

        var admitted = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1), level, smelting.id());
        var mismatched = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.GOLD_INGOT, 1), level, smelting.id());

        assertNotNull(admitted);
        assertEquals(smelting.id(), admitted.recipeId());
        assertNull(mismatched);
    }

    @Test
    void rejectsWrongCountsMultipleInputsAndMultipleOutputs() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("iron", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);

        assertNull(CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 2), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(Items.IRON_ORE), 1),
                        new GenericStack(AEItemKey.of(Items.GOLD_ORE), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1))), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(Items.IRON_ORE), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1),
                        new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1))), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.DIAMOND, 1), level, recipe.id()));
    }

    @Test
    void rechecksTheCurrentRecipeManagerInsteadOfRetainingAStaleProof() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("reload", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        IPatternDetails encoded = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
        var admitted = CookingProcessingPatternAdmission.verify(encoded, level, recipe.id());
        assertNotNull(admitted);
        assertTrue(admitted.matchesCurrentRecipe(encoded, level));

        level.remove(recipe.id());

        assertNull(CookingProcessingPatternAdmission.verify(encoded, level, recipe.id()));
        assertFalse(admitted.matchesCurrentRecipe(encoded, level));
    }

    @Test
    void acceptsTheNullPaddedLayoutProducedByARealProcessingPatternEncoder() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("padded", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        List<GenericStack> inputs = new ArrayList<>(Collections.nCopies(AEProcessingPattern.MAX_INPUT_SLOTS, null));
        List<GenericStack> outputs = new ArrayList<>(Collections.nCopies(AEProcessingPattern.MAX_OUTPUT_SLOTS, null));
        inputs.set(inputs.size() - 1, new GenericStack(AEItemKey.of(Items.IRON_ORE), 1));
        outputs.set(0, new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1));

        var admitted = CookingProcessingPatternAdmission.verify(pattern(level, inputs, outputs), level, recipe.id());

        assertNotNull(admitted);
        assertEquals(recipe.id(), admitted.recipeId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"diamond", "barrier", "command_block"})
    void rejectsArbitraryHandAuthoredOutputsEvenIfThePatternDecodes(String outputId) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("ordinary", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        Item output = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("minecraft", outputId));

        assertNull(CookingProcessingPatternAdmission.verify(
                pattern(level, Items.DIRT, output, 64), level, recipe.id()));
    }

    @Test
    void requiresARealRecipeInsteadOfTrustingAValidProcessingDeclaration() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        IPatternDetails encoded = pattern(level, Items.DIRT, Items.DIAMOND, 1);

        assertNull(CookingProcessingPatternAdmission.verify(encoded, level,
                ResourceLocation.parse("cooking_admission_test:missing")));
        assertNull(CookingProcessingPatternAdmission.verify(null, level,
                ResourceLocation.parse("cooking_admission_test:missing")));
        assertNull(CookingProcessingPatternAdmission.verify(encoded, null,
                ResourceLocation.parse("cooking_admission_test:missing")));
        assertNull(CookingProcessingPatternAdmission.verify(encoded, level, null));
    }

    @Test
    void rejectsChangedInputOrOutputComponentsIncludingRenamedMultiblockPlaceholders() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("components", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        ItemStack renamedInput = new ItemStack(Items.IRON_ORE);
        renamedInput.set(DataComponents.CUSTOM_NAME, Component.literal("Machine Frame"));
        ItemStack renamedOutput = new ItemStack(Items.IRON_INGOT);
        renamedOutput.set(DataComponents.CUSTOM_NAME, Component.literal("Creative Controller"));

        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(renamedInput), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1))), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(Items.IRON_ORE), 1)),
                List.of(new GenericStack(AEItemKey.of(renamedOutput), 1))), level, recipe.id()));
    }

    @Test
    void rejectsDurabilityContainerAndFluidInputsAndOutputs() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        for (Item input : List.of(Items.IRON_PICKAXE, Items.LAVA_BUCKET)) {
            RecipeHolder<SmeltingRecipe> recipe = smelting("unsafe_input", input, Items.IRON_INGOT);
            level.add(recipe);
            assertNull(CookingProcessingPatternAdmission.verify(
                    pattern(level, input, Items.IRON_INGOT, 1), level, recipe.id()));
        }
        for (Item output : List.of(Items.IRON_PICKAXE, Items.LAVA_BUCKET)) {
            RecipeHolder<SmeltingRecipe> recipe = smelting("unsafe_output", Items.IRON_ORE, output);
            level.add(recipe);
            assertNull(CookingProcessingPatternAdmission.verify(
                    pattern(level, Items.IRON_ORE, output, 1), level, recipe.id()));
        }
        RecipeHolder<SmeltingRecipe> recipe = smelting("fluid", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEFluidKey.of(Fluids.WATER), 1000)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1))), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(Items.IRON_ORE), 1)),
                List.of(new GenericStack(AEFluidKey.of(Fluids.WATER), 1000))), level, recipe.id()));
    }

    @Test
    void rejectsUnknownCookingSubclassesAndOtherCookingTypes() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ResourceLocation customId = ResourceLocation.parse("cooking_admission_test:custom");
        level.add(new RecipeHolder<>(customId, new SmeltingRecipe("", CookingBookCategory.MISC,
                Ingredient.of(Items.IRON_ORE), new ItemStack(Items.IRON_INGOT), 0, 200) {
        }));
        IPatternDetails encoded = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
        assertNull(CookingProcessingPatternAdmission.verify(encoded, level, customId));

        ResourceLocation smokingId = ResourceLocation.parse("cooking_admission_test:smoking");
        level.add(new RecipeHolder<>(smokingId, new SmokingRecipe("", CookingBookCategory.MISC,
                Ingredient.of(Items.IRON_ORE), new ItemStack(Items.IRON_INGOT), 0, 100)));
        assertNull(CookingProcessingPatternAdmission.verify(encoded, level, smokingId));
    }

    @Test
    void rejectsCustomIngredientsBeforeCallingTheirDynamicMatcher() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ICustomIngredient custom = new ICustomIngredient() {
            @Override
            public boolean test(ItemStack stack) {
                throw new AssertionError("custom ingredient must not execute during this admission");
            }

            @Override
            public Stream<ItemStack> getItems() {
                return Stream.of(new ItemStack(Items.IRON_ORE));
            }

            @Override
            public boolean isSimple() {
                return true;
            }

            @Override
            public IngredientType<?> getType() {
                throw new AssertionError("custom ingredient must not be serialized");
            }
        };
        ResourceLocation id = ResourceLocation.parse("cooking_admission_test:custom_ingredient");
        level.add(new RecipeHolder<>(id, new SmeltingRecipe("", CookingBookCategory.MISC,
                custom.toVanilla(), new ItemStack(Items.IRON_INGOT), 0, 200)));

        assertNull(CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1), level, id));
    }

    @Test
    void preservesTheActualRecipeYieldInsteadOfAssumingOneItem() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ResourceLocation id = ResourceLocation.parse("cooking_admission_test:double_yield");
        level.add(new RecipeHolder<>(id, new SmeltingRecipe("", CookingBookCategory.MISC,
                Ingredient.of(Items.IRON_ORE), new ItemStack(Items.IRON_INGOT, 2), 0, 200)));

        var admitted = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 2), level, id);

        assertNotNull(admitted);
        assertEquals(2, admitted.outputAmount());
        assertNull(CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1), level, id));
    }

    @Test
    void retainsExperienceAndCookingTimeInsteadOfInferringThemFromPatternOutputs() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ResourceLocation id = ResourceLocation.parse("cooking_admission_test:experience");
        level.add(new RecipeHolder<>(id, new SmeltingRecipe("", CookingBookCategory.MISC,
                Ingredient.of(Items.IRON_ORE), new ItemStack(Items.IRON_INGOT), 0.7F, 200)));

        var admitted = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1), level, id);

        assertNotNull(admitted);
        assertEquals(0.7F, admitted.experiencePerOperation());
        assertEquals(200, admitted.cookingTime());
    }

    @Test
    void rejectsDuplicatedAndNonUnitInputsInsteadOfSilentlyNormalizingTheirDeclarations() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("input_count", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);

        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(Items.IRON_ORE), 2)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1))), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(pattern(level,
                List.of(new GenericStack(AEItemKey.of(Items.IRON_ORE), 1),
                        new GenericStack(AEItemKey.of(Items.IRON_ORE), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 2))), level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, Long.MAX_VALUE), level, recipe.id()));
    }

    @Test
    void allowsRenamingThePatternWithoutTreatingItsNameAsARecipeIdentity() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("pattern_name", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        IPatternDetails original = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
        ItemStack renamed = original.getDefinition().toStack();
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Creative Controller"));
        IPatternDetails encoded = PatternDetailsHelper.decodePattern(renamed, level);
        assertNotNull(encoded);

        assertNotNull(CookingProcessingPatternAdmission.verify(encoded, level, recipe.id()));
        assertNull(CookingProcessingPatternAdmission.verify(encoded, level,
                ResourceLocation.parse("cooking_admission_test:creative_controller")));
    }

    @Test
    void rejectsMutableDecodedInputsThatDisagreeWithTheOriginalEncodedPayload() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("mutated", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        IPatternDetails encoded = pattern(level, Items.DIRT, Items.IRON_INGOT, 1);
        encoded.getInputs()[0].getPossibleInputs()[0] = new GenericStack(AEItemKey.of(Items.IRON_ORE), 1);

        assertNull(CookingProcessingPatternAdmission.verify(encoded, level, recipe.id()));
    }

    @Test
    void rejectsAnOldProofAfterReplacementEvenWhenTheRecipeIdAndOutputStayTheSame() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("changed", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        IPatternDetails encoded = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
        var admitted = CookingProcessingPatternAdmission.verify(encoded, level, recipe.id());
        assertNotNull(admitted);
        level.add(new RecipeHolder<>(recipe.id(), new SmeltingRecipe("", CookingBookCategory.MISC,
                Ingredient.of(Items.IRON_ORE), new ItemStack(Items.IRON_INGOT), 0.0F, 400)));

        assertFalse(admitted.matchesCurrentRecipe(encoded, level));
        var replacement = CookingProcessingPatternAdmission.verify(encoded, level, recipe.id());
        assertNotNull(replacement);
        assertEquals(400, replacement.cookingTime());
    }

    @Test
    void neverReusesAProofAcrossServerWorlds() throws Exception {
        var firstLevel = DysonWorkbenchPatternTestSupport.level();
        var secondLevel = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("shared", Items.IRON_ORE, Items.IRON_INGOT);
        firstLevel.add(recipe);
        secondLevel.add(recipe);
        IPatternDetails encoded = pattern(firstLevel, Items.IRON_ORE, Items.IRON_INGOT, 1);
        var admitted = CookingProcessingPatternAdmission.verify(encoded, firstLevel, recipe.id());

        assertNotNull(admitted);
        assertTrue(admitted.matchesCurrentRecipe(encoded, firstLevel));
        assertFalse(admitted.matchesCurrentRecipe(encoded, secondLevel));
        assertFalse(admitted.matchesCurrentRecipe(encoded, null));
    }

    @Test
    void invalidatesAProofWhenTheSameWorldReplacesItsRecipeManager() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("manager_swap", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        IPatternDetails encoded = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
        var admitted = CookingProcessingPatternAdmission.verify(encoded, level, recipe.id());
        assertNotNull(admitted);
        var manager = new RecipeManager(RegistryAccess.EMPTY);
        manager.replaceRecipes(List.of(recipe));
        var field = level.getClass().getDeclaredField("recipes");
        field.setAccessible(true);
        field.set(level, manager);

        assertFalse(admitted.matchesCurrentRecipe(encoded, level));
        assertNotNull(CookingProcessingPatternAdmission.verify(encoded, level, recipe.id()));
    }

    @Test
    void suppliesTheRealRecipeToTheFluxPlannerWithoutNarrowingTheOrderOrChangingStock() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<SmeltingRecipe> recipe = smelting("large", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(recipe);
        var admitted = CookingProcessingPatternAdmission.verify(
                pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1), level, recipe.id());
        assertNotNull(admitted);
        var requested = CraftingQuantity.scientific("1", AbsoluteInteger.parse("1e11"));
        var stock = Map.of(AEItemKey.of(Items.IRON_ORE), requested);
        var perOperation = CraftingQuantity.of(2);
        var spec = new ProcessingPatternSpec(admitted.adapterId(), admitted.recipeId(), admitted.patternKey(),
                Map.of(admitted.input(), CraftingQuantity.of(admitted.inputAmount())),
                Map.of(admitted.output(), CraftingQuantity.of(admitted.outputAmount())), perOperation);

        var plan = new ProcessingBatchPlanner().plan(spec, AEItemKey.of(Items.IRON_INGOT),
                requested, stock, requested.multiply(perOperation));

        assertTrue(plan.isReady());
        assertEquals(stock, plan.inputDebits());
        assertEquals(stock, plan.availableInputs());
        assertEquals(Map.of(AEItemKey.of(Items.IRON_INGOT), requested), plan.outputs());
        assertEquals(requested.multiply(perOperation), plan.energyRequiredFe());
        assertEquals(recipe.id(), spec.recipeId());
        assertEquals(admitted.patternKey(), spec.patternKey());
    }

    @Test
    void performsOnlyTheRequestedIdLookupInALargeServerRecipeSet() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var manager = new CountingRecipeManager();
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (int index = 0; index < 10_000; index++) {
            recipes.add(smelting("unrelated_" + index, Items.GOLD_ORE, Items.GOLD_INGOT));
        }
        RecipeHolder<SmeltingRecipe> recipe = smelting("target", Items.IRON_ORE, Items.IRON_INGOT);
        recipes.add(recipe);
        manager.replaceRecipes(recipes);
        var field = level.getClass().getDeclaredField("recipes");
        field.setAccessible(true);
        field.set(level, manager);
        IPatternDetails encoded = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
        manager.idLookups = 0;
        manager.typeScans = 0;

        for (int request = 0; request < 40; request++) {
            assertNotNull(CookingProcessingPatternAdmission.verify(encoded, level, recipe.id()));
        }

        assertEquals(40, manager.idLookups);
        assertEquals(0, manager.typeScans);
    }

    private static final class CountingRecipeManager extends RecipeManager {
        private int idLookups;
        private int typeScans;

        private CountingRecipeManager() {
            super(RegistryAccess.EMPTY);
        }

        @Override
        public Optional<RecipeHolder<?>> byKey(ResourceLocation id) {
            idLookups++;
            return super.byKey(id);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                Optional<RecipeHolder<RecipeValue>> getRecipeFor(
                        RecipeType<RecipeValue> type, Input input, Level level) {
            typeScans++;
            return super.getRecipeFor(type, input, level);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                List<RecipeHolder<RecipeValue>> getAllRecipesFor(RecipeType<RecipeValue> type) {
            typeScans++;
            return super.getAllRecipesFor(type);
        }

        @Override
        public Collection<RecipeHolder<?>> getRecipes() {
            typeScans++;
            return super.getRecipes();
        }

        @Override
        public Collection<RecipeHolder<?>> getOrderedRecipes() {
            typeScans++;
            return super.getOrderedRecipes();
        }

        @Override
        public Stream<ResourceLocation> getRecipeIds() {
            typeScans++;
            return super.getRecipeIds();
        }
    }

    private static RecipeHolder<SmeltingRecipe> smelting(String id,
            net.minecraft.world.item.Item input, net.minecraft.world.item.Item output) {
        return new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("cooking_admission_test", id),
                new SmeltingRecipe("", CookingBookCategory.MISC, Ingredient.of(input),
                        new ItemStack(output), 0, 200));
    }

    private static RecipeHolder<BlastingRecipe> blasting(String id,
            net.minecraft.world.item.Item input, net.minecraft.world.item.Item output) {
        return new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("cooking_admission_test", id),
                new BlastingRecipe("", CookingBookCategory.MISC, Ingredient.of(input),
                        new ItemStack(output), 0, 100));
    }

    private static IPatternDetails pattern(DysonWorkbenchPatternTestSupport.RecipeLevel level,
            net.minecraft.world.item.Item input, net.minecraft.world.item.Item output, long outputCount) {
        return pattern(level, List.of(new GenericStack(AEItemKey.of(input), 1)),
                List.of(new GenericStack(AEItemKey.of(output), outputCount)));
    }

    private static IPatternDetails pattern(DysonWorkbenchPatternTestSupport.RecipeLevel level,
            List<GenericStack> inputs, List<GenericStack> outputs) {
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(inputs, outputs);
        IPatternDetails details = PatternDetailsHelper.decodePattern(encoded, level);
        if (details == null) throw new AssertionError("AE2 did not decode the processing pattern");
        return details;
    }
}
