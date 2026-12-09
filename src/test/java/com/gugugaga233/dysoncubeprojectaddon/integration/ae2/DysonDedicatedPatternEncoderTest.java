package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.ids.AEComponents;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.definitions.AEItems;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.parts.encoding.EncodingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Isolated("Registers test-only encoded pattern items")
class DysonDedicatedPatternEncoderTest {
    @Test
    void encodesTheActualCraftingResultAndConsumesExactlyOneBlank() throws Exception {
        var host = fixture();
        var recipe = iron(host);
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(3));
        host.logic.getEncodedInputInv().setStack(0, new GenericStack(AEItemKey.of(Items.IRON_NUGGET), 1));

        ItemStack encoded = DysonPatternEncoder.encodeCurrent(host.level, host.logic, item());

        assertFalse(encoded.isEmpty());
        assertEquals(recipe.id(), DysonPatternCodec.binding(encoded).recipeId());
        assertEquals(Items.IRON_INGOT, DysonPatternCodec.displayOutput(encoded).getItem());
        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, encoded));
        assertEquals(2, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
        assertTrue(ItemStack.matches(encoded, host.logic.getEncodedPatternInv().getStackInSlot(0)));
        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, encoded));
        assertEquals(2, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
    }

    @Test
    void reencodesVerifiedPatternsButKeepsMalformedOrUnrelatedOutputs() throws Exception {
        var host = fixture();
        var firstRecipe = iron(host);
        var secondRecipe = DysonWorkbenchPatternTestSupport.shaped("encoder_gold",
                new ItemStack(Items.GOLD_INGOT), Map.of('I', Ingredient.of(Items.IRON_NUGGET)), "I");
        host.level.add(secondRecipe);
        var first = DysonPatternCodec.encodeCrafting(host.level, firstRecipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)), false, false, item());
        var second = DysonPatternCodec.encodeCrafting(host.level, secondRecipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)), false, false, item());
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(2));
        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, first));

        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, second));
        assertTrue(ItemStack.matches(second, host.logic.getEncodedPatternInv().getStackInSlot(0)));
        assertEquals(1, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());

        host.logic.getEncodedPatternInv().setItemDirect(0, ItemStack.EMPTY);
        ItemStack nativePattern = AEItems.CRAFTING_PATTERN.stack();
        nativePattern.applyComponents(first.getComponentsPatch());
        host.logic.getEncodedPatternInv().setItemDirect(0, nativePattern);
        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, second));
        assertTrue(ItemStack.matches(second, host.logic.getEncodedPatternInv().getStackInSlot(0)));

        var malformed = new ItemStack(item());
        host.logic.getEncodedPatternInv().setItemDirect(0, malformed);
        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, second));
        assertTrue(ItemStack.matches(malformed, host.logic.getEncodedPatternInv().getStackInSlot(0)));

        host.logic.getEncodedPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack());
        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, second));
        assertTrue(ItemStack.matches(second, host.logic.getEncodedPatternInv().getStackInSlot(0)));
        assertEquals(1, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
    }

    @Test
    void invalidDedicatedPatternInsertionMarksTheHostForSaving() throws Exception {
        var host = fixture();
        int savesBefore = host.dirtyCalls;

        host.logic.getEncodedPatternInv().setItemDirect(0, new ItemStack(item()));

        assertEquals(savesBefore + 1, host.dirtyCalls);
        assertNull(host.logic.selectedRecipe());
        assertTrue(ItemStack.matches(new ItemStack(item()), host.logic.getEncodedPatternInv().getStackInSlot(0)));
    }

    @Test
    void invalidInputDoesNotClearPreviousPatternOrConsumeBlank() throws Exception {
        var host = fixture();
        var recipe = iron(host);
        var valid = DysonPatternCodec.encodeCrafting(host.level, recipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)), false, false, item());
        host.logic.getEncodedPatternInv().setItemDirect(0, valid.copy());
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(3));
        host.logic.getEncodedInputInv().setStack(0, new GenericStack(AEItemKey.of(Items.DIRT), 1));

        var invalid = DysonPatternEncoder.encodeCurrent(host.level, host.logic, item());

        assertTrue(invalid.isEmpty());
        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, invalid));
        assertEquals(3, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
        assertTrue(ItemStack.matches(valid, host.logic.getEncodedPatternInv().getStackInSlot(0)));
    }

    @Test
    void commitRevalidatesTheRecipeAndRejectsPlainOrMalformedDedicatedItems() throws Exception {
        var host = fixture();
        var recipe = iron(host);
        var encoded = DysonPatternCodec.encodeCrafting(host.level, recipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)), false, false, item());
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(2));
        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, new ItemStack(item())));
        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, new ItemStack(Items.DIAMOND)));
        host.level.remove(recipe.id());

        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, encoded));
        assertTrue(host.logic.getEncodedPatternInv().isEmpty());
        assertEquals(2, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
    }

    @Test
    void refusesToOverwriteAnUnrelatedOutputOrCreatePatternWithoutBlank() throws Exception {
        var host = fixture();
        var recipe = iron(host);
        var encoded = DysonPatternCodec.encodeCrafting(host.level, recipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)), false, false, item());
        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, encoded));
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(2));
        host.logic.getEncodedPatternInv().setItemDirect(0, new ItemStack(Items.DIAMOND));

        assertFalse(DysonPatternEncoder.commitEncoding(host.level, host.logic, encoded));
        assertEquals(Items.DIAMOND, host.logic.getEncodedPatternInv().getStackInSlot(0).getItem());
        assertEquals(2, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
    }

    @Test
    void jeiSelectionRebuildsServerOutputAndCannotAuthorizeAnUnknownRecipe() throws Exception {
        var host = fixture();
        var recipe = iron(host);
        var inputs = Arrays.asList(DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)));

        assertTrue(DysonPatternEncoder.selectRecipe(host.level, host.logic, recipe.id(), inputs, item()));
        assertEquals(AEItemKey.of(Items.IRON_NUGGET), host.logic.getEncodedInputInv().getKey(0));
        assertEquals(AEItemKey.of(Items.IRON_INGOT), host.logic.getEncodedOutputInv().getKey(0));
        assertTrue(host.logic.getEncodedPatternInv().isEmpty());
        assertFalse(DysonPatternEncoder.selectRecipe(host.level, host.logic,
                ResourceLocation.parse("fake:creative"), inputs, item()));
        assertFalse(DysonPatternEncoder.selectRecipe(host.level, host.logic, recipe.id(),
                Arrays.asList(DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.DIRT))), item()));
        assertEquals(AEItemKey.of(Items.IRON_INGOT), host.logic.getEncodedOutputInv().getKey(0));
    }

    @Test
    void cookingSelectionCannotUseAPlayerDeclaredOutput() throws Exception {
        var host = fixture();
        var recipe = new RecipeHolder<>(ResourceLocation.parse("dyson_encoder_test:smelt"),
                new SmeltingRecipe("", CookingBookCategory.BLOCKS, Ingredient.of(Items.IRON_ORE),
                        new ItemStack(Items.IRON_INGOT), 0.0F, 200));
        host.level.add(recipe);

        assertTrue(DysonPatternEncoder.selectRecipe(host.level, host.logic, recipe.id(),
                List.of(new ItemStack(Items.IRON_ORE)), item()));
        assertEquals(EncodingMode.PROCESSING, host.logic.getMode());
        assertEquals(recipe.id(), host.logic.selectedRecipe());
        assertFalse(DysonPatternEncoder.encodeCurrent(host.level, host.logic, item()).isEmpty());
        host.logic.getEncodedOutputInv().setStack(0, new GenericStack(AEItemKey.of(Items.COMMAND_BLOCK), 1));
        assertTrue(DysonPatternEncoder.encodeCurrent(host.level, host.logic, item()).isEmpty());
        host.logic.getEncodedOutputInv().setStack(0, new GenericStack(AEItemKey.of(Items.IRON_INGOT), 2));
        assertTrue(DysonPatternEncoder.encodeCurrent(host.level, host.logic, item()).isEmpty());
    }

    @Test
    void encodedInventoriesAndRecipeSelectionSurviveNbtWithoutPhantomBinding() throws Exception {
        var host = fixture();
        var recipe = iron(host);
        var encoded = DysonPatternCodec.encodeCrafting(host.level, recipe,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET)), false, false, item());
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(5));
        host.logic.getEncodedPatternInv().setItemDirect(0, encoded.copy());
        var registry = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var saved = new CompoundTag();
        host.logic.writeToNBT(saved, registry);
        var loaded = new DysonPatternEncodingLogic(host);
        loaded.readFromNBT(saved, registry);

        assertEquals(5, loaded.getBlankPatternInv().getStackInSlot(0).getCount());
        assertTrue(ItemStack.matches(encoded, loaded.getEncodedPatternInv().getStackInSlot(0)));
        assertEquals(recipe.id(), loaded.selectedRecipe());
        assertNotNull(DysonPatternCodec.decode(loaded.getEncodedPatternInv().getStackInSlot(0), host.level));
        loaded.readFromNBT(new CompoundTag(), registry);
        assertNull(loaded.selectedRecipe());
    }

    @Test
    void unsupportedModesCannotEnableAnUnverifiedEncoder() throws Exception {
        var host = fixture();
        host.logic.setMode(EncodingMode.SMITHING_TABLE);
        assertEquals(EncodingMode.CRAFTING, host.logic.getMode());
        host.logic.setMode(EncodingMode.PROCESSING);
        host.logic.setMode(EncodingMode.STONECUTTING);
        assertEquals(EncodingMode.PROCESSING, host.logic.getMode());
    }

    @Test
    void malformedJeiMessagesAreBoundedAndNeverBecomeARecipe() throws Exception {
        var host = fixture();
        assertNull(DysonPatternRecipeSelection.decode(host.level, "{"));
        assertNull(DysonPatternRecipeSelection.decode(host.level, "{\"recipe\":\"\",\"inputs\":[]}"));
        assertNull(DysonPatternRecipeSelection.decode(host.level, "x".repeat(16_385)));
        assertNull(DysonPatternRecipeSelection.decode(host.level, "{\"recipe\":\"minecraft:iron\",\"inputs\":[]}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"smelting", "blasting"})
    void selectedCookingRecipeAvoidsTypeSearchesThroughTheRealEncoderWith10001Recipes(String kind) throws Exception {
        var host = fixture();
        RecipeHolder<?> selected = kind.equals("smelting")
                ? DysonDedicatedPatternTestSupport.smelting("selected_encoder", Items.IRON_ORE, Items.IRON_INGOT)
                : DysonDedicatedPatternTestSupport.blasting("selected_encoder", Items.IRON_ORE, Items.IRON_INGOT);
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (int index = 0; index < 10_000; index++) {
            recipes.add(index % 2 == 0
                    ? DysonDedicatedPatternTestSupport.smelting("encoder_unrelated_" + index,
                            Items.GOLD_ORE, Items.GOLD_INGOT)
                    : DysonDedicatedPatternTestSupport.blasting("encoder_unrelated_" + index,
                            Items.GOLD_ORE, Items.GOLD_INGOT));
        }
        recipes.add(selected);
        var manager = new DysonDedicatedPatternTestSupport.CountingRecipeManager();
        manager.replaceRecipes(recipes);
        DysonDedicatedPatternTestSupport.replaceManager(host.level, manager);
        assertTrue(DysonPatternEncoder.selectRecipe(host.level, host.logic, selected.id(),
                List.of(new ItemStack(Items.IRON_ORE)), item()));
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(3));
        manager.byKeyCalls = 0;
        manager.enumerationCalls = 0;
        int savesBefore = host.dirtyCalls;
        long[] samples = new long[40];

        for (int sample = 0; sample < samples.length; sample++) {
            long started = System.nanoTime();
            ItemStack encoded = DysonPatternEncoder.encodeCurrent(host.level, host.logic, item());
            samples[sample] = System.nanoTime() - started;
            assertFalse(encoded.isEmpty());
            assertEquals(selected.id(), DysonPatternCodec.binding(encoded).recipeId());
            assertTrue(DysonPatternCodec.displayOutput(encoded).is(Items.IRON_INGOT));
        }

        Arrays.sort(samples);
        System.out.printf(java.util.Locale.ROOT,
                "Dedicated encoder %s: recipes=10001 samples=40 encode_us_p50=%.3f encode_us_p95=%.3f lookups=%d enumerations=%d%n",
                kind, samples[19] / 1_000.0, samples[37] / 1_000.0,
                manager.byKeyCalls, manager.enumerationCalls);
        assertEquals(0, manager.enumerationCalls);
        assertTrue(manager.byKeyCalls <= samples.length * 8);
        assertEquals(savesBefore, host.dirtyCalls);
        assertEquals(3, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
        assertTrue(host.logic.getEncodedPatternInv().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "missing", "replaced-output", "replaced-input"})
    void cookingEncoderKeepsManualLookupAndRevalidatesStaleSelections(String selection) throws Exception {
        var host = fixture();
        var selected = DysonDedicatedPatternTestSupport.smelting("encoder_stale", Items.IRON_ORE, Items.IRON_INGOT);
        var fallback = DysonDedicatedPatternTestSupport.blasting("encoder_fallback", Items.IRON_ORE, Items.IRON_INGOT);
        host.level.add(selected);
        host.level.add(fallback);
        if (selection.equals("none")) {
            host.logic.setMode(EncodingMode.PROCESSING);
            host.logic.getEncodedInputInv().setStack(0, new GenericStack(AEItemKey.of(Items.IRON_ORE), 1));
            host.logic.getEncodedOutputInv().setStack(0, new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1));
            assertNull(host.logic.selectedRecipe());
        } else {
            assertTrue(DysonPatternEncoder.selectRecipe(host.level, host.logic, selected.id(),
                    List.of(new ItemStack(Items.IRON_ORE)), item()));
            host.level.remove(selected.id());
            if (!selection.equals("missing")) {
                var replacement = DysonDedicatedPatternTestSupport.smelting("encoder_stale",
                        selection.equals("replaced-input") ? Items.COPPER_ORE : Items.IRON_ORE,
                        selection.equals("replaced-output") ? Items.GOLD_INGOT : Items.IRON_INGOT);
                host.level.add(replacement);
            }
        }
        host.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(2));

        ItemStack encoded = DysonPatternEncoder.encodeCurrent(host.level, host.logic, item());

        assertFalse(encoded.isEmpty());
        assertEquals(selection.equals("none") ? selected.id() : fallback.id(),
                DysonPatternCodec.binding(encoded).recipeId());
        assertTrue(DysonPatternCodec.displayOutput(encoded).is(Items.IRON_INGOT));
        assertTrue(DysonPatternEncoder.commitEncoding(host.level, host.logic, encoded));
        assertEquals(1, host.logic.getBlankPatternInv().getStackInSlot(0).getCount());
        assertTrue(ItemStack.matches(encoded, host.logic.getEncodedPatternInv().getStackInSlot(0)));
    }

    private static Fixture fixture() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
        DysonDedicatedPatternTestSupport.bindPersistenceComponents();
        bind(AEItems.BLANK_PATTERN.id(), false);
        item();
        return new Fixture(level);
    }

    private static Item item() {
        return bind(ResourceLocation.parse("dyson_encoder_test:pattern"), true);
    }

    private static synchronized Item bind(ResourceLocation id, boolean dedicated) {
        var existing = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (existing != null) return existing;
        GameData.unfreezeData();
        try {
            return Registry.register(BuiltInRegistries.ITEM, id, dedicated
                    ? new DysonPatternItem(new Item.Properties()) : new Item(new Item.Properties()));
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    private static net.minecraft.world.item.crafting.RecipeHolder<net.minecraft.world.item.crafting.CraftingRecipe>
            iron(Fixture host) {
        var recipe = DysonWorkbenchPatternTestSupport.shaped("encoder_iron", new ItemStack(Items.IRON_INGOT),
                Map.of('I', Ingredient.of(Items.IRON_NUGGET)), "I");
        host.level.add(recipe);
        return recipe;
    }

    private static final class Fixture implements IPatternTerminalLogicHost {
        final DysonWorkbenchPatternTestSupport.RecipeLevel level;
        final DysonPatternEncodingLogic logic;
        int dirtyCalls;

        Fixture(DysonWorkbenchPatternTestSupport.RecipeLevel level) {
            this.level = level;
            logic = new DysonPatternEncodingLogic(this);
        }

        @Override
        public DysonPatternEncodingLogic getLogic() { return logic; }

        @Override
        public Level getLevel() { return level; }

        @Override
        public void markForSave() { dirtyCalls++; }
    }
}
