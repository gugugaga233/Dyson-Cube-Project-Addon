package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.ids.AEComponents;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.crafting.pattern.EncodedCraftingPattern;
import appeng.core.definitions.AEItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Isolated("Registers an isolated dedicated pattern item and exercises AE2 persistence decoders")
class DysonDedicatedPatternCodecTest {
    @BeforeAll
    static void bindPatternItems() {
        DysonWorkbenchPatternTestSupport.bindCraftingPatternItem();
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
        DysonDedicatedPatternTestSupport.bindDedicatedPatternItem();
        DysonDedicatedPatternTestSupport.bindPersistenceComponents();
        assertInstanceOf(DysonPatternItem.class, DysonDedicatedPatternTestSupport.dedicatedPatternItem());
    }

    @BeforeEach
    void clearCacheBeforeTest() {
        DysonPatternCodec.invalidateCaches();
    }

    @AfterEach
    void clearCodecCache() {
        DysonPatternCodec.invalidateCaches();
    }

    @Test
    void dedicatedItemsDecodeLocallyAndTheirAE2DefinitionsDecodeForPersistence() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var crafting = DysonDedicatedPatternTestSupport.crafting(
                "local_crafting", Items.IRON_INGOT, Items.GOLD_INGOT);
        var smelting = DysonDedicatedPatternTestSupport.smelting(
                "local_smelting", Items.IRON_ORE, Items.IRON_INGOT);
        level.add(crafting);
        level.add(smelting);

        ItemStack craftingStack = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        ItemStack processingStack = DysonPatternCodec.encodeCooking(level, smelting,
                new ItemStack(Items.IRON_ORE), DysonDedicatedPatternTestSupport.dedicatedPatternItem());

        for (ItemStack dedicated : List.of(craftingStack, processingStack)) {
            assertTrue(DysonPatternCodec.isDedicated(dedicated));
            assertFalse(PatternDetailsHelper.isEncodedPattern(dedicated));
            assertNull(PatternDetailsHelper.decodePattern(dedicated, level));
        }

        IPatternDetails localCrafting = DysonPatternCodec.decode(craftingStack, level);
        IPatternDetails localProcessing = DysonPatternCodec.decode(processingStack, level);
        assertInstanceOf(AECraftingPattern.class, localCrafting);
        assertInstanceOf(AEProcessingPattern.class, localProcessing);
        assertSame(AECraftingPattern.class, localCrafting.getClass());
        assertSame(AEProcessingPattern.class, localProcessing.getClass());

        ItemStack persistedCrafting = persistentRoundTrip(craftingStack);
        ItemStack persistedProcessing = persistentRoundTrip(processingStack);
        assertTrue(ItemStack.matches(craftingStack, persistedCrafting));
        assertTrue(ItemStack.matches(processingStack, persistedProcessing));
        assertNotNull(DysonPatternCodec.decode(persistedCrafting, level));
        assertNotNull(DysonPatternCodec.decode(persistedProcessing, level));

