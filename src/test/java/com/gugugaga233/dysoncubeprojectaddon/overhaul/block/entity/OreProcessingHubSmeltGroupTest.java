package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingSmeltSettings;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingHubSmeltGroupTest {
    @Test
    void hubDerivesBulkInputsFromItsInventoryAndActualCookingRecipes() throws Exception {
        try (var fixture = new Fixture()) {
            assertEquals(3, fixture.hub.configureSmeltingGroup("", OreProcessingSmeltSettings.Mode.LIMITED.ordinal(), "8"));
            var settings = fixture.savedSettings();
            for (var item : List.of(Items.IRON_ORE, Items.GOLD_ORE, Items.RAW_IRON)) {
                var rule = settings.rule(BuiltInRegistries.ITEM.getKey(item));
                assertEquals(OreProcessingSmeltSettings.Mode.LIMITED, rule.mode());
                assertEquals("8", rule.limit());
            }
            assertEquals(OreProcessingSmeltSettings.Mode.OFF,
                    settings.rule(BuiltInRegistries.ITEM.getKey(Items.BEEF)).mode());
            assertEquals(OreProcessingSmeltSettings.Mode.OFF,
                    settings.rule(BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE)).mode());
            assertEquals(0, BigNumber.valueOf(64).compareTo(fixture.inventory.getItemAmount(
                    BuiltInRegistries.ITEM.getKey(Items.IRON_ORE))));
        }
    }

    @Test
    void invalidBulkCommandsCannotPartiallyApplyOrResetExistingConfiguration() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.hub.configureSmeltingGroup("", OreProcessingSmeltSettings.Mode.ALL.ordinal(), "");
            String original = fixture.savedSettings().encodeRules();
            assertEquals(0, fixture.hub.configureSmeltingGroup("", -1, ""));
            assertEquals(0, fixture.hub.configureSmeltingGroup("", 3, ""));
            assertEquals(0, fixture.hub.configureSmeltingGroup("missing:ores", 0, ""));
            assertEquals(0, fixture.hub.configureSmeltingGroup("", 2, "1.5"));
            assertEquals(original, fixture.savedSettings().encodeRules());
            assertTrue(fixture.hub.getProductInventory().itemEntries().isEmpty());
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final Field validator;
        private final Field factory;
        private final Predicate<ItemStack> originalValidator;
        private final BiFunction<ItemStack, Runnable, OreProcessingInputInventory> originalFactory;
        private final AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        private final OreProcessingHubBlockEntity hub;

        @SuppressWarnings("unchecked")
        private Fixture() throws Exception {
            validator = OreProcessingHubBlockEntity.class.getDeclaredField("processingCellValidator");
            factory = OreProcessingHubBlockEntity.class.getDeclaredField("processingCellFactory");
            validator.setAccessible(true);
            factory.setAccessible(true);
            originalValidator = (Predicate<ItemStack>) validator.get(null);
            originalFactory = (BiFunction<ItemStack, Runnable, OreProcessingInputInventory>) factory.get(null);
            RecipeLevel level = allocateLevel();
            level.recipes = new RecipeManager(RegistryAccess.EMPTY);
            level.recipes.replaceRecipes(List.of(
                    new RecipeHolder<>(ResourceLocation.parse("test:iron_smelting"),
                            new SmeltingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.IRON_ORE),
                                    new ItemStack(Items.IRON_INGOT), 0, 200)),
                    new RecipeHolder<>(ResourceLocation.parse("test:gold_smelting"),
                            new SmeltingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.GOLD_ORE),
                                    new ItemStack(Items.GOLD_INGOT), 0, 200)),
                    new RecipeHolder<>(ResourceLocation.parse("test:raw_blasting"),
                            new BlastingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.RAW_IRON),
                                    new ItemStack(Items.IRON_INGOT), 0, 100)),
                    new RecipeHolder<>(ResourceLocation.parse("test:beef_smelting"),
                            new SmeltingRecipe("", CookingBookCategory.FOOD, Ingredient.of(Items.BEEF),
                                    new ItemStack(Items.COOKED_BEEF), 0, 200))));
            for (var item : List.of(Items.IRON_ORE, Items.GOLD_ORE, Items.RAW_IRON, Items.DIAMOND_ORE, Items.BEEF)) {
                inventory.addItem(new ItemStack(item), BigNumber.valueOf(64));
            }
            hub = new OreProcessingHubBlockEntity(BlockEntityType.FURNACE,
                    BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
            CompoundTag saved = new CompoundTag();
            saved.put("processingCell", new ItemStack(Items.STONE).save(
                    RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
            hub.loadAdditional(saved, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
            hub.setLevel(level);
            OreProcessingHubBlockEntity.setProcessingCellAdapter(ignored -> true, (stack, changed) -> inventory);
        }

        private OreProcessingSmeltSettings savedSettings() {
            CompoundTag saved = new CompoundTag();
            hub.saveAdditional(saved, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
            var settings = new OreProcessingSmeltSettings();
            settings.load(saved.getCompound("smeltSettings"));
            return settings;
        }

        @Override
        public void close() throws Exception {
            validator.set(null, originalValidator);
            factory.set(null, originalFactory);
        }
    }

    private static RecipeLevel allocateLevel() throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        return (RecipeLevel) unsafe.getMethod("allocateInstance", Class.class)
                .invoke(singleton.get(null), RecipeLevel.class);
    }

    private static final class RecipeLevel extends ServerLevel {
        private RecipeManager recipes;

        private RecipeLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("fixture must not start a game world");
        }

        @Override
        public RecipeManager getRecipeManager() {
            return recipes;
        }

        @Override
        public RegistryAccess registryAccess() {
            return RegistryAccess.EMPTY;
        }

        @Override
        public void blockEntityChanged(BlockPos position) {
        }

        @Override
        public void updateNeighbourForOutputSignal(BlockPos position, Block block) {
        }
    }
}