        assertAE2PersistenceDecode(localCrafting, level, AECraftingPattern.class);
        assertAE2PersistenceDecode(localProcessing, level, AEProcessingPattern.class);
    }

    @Test
    void encodesRealWorkbenchSmeltingAndBlastingRecipes() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var crafting = DysonDedicatedPatternTestSupport.crafting(
                "valid_crafting", Items.IRON_INGOT, Items.GOLD_INGOT);
        var smelting = DysonDedicatedPatternTestSupport.smelting(
                "valid_smelting", Items.IRON_ORE, Items.IRON_INGOT);
        var blasting = DysonDedicatedPatternTestSupport.blasting(
                "valid_blasting", Items.RAW_IRON, Items.IRON_INGOT);
        level.add(crafting);
        level.add(smelting);
        level.add(blasting);

        ItemStack workbench = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        ItemStack smelted = encodeCooking(level, smelting, Items.IRON_ORE);
        ItemStack blasted = encodeCooking(level, blasting, Items.RAW_IRON);

        assertFalse(workbench.isEmpty());
        assertFalse(smelted.isEmpty());
        assertFalse(blasted.isEmpty());
        assertInstanceOf(AECraftingPattern.class, DysonPatternCodec.decode(workbench, level));
        assertInstanceOf(AEProcessingPattern.class, DysonPatternCodec.decode(smelted, level));
        assertInstanceOf(AEProcessingPattern.class, DysonPatternCodec.decode(blasted, level));
        assertNotNull(DysonWorkbenchPatterns.describe(DysonPatternCodec.decode(workbench, level), level));
    }

    @Test
    void rejectsForgedOutputsQuantitiesMutatedComponentsAndBindings() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var crafting = DysonDedicatedPatternTestSupport.crafting(
                "authentic_crafting", Items.IRON_INGOT, Items.GOLD_INGOT);
        var smelting = DysonDedicatedPatternTestSupport.smelting(
                "authentic_smelting", Items.IRON_ORE, Items.IRON_INGOT);
        var otherRecipe = DysonDedicatedPatternTestSupport.crafting(
                "other_crafting", Items.DIAMOND, Items.EMERALD);
        level.add(crafting);
        level.add(smelting);
        level.add(otherRecipe);

        assertTrue(DysonPatternCodec.encodeCooking(level, smelting, new ItemStack(Items.DIRT),
                DysonDedicatedPatternTestSupport.dedicatedPatternItem()).isEmpty());

        ItemStack authentic = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        assertFalse(authentic.isEmpty());
        ItemStack[] dirtGrid = DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.DIRT));
        assertTrue(DysonPatternCodec.encodeCrafting(level, crafting, dirtGrid,
                false, false, DysonDedicatedPatternTestSupport.dedicatedPatternItem()).isEmpty());

        EncodedCraftingPattern original = authentic.get(AEComponents.ENCODED_CRAFTING_PATTERN);
        List<ItemStack> forgedInputs = original.inputs().stream().map(ItemStack::copy).toList();
        List<ItemStack> mutableInputs = new ArrayList<>(forgedInputs);
        mutableInputs.set(0, new ItemStack(Items.DIRT));
        authentic.set(AEComponents.ENCODED_CRAFTING_PATTERN, new EncodedCraftingPattern(
                mutableInputs, new ItemStack(Items.DIAMOND), original.recipeId(),
                original.canSubstitute(), original.canSubstituteFluids()));
        assertNull(DysonPatternCodec.decode(authentic, level));

        ItemStack forgedProcessing = processingPattern(Items.DIRT, Items.DIAMOND, 1,
                "smelting", smelting.id());
        assertNull(DysonPatternCodec.decode(forgedProcessing, level));
        assertNull(DysonPatternCodec.decode(processingPattern(Items.IRON_ORE,
                Items.IRON_INGOT, (long) Integer.MAX_VALUE + 1, "smelting", smelting.id()), level));

        ItemStack wrongKind = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        DysonDedicatedPatternTestSupport.bind(wrongKind, "blasting", crafting.id());
        assertNull(DysonPatternCodec.decode(wrongKind, level));

        ItemStack unknownKind = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        DysonDedicatedPatternTestSupport.bind(unknownKind, "creative", crafting.id());
        assertNull(DysonPatternCodec.binding(unknownKind));
        assertNull(DysonPatternCodec.decode(unknownKind, level));

        ItemStack wrongBinding = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        DysonDedicatedPatternTestSupport.bind(wrongBinding, "crafting", otherRecipe.id());
        assertNull(DysonPatternCodec.decode(wrongBinding, level));

        ItemStack missingBinding = encodeCrafting(level, crafting,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        missingBinding.remove(DataComponents.CUSTOM_DATA);
        assertNull(DysonPatternCodec.decode(missingBinding, level));
    }

    @Test
    void rejectsMissingAndReplacedRecipesAndNeverSharesCacheAcrossLevels() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var recipe = DysonDedicatedPatternTestSupport.crafting(
                "replacement", Items.IRON_INGOT, Items.GOLD_INGOT);
        level.add(recipe);
        ItemStack encoded = encodeCrafting(level, recipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        IPatternDetails originalDetails = DysonPatternCodec.decode(encoded, level);
        assertNotNull(originalDetails);

        level.remove(recipe.id());
        assertNull(DysonPatternCodec.decode(encoded, level));

        level.add(recipe);
        IPatternDetails restoredDetails = DysonPatternCodec.decode(encoded, level);
        assertNotNull(restoredDetails);
        assertSame(originalDetails, restoredDetails);
        level.add(DysonDedicatedPatternTestSupport.crafting(
                "replacement", Items.IRON_INGOT, Items.EMERALD));
        assertNull(DysonPatternCodec.decode(encoded, level));

        var firstLevel = DysonWorkbenchPatternTestSupport.level();
        var secondLevel = DysonWorkbenchPatternTestSupport.level();
        var sharedRecipe = DysonDedicatedPatternTestSupport.crafting(
                "cross_level", Items.DIAMOND, Items.EMERALD);
        firstLevel.add(sharedRecipe);
        secondLevel.add(sharedRecipe);
        ItemStack crossLevelPattern = encodeCrafting(firstLevel, sharedRecipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.DIAMOND)));
        IPatternDetails first = DysonPatternCodec.decode(crossLevelPattern, firstLevel);
        IPatternDetails second = DysonPatternCodec.decode(crossLevelPattern, secondLevel);

        assertNotNull(first);
        assertNotNull(second);
        assertNotSame(first, second);
    }

    @Test
    void keepsDurabilityAndRemainderRecipesForNormalAEFallback() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var toolRecipe = DysonDedicatedPatternTestSupport.crafting(
                "durable_tool", Items.IRON_PICKAXE, Items.GOLD_INGOT);
        var remainderRecipe = DysonWorkbenchPatternTestSupport.shaped("water_bucket_remainder",
                new ItemStack(Items.DIAMOND), Map.of('W', Ingredient.of(Items.WATER_BUCKET)), "W");
        level.add(toolRecipe);
        level.add(remainderRecipe);

        ItemStack damagedTool = new ItemStack(Items.IRON_PICKAXE);
        damagedTool.setDamageValue(17);
        ItemStack toolPattern = encodeCrafting(level, toolRecipe,
                DysonWorkbenchPatternTestSupport.grid(damagedTool));
        ItemStack remainderPattern = encodeCrafting(level, remainderRecipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.WATER_BUCKET)));

        IPatternDetails decodedTool = DysonPatternCodec.decode(toolPattern, level);
        IPatternDetails decodedRemainder = DysonPatternCodec.decode(remainderPattern, level);
        assertInstanceOf(AECraftingPattern.class, decodedTool);
        assertInstanceOf(AECraftingPattern.class, decodedRemainder);
        assertNull(DysonWorkbenchPatterns.describe(decodedTool, level));
        assertNull(DysonWorkbenchPatterns.describe(decodedRemainder, level));
        var input = CraftingInput.ofPositioned(3, 3,
                List.of(new ItemStack(Items.WATER_BUCKET), ItemStack.EMPTY, ItemStack.EMPTY,
                        ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                        ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY)).input();
        var remaining = ((AECraftingPattern) decodedRemainder).getRemainingItems(input);
        assertEquals(input.size(), remaining.size());
        assertTrue(remaining.getFirst().is(Items.BUCKET));
        assertAE2PersistenceDecode(decodedTool, level, AECraftingPattern.class);
        assertAE2PersistenceDecode(decodedRemainder, level, AECraftingPattern.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void rejectsDirtToCreativeOnlyItemsDespiteAnExistingRecipeBinding(String kind) throws Exception {
        PatternFixture fixture = fixture(kind);
        for (Item creativeOnly : List.of(Items.BARRIER, Items.COMMAND_BLOCK)) {
            ItemStack forged = fixture.stack().copy();
            if (kind.equals("crafting")) {
                AECraftingPattern.encode(forged, craftingHolder(fixture.recipe()),
                        DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.DIRT)),
                        new ItemStack(creativeOnly), false, false);
            } else {
                AEProcessingPattern.encode(forged,
                        List.of(new GenericStack(AEItemKey.of(Items.DIRT), 1)),
                        List.of(new GenericStack(AEItemKey.of(creativeOnly), 1)));
            }
            assertNull(DysonPatternCodec.decode(forged, fixture.level()), kind + "/" + creativeOnly);
        }
        assertSame(fixture.details(), DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @ParameterizedTest
    @CsvSource({"crafting, 0", "crafting, 2", "crafting, 64",
            "smelting, 0", "smelting, 2", "smelting, 64",
            "blasting, 0", "blasting, 2", "blasting, 64"})
    void rejectsChangedOutputQuantitiesEvenWhenTheItemAndRecipeAreCorrect(String kind, int count)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        ItemStack forged = fixture.stack().copy();
        replaceResult(forged, new ItemStack(Items.GOLD_INGOT), count);

        assertNull(DysonPatternCodec.decode(forged, fixture.level()));
        assertEquals(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1),
                fixture.details().getPrimaryOutput());
        assertSame(fixture.details(), DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void rejectsChangedOutputComponentsWithoutReusingTheUntamperedCacheEntry(String kind)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        ItemStack namedOutput = new ItemStack(Items.GOLD_INGOT);
        namedOutput.set(DataComponents.CUSTOM_NAME, Component.literal("Creative controller"));
        ItemStack forged = fixture.stack().copy();
        replaceResult(forged, namedOutput, 1);

        assertNull(DysonPatternCodec.decode(forged, fixture.level()));
        assertSame(fixture.details(), DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @ParameterizedTest(name = "in-place output count: {0}")
    @ValueSource(ints = {2, 64})
    void rejectsInPlaceOutputCountChangesWithoutReusingAHotCraftingCache(int count) throws Exception {
        PatternFixture fixture = fixture("crafting");
        var payload = fixture.stack().get(AEComponents.ENCODED_CRAFTING_PATTERN);
        assertNotNull(payload);
        payload.result().setCount(count);

        assertSame(payload, fixture.stack().get(AEComponents.ENCODED_CRAFTING_PATTERN));
        assertNull(DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @Test
    void rejectsInPlaceInputCountChangesWithoutReusingAHotCraftingCache() throws Exception {
        PatternFixture fixture = fixture("crafting");
        var payload = fixture.stack().get(AEComponents.ENCODED_CRAFTING_PATTERN);
        assertNotNull(payload);
        payload.inputs().getFirst().setCount(2);

        assertSame(payload, fixture.stack().get(AEComponents.ENCODED_CRAFTING_PATTERN));
        assertNull(DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @Test
    void cachedCraftingDefinitionsDoNotShareMutablePayloadStacksWithTheirSource() throws Exception {
        PatternFixture fixture = fixture("crafting");
        var payload = fixture.stack().get(AEComponents.ENCODED_CRAFTING_PATTERN);
        var cached = fixture.details().getDefinition().get(AEComponents.ENCODED_CRAFTING_PATTERN);
        assertNotNull(payload);
        assertNotNull(cached);
        payload.result().setCount(64);
        payload.inputs().getFirst().setCount(2);

        assertEquals(1, cached.result().getCount());
        assertEquals(1, cached.inputs().getFirst().getCount());
        assertEquals(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1),
                fixture.details().getPrimaryOutput());
        payload.result().setCount(1);
        payload.inputs().getFirst().setCount(1);
        assertSame(fixture.details(), DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @ParameterizedTest(name = "source and returned definition mutation: {0}")
    @ValueSource(strings = {"input", "output"})
    void cachedKeysStayIndependentOfReturnedDefinitions(String changed) throws Exception {
        PatternFixture fixture = fixture("crafting");
        var payload = fixture.stack().get(AEComponents.ENCODED_CRAFTING_PATTERN);
        var returned = fixture.details().getDefinition().get(AEComponents.ENCODED_CRAFTING_PATTERN);
        assertNotNull(payload);
        assertNotNull(returned);
        if (changed.equals("input")) {
            payload.inputs().getFirst().setCount(2);
            returned.inputs().getFirst().setCount(2);
        } else {
            payload.result().setCount(2);
            returned.result().setCount(2);
        }

        assertNull(DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void rejectsNonUnitInputDeclarationsInsteadOfNormalizingAForgery(String kind) throws Exception {
        PatternFixture fixture = fixture(kind);
        ItemStack forged = fixture.stack().copy();
        if (kind.equals("crafting")) {
            var payload = forged.get(AEComponents.ENCODED_CRAFTING_PATTERN);
            List<ItemStack> inputs = payload.inputs().stream().map(ItemStack::copy).toList();
            inputs.getFirst().setCount(2);
            forged.set(AEComponents.ENCODED_CRAFTING_PATTERN, new EncodedCraftingPattern(
                    inputs, payload.result().copy(), payload.recipeId(),
                    payload.canSubstitute(), payload.canSubstituteFluids()));
        } else {
            AEProcessingPattern.encode(forged,
                    List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 2)),
                    List.of(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1)));
        }

        assertNull(DysonPatternCodec.decode(forged, fixture.level()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void rejectsMissingPayloadsAndMixedCraftingProcessingPayloads(String kind) throws Exception {
        PatternFixture fixture = fixture(kind);
        ItemStack missing = fixture.stack().copy();
        missing.remove(AEComponents.ENCODED_CRAFTING_PATTERN);
        missing.remove(AEComponents.ENCODED_PROCESSING_PATTERN);
        assertNull(DysonPatternCodec.decode(missing, fixture.level()));

        ItemStack mixed = fixture.stack().copy();
        if (kind.equals("crafting")) {
            AEProcessingPattern.encode(mixed,
                    List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1)),
                    List.of(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1)));
        } else {
            var recipe = DysonDedicatedPatternTestSupport.crafting(
                    "unrelated_payload", Items.IRON_INGOT, Items.GOLD_INGOT);
            AECraftingPattern.encode(mixed, recipe,
                    DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)),
                    new ItemStack(Items.GOLD_INGOT), false, false);
        }
        assertNull(DysonPatternCodec.decode(mixed, fixture.level()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void rejectsWrongKindsAndMismatchedBindingsEvenWithAHotCache(String kind) throws Exception {
        PatternFixture fixture = fixture(kind);
        for (String wrongKind : List.of("crafting", "smelting", "blasting", "creative")) {
            if (wrongKind.equals(kind)) continue;
            ItemStack forged = fixture.stack().copy();
            DysonDedicatedPatternTestSupport.bind(forged, wrongKind, fixture.recipe().id());
            assertNull(DysonPatternCodec.decode(forged, fixture.level()), wrongKind);
        }
        var otherRecipe = recipe(kind, "wrong_binding_" + kind, Items.DIRT, Items.EMERALD);
        fixture.level().add(otherRecipe);
        ItemStack mismatched = fixture.stack().copy();
        DysonDedicatedPatternTestSupport.bind(mismatched, kind, otherRecipe.id());
        assertNull(DysonPatternCodec.decode(mismatched, fixture.level()));

        ItemStack unbound = fixture.stack().copy();
        unbound.remove(DataComponents.CUSTOM_DATA);
        assertNull(DysonPatternCodec.decode(unbound, fixture.level()));
        assertSame(fixture.details(), DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void rejectsRemovedRecipesEvenWhileTheirDecodedDetailsRemainStronglyReachable(String kind)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        fixture.level().remove(fixture.recipe().id());

        assertNull(DysonPatternCodec.decode(fixture.stack(), fixture.level()));
        assertEquals(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1),
                fixture.details().getPrimaryOutput());
    }

    @ParameterizedTest
    @CsvSource({"crafting, false", "crafting, true",
            "smelting, false", "smelting, true", "blasting, false", "blasting, true"})
    void rejectsSameIdRecipeReplacementThatChangesEitherInputsOrOutputs(String kind, boolean changeInput)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        var replacement = recipe(kind, fixture.recipe().id().getPath(),
                changeInput ? Items.DIRT : Items.IRON_INGOT,
                changeInput ? Items.GOLD_INGOT : Items.EMERALD);
        assertEquals(fixture.recipe().id(), replacement.id());
        fixture.level().add(replacement);

        assertNull(DysonPatternCodec.decode(fixture.stack(), fixture.level()));
        assertEquals(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1),
                fixture.details().getPrimaryOutput());
        assertTrue(encode(fixture.level(), fixture.recipe(), kind).isEmpty());
        assertFalse(encode(fixture.level(), replacement, kind,
                changeInput ? Items.DIRT : Items.IRON_INGOT).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void revalidatesAnEquivalentRecipeReplacementInsteadOfReturningTheOldCacheObject(String kind)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        var replacement = recipe(kind, fixture.recipe().id().getPath(),
                Items.IRON_INGOT, Items.GOLD_INGOT);
        fixture.level().add(replacement);

        IPatternDetails current = DysonPatternCodec.decode(fixture.stack(), fixture.level());

        assertNotNull(current);
        assertNotSame(fixture.details(), current);
        assertEquals(fixture.details().getOutputs(), current.getOutputs());
        assertSame(current, DysonPatternCodec.decode(fixture.stack(), fixture.level()));
        assertTrue(encode(fixture.level(), fixture.recipe(), kind).isEmpty());
        assertFalse(encode(fixture.level(), replacement, kind).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void neverUsesAWorldsCachedDetailsInAnotherWorldEvenWhenBothShareTheSameManager(String kind)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        var otherLevel = DysonWorkbenchPatternTestSupport.level();
        assertNull(DysonPatternCodec.decode(fixture.stack(), otherLevel));
        DysonDedicatedPatternTestSupport.replaceManager(otherLevel, fixture.level().getRecipeManager());

        IPatternDetails otherDetails = DysonPatternCodec.decode(fixture.stack(), otherLevel);

        assertNotNull(otherDetails);
        assertNotSame(fixture.details(), otherDetails);
        assertSame(otherDetails, DysonPatternCodec.decode(fixture.stack(), otherLevel));
        IPatternDetails returned = DysonPatternCodec.decode(fixture.stack(), fixture.level());
        assertNotNull(returned);
        assertNotSame(otherDetails, returned);
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void revalidatesAReplacedManagerInTheSameWorldEvenWhenItContainsTheSameRecipeInstance(String kind)
            throws Exception {
        PatternFixture fixture = fixture(kind);
        var replacement = new DysonDedicatedPatternTestSupport.CountingRecipeManager();
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        recipes.add(fixture.recipe());
        replacement.replaceRecipes(recipes);
        DysonDedicatedPatternTestSupport.replaceManager(fixture.level(), replacement);

        IPatternDetails current = DysonPatternCodec.decode(fixture.stack(), fixture.level());

        assertNotNull(current);
        assertNotSame(fixture.details(), current);
        assertEquals(2, replacement.byKeyCalls);
        assertEquals(0, replacement.enumerationCalls);
        replacement.replaceRecipes(List.of());
        assertNull(DysonPatternCodec.decode(fixture.stack(), fixture.level()));
    }

    @Test
    void boundsRecipeCacheAt1024Entries() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        Item input = Items.IRON_INGOT;
        Item output = Items.GOLD_INGOT;
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        List<RecipeHolder<CraftingRecipe>> craftingRecipes = new ArrayList<>();
        for (int index = 0; index < 1025; index++) {
            RecipeHolder<CraftingRecipe> recipe = DysonDedicatedPatternTestSupport.crafting(
                    "cache_" + index, input, output);
            recipes.add(recipe);
            craftingRecipes.add(recipe);
        }
        level.getRecipeManager().replaceRecipes(recipes);

        List<ItemStack> patterns = new ArrayList<>();
        List<IPatternDetails> retainedDetails = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> recipe : craftingRecipes.subList(0, 1024)) {
            ItemStack pattern = DysonPatternCodec.encodeCrafting(level, recipe,
                    DysonWorkbenchPatternTestSupport.grid(new ItemStack(input)), false, false,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertFalse(pattern.isEmpty());
            patterns.add(pattern);
            IPatternDetails details = DysonPatternCodec.decode(pattern, level);
            assertNotNull(details);
            retainedDetails.add(details);
            assertTrue(DysonPatternCodec.cacheSize() <= 1024);
        }
        assertEquals(1024, DysonPatternCodec.cacheSize());
        assertSame(retainedDetails.getLast(), DysonPatternCodec.decode(patterns.getLast(), level));

        ItemStack overflow = encodeCrafting(level, craftingRecipes.get(1024),
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(input)));
        assertFalse(overflow.isEmpty());
        assertEquals(1024, DysonPatternCodec.cacheSize());
        IPatternDetails firstRebuilt = DysonPatternCodec.decode(patterns.getFirst(), level);
        assertNotNull(firstRebuilt);
        assertNotSame(retainedDetails.getFirst(), firstRebuilt);
        assertEquals(1024, DysonPatternCodec.cacheSize());
        IPatternDetails redecoded = DysonPatternCodec.decode(patterns.get(1), level);
        assertNotNull(redecoded);
        assertNotSame(retainedDetails.get(1), redecoded);
        assertEquals(1024, DysonPatternCodec.cacheSize());

        DysonPatternCodec.invalidateCaches();
        assertEquals(0, DysonPatternCodec.cacheSize());
        IPatternDetails afterClear = DysonPatternCodec.decode(patterns.getFirst(), level);
        assertNotNull(afterClear);
        assertNotSame(retainedDetails.getFirst(), afterClear);
    }

    @ParameterizedTest
    @ValueSource(strings = {"crafting", "smelting", "blasting"})
    void resolvesOneRecipeByIdInA10001RecipeManagerWithoutEnumeratingIt(String kind) throws Exception {
        PatternFixture fixture = fixture(kind);

        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (int index = 0; index < 10_000; index++) {
            recipes.add(DysonDedicatedPatternTestSupport.smelting(
                    "unrelated_" + index, Items.GOLD_ORE, Items.GOLD_INGOT));
        }
        recipes.add(fixture.recipe());
        assertEquals(10_001, recipes.size());
        var manager = new DysonDedicatedPatternTestSupport.CountingRecipeManager();
        manager.replaceRecipes(recipes);
        DysonDedicatedPatternTestSupport.replaceManager(fixture.level(), manager);
        manager.byKeyCalls = 0;
        manager.enumerationCalls = 0;
        DysonPatternCodec.invalidateCaches();

        IPatternDetails decoded = DysonPatternCodec.decode(fixture.stack(), fixture.level());

        assertNotNull(decoded);
        assertSame(fixture.details().getClass(), decoded.getClass());
        assertNotSame(fixture.details(), decoded);
        assertEquals(2, manager.byKeyCalls);
        assertEquals(0, manager.enumerationCalls);

        manager.byKeyCalls = 0;
        long[] decodeSamples = new long[40];
        for (int request = 0; request < decodeSamples.length; request++) {
            long started = System.nanoTime();
            IPatternDetails repeated = DysonPatternCodec.decode(fixture.stack(), fixture.level());
            decodeSamples[request] = System.nanoTime() - started;
            assertSame(decoded, repeated);
        }
        assertEquals(40, manager.byKeyCalls);
        assertEquals(0, manager.enumerationCalls);
        java.util.Arrays.sort(decodeSamples);
        System.out.printf(java.util.Locale.ROOT,
                "Dedicated pattern %s: recipes=10001 samples=40 decode_us_p50=%.3f decode_us_p95=%.3f lookups=40 enumerations=0%n",
                kind, decodeSamples[19] / 1_000.0, decodeSamples[37] / 1_000.0);

        DysonPatternCodec.invalidateCaches();
        manager.byKeyCalls = 0;
        ItemStack encoded = encode(fixture.level(), fixture.recipe(), kind);
        assertFalse(encoded.isEmpty());
        assertEquals(3, manager.byKeyCalls);
        assertEquals(0, manager.enumerationCalls);
    }

    private static ItemStack encodeCrafting(DysonWorkbenchPatternTestSupport.RecipeLevel level,
            RecipeHolder<CraftingRecipe> recipe, ItemStack[] inputs) {
        return DysonPatternCodec.encodeCrafting(level, recipe, inputs, false, false,
                DysonDedicatedPatternTestSupport.dedicatedPatternItem());
    }

    private static ItemStack encodeCooking(DysonWorkbenchPatternTestSupport.RecipeLevel level,
            RecipeHolder<?> recipe, Item input) {
        return DysonPatternCodec.encodeCooking(level, recipe, new ItemStack(input),
                DysonDedicatedPatternTestSupport.dedicatedPatternItem());
    }

    private static PatternFixture fixture(String kind) throws ReflectiveOperationException {
        var level = DysonWorkbenchPatternTestSupport.level();
        var recipe = recipe(kind, "fixture_" + kind, Items.IRON_INGOT, Items.GOLD_INGOT);
        level.add(recipe);
        ItemStack stack = encode(level, recipe, kind);
        assertFalse(stack.isEmpty(), "The authentic " + kind + " recipe must encode");
        IPatternDetails details = DysonPatternCodec.decode(stack, level);
        assertNotNull(details);
        return new PatternFixture(level, recipe, stack, details);
    }

    private static RecipeHolder<?> recipe(String kind, String path, Item input, Item output) {
        return switch (kind) {
            case "crafting" -> DysonDedicatedPatternTestSupport.crafting(path, input, output);
            case "smelting" -> DysonDedicatedPatternTestSupport.smelting(path, input, output);
            case "blasting" -> DysonDedicatedPatternTestSupport.blasting(path, input, output);
            default -> throw new IllegalArgumentException(kind);
        };
    }

    private static ItemStack encode(DysonWorkbenchPatternTestSupport.RecipeLevel level,
            RecipeHolder<?> recipe, String kind) {
        return encode(level, recipe, kind, Items.IRON_INGOT);
    }

    private static ItemStack encode(DysonWorkbenchPatternTestSupport.RecipeLevel level,
            RecipeHolder<?> recipe, String kind, Item input) {
        return kind.equals("crafting")
                ? encodeCrafting(level, craftingHolder(recipe),
                        DysonWorkbenchPatternTestSupport.grid(new ItemStack(input)))
                : encodeCooking(level, recipe, input);
    }

    private static RecipeHolder<CraftingRecipe> craftingHolder(RecipeHolder<?> holder) {
        return new RecipeHolder<>(holder.id(), assertInstanceOf(CraftingRecipe.class, holder.value()));
    }

    private static void replaceResult(ItemStack pattern, ItemStack output, int count) {
        var crafting = pattern.get(AEComponents.ENCODED_CRAFTING_PATTERN);
        if (crafting != null) {
            pattern.set(AEComponents.ENCODED_CRAFTING_PATTERN, new EncodedCraftingPattern(
                    crafting.inputs().stream().map(ItemStack::copy).toList(),
                    output.copyWithCount(count), crafting.recipeId(),
                    crafting.canSubstitute(), crafting.canSubstituteFluids()));
        } else {
            var processing = pattern.get(AEComponents.ENCODED_PROCESSING_PATTERN);
            assertNotNull(processing);
            AEProcessingPattern.encode(pattern, processing.sparseInputs(),
                    List.of(new GenericStack(AEItemKey.of(output), count)));
        }
    }

    private static ItemStack processingPattern(Item input, Item output, long outputAmount,
            String kind, ResourceLocation recipeId) {
        ItemStack pattern = new ItemStack(DysonDedicatedPatternTestSupport.dedicatedPatternItem());
        AEProcessingPattern.encode(pattern,
                List.of(new GenericStack(AEItemKey.of(input), 1)),
                List.of(new GenericStack(AEItemKey.of(output), outputAmount)));
        DysonDedicatedPatternTestSupport.bind(pattern, kind, recipeId);
        return pattern;
    }

    private static ItemStack persistentRoundTrip(ItemStack stack) {
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        var serialized = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
        return ItemStack.CODEC.parse(ops, serialized).getOrThrow();
    }

    private static void assertAE2PersistenceDecode(IPatternDetails dedicated, Level level,
            Class<? extends IPatternDetails> expectedType) {
        ItemStack backend = persistentRoundTrip(dedicated.getDefinition().toStack());
        Item expectedItem = expectedType == AECraftingPattern.class
                ? AEItems.CRAFTING_PATTERN.asItem() : AEItems.PROCESSING_PATTERN.asItem();
        assertSame(expectedItem, backend.getItem());
        assertTrue(PatternDetailsHelper.isEncodedPattern(backend));
        IPatternDetails restored = PatternDetailsHelper.decodePattern(backend, level);
        assertNotNull(restored);
        assertSame(expectedType, restored.getClass());
        assertEquals(dedicated.getDefinition(), restored.getDefinition());
        assertEquals(dedicated.getOutputs(), restored.getOutputs());
    }

    private record PatternFixture(DysonWorkbenchPatternTestSupport.RecipeLevel level,
                                  RecipeHolder<?> recipe, ItemStack stack, IPatternDetails details) {
    }
}
