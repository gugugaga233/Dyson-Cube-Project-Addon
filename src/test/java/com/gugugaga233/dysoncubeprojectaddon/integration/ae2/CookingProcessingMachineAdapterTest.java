package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.LaserEnergyInputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingSmeltSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingParallelQuota;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses real hub configuration, ownership and AE2 encoded processing items")
class CookingProcessingMachineAdapterTest {
    private static final UUID OWNER = UUID.fromString("9d7e1947-43dd-4fac-868f-c65ce4fd5724");
    private static final BlockPos MACHINE_POS = new BlockPos(0, 64, 0);
    private static final BlockPos SOURCE_POS = MACHINE_POS.east();
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ore");
    private ILoadedConfig originalConfig;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(CookingProcessingMachineAdapterTest.class);
        DysonCpuSessionTestSupport.bindMissingContentItem();
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
    }

    @BeforeEach
    void installMemoryConfiguration() throws ReflectiveOperationException {
        originalConfig = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig").get(DCPConfig.SPEC);
        CommentedConfig config = CommentedConfig.inMemory();
        DCPConfig.SPEC.correct(config);
        Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                .getDeclaredConstructor(CommentedConfig.class, Path.class,
                        Class.forName("net.neoforged.fml.config.ModConfig"));
        constructor.setAccessible(true);
        DCPConfig.SPEC.acceptConfig((ILoadedConfig) constructor.newInstance(config, null, null));
    }

    @AfterEach
    void restoreConfiguration() {
        DCPConfig.SPEC.acceptConfig(originalConfig);
    }

    @Test
    void quotesTheActualHubWithoutDebitingAnythingOrChangingItsSavedState() throws Exception {
        var fixture = new Fixture();
        CompoundTag beforeMachine = fixture.machine.saveWithoutMetadata(registries());
        CompoundTag beforeSource = fixture.source.saveWithoutMetadata(registries());

        var quote = fixture.quote(1);

        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertTrue(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertEquals(CraftingQuantity.of(12_000), quote.energyRequiredFe());
        assertEquals(CraftingQuantity.one(), quote.inputAmount());
        assertEquals(CraftingQuantity.one(), quote.outputAmount());
        assertEquals(0.7F, quote.recipe().experiencePerOperation());
        assertEquals(200, quote.recipe().cookingTime());
        assertEquals(beforeMachine, fixture.machine.saveWithoutMetadata(registries()));
        assertEquals(beforeSource, fixture.source.saveWithoutMetadata(registries()));
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"processor", "source", "ownerless-source"})
    void previewsNeverClaimUnregisteredOrLegacyOwnerlessMachines(String unregistered) throws Exception {
        var fixture = new Fixture();
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(fixture.level);
        assertNotNull(ownership);
        if (unregistered.equals("processor")) {
            fixture.machine.releaseOwnership();
        } else {
            fixture.source.releaseOwnership();
            if (unregistered.equals("ownerless-source")) {
                field(CosmicMiningHubBlockEntity.class, "ownerUuid").set(fixture.source, null);
            }
        }
        ownership.setDirty(false);
        CompoundTag beforeOwnership = ownership.save(new CompoundTag(), registries());
        CompoundTag beforeMachine = fixture.machine.saveWithoutMetadata(registries());
        CompoundTag beforeSource = fixture.source.saveWithoutMetadata(registries());

        assertNull(fixture.quote(1));

        assertEquals(beforeOwnership, ownership.save(new CompoundTag(), registries()));
        assertFalse(ownership.isDirty());
        assertEquals(beforeMachine, fixture.machine.saveWithoutMetadata(registries()));
        assertEquals(beforeSource, fixture.source.saveWithoutMetadata(registries()));
    }

    @Test
    void previewsReadResolvedEnergyWithoutPersistingANewSphereSelection() throws Exception {
        var fixture = new Fixture();
        fixture.energy(0);
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(fixture.level);
        assertNotNull(data);
        DysonSphereStructure sphere = new DysonSphereStructure();
        field(DysonSphereStructure.class, "storedEnergy").set(sphere, BigNumber.valueOf(24_000));
        data.getSpheres().put(OWNER.toString(), sphere);
        CompoundTag beforeSource = fixture.source.saveWithoutMetadata(registries());
        data.setDirty(false);

        var quote = fixture.quote(1);

        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertEquals(beforeSource, fixture.source.saveWithoutMetadata(registries()));
        assertEquals(0, BigNumber.valueOf(24_000).compareTo(sphere.getStoredEnergy()));
        assertFalse(data.isDirty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ownership", "sphere-data"})
    void previewsDoNotCreateMissingSavedData(String missing) throws Exception {
        var fixture = new Fixture();
        if (missing.equals("ownership")) {
            fixture.level.storage.values.clear();
        }
        Set<String> before = Set.copyOf(fixture.level.storage.values.keySet());

        var quote = fixture.quote(1);

        assertEquals(missing.equals("ownership"), quote == null);
        if (quote != null) assertTrue(quote.isReady());
        assertEquals(before, fixture.level.storage.values.keySet());
    }

    @Test
    void previewsRejectAmbiguousOwnerlessSourcesWithoutClaimingThem() throws Exception {
        var fixture = new Fixture();
        var other = blockEntity(CosmicMiningHubBlockEntity.class, MACHINE_POS.west());
        fixture.level.place(other);
        CompoundTag before = other.saveWithoutMetadata(registries());

        assertNull(fixture.quote(1));

        assertEquals(before, other.saveWithoutMetadata(registries()));
        assertNull(other.ownerUuid());
    }

    @ParameterizedTest
    @ValueSource(ints = {510, 511, 512})
    void incompleteSourceScansCannotAuthorizeAPartialTopology(int portCount) throws Exception {
        var fixture = new Fixture();
        for (int index = 1; index <= portCount; index++) {
            MiningItemOutputPortBlockEntity port = allocate(MiningItemOutputPortBlockEntity.class);
            field(BlockEntity.class, "worldPosition").set(port, MACHINE_POS.west(index));
            field(BlockEntity.class, "blockState").set(port, Blocks.IRON_BLOCK.defaultBlockState());
            Class<?> cacheType = Class.forName(
                    "com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningHubLookupCache");
            Constructor<?> cacheConstructor = cacheType.getDeclaredConstructor();
            cacheConstructor.setAccessible(true);
            field(MiningItemOutputPortBlockEntity.class, "hubCache")
                    .set(port, cacheConstructor.newInstance());
            fixture.level.place(port);
        }
        CompoundTag beforeSource = fixture.source.saveWithoutMetadata(registries());
        CompoundTag beforeMachine = fixture.machine.saveWithoutMetadata(registries());

        var quote = fixture.quote(1);

        if (portCount <= 511) assertNotNull(quote);
        else assertNull(quote);
        assertEquals(beforeSource, fixture.source.saveWithoutMetadata(registries()));
        assertEquals(beforeMachine, fixture.machine.saveWithoutMetadata(registries()));

        fixture.machine.tick();
        if (portCount <= 511) {
            assertEquals(CraftingQuantity.of(2), CraftingQuantity.from(fixture.source
                    .getAbsoluteMiningInventory().getItemAmount(IRON)));
            assertEquals(CraftingQuantity.one(), CraftingQuantity.from(fixture.machine.getProductInventory()
                    .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"))));
        } else {
            assertEquals(CraftingQuantity.of(3), CraftingQuantity.from(fixture.source
                    .getAbsoluteMiningInventory().getItemAmount(IRON)));
            assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
        }
    }

    @Test
    void anEqualBalanceInADifferentSphereInvalidatesTheOldQuote() throws Exception {
        var fixture = new Fixture();
        fixture.energy(0);
        var data = DysonSphereProgressSavedData.get(fixture.level);
        assertNotNull(data);
        for (String name : List.of("first", "second")) {
            var sphere = new DysonSphereStructure();
            field(DysonSphereStructure.class, "storedEnergy").set(sphere, BigNumber.valueOf(24_000));
            data.getSpheres().put(name, sphere);
        }
        fixture.source.setEnergySource("first");
        var quote = fixture.quote(1);
        assertNotNull(quote);
        assertTrue(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));

        fixture.source.setEnergySource("second");

        assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertTrue(fixture.quote(1).isReady());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cellQuotesUseOnlyTheSelectedRealCellAndDoNotSaveItsContents(boolean bulk) throws Exception {
        var fixture = new Fixture();
        ItemStack stack = new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                : AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
        var inventory = new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.ITEM, bulk);
        inventory.insertExact(IRON, BigNumber.valueOf(2), false);
        var slot = field(OreProcessingHubBlockEntity.class, "processingCell").get(fixture.machine);
        field(slot.getClass(), "stack").set(slot, stack);
        var oldValidator = field(OreProcessingHubBlockEntity.class, "processingCellValidator")
                .get(null);
        var oldFactory = field(OreProcessingHubBlockEntity.class, "processingCellFactory").get(null);
        try {
            OreProcessingHubBlockEntity.setProcessingCellAdapter(
                    DysonOreProcessingCellInput::supports, DysonOreProcessingCellInput::create);
            fixture.stock(0);
            CompoundTag beforeCell = stack.get(DCPAttachments.DYSON_AE_CELL_CONTENTS.get()).copy();
            CompoundTag beforeMachine = fixture.machine.saveWithoutMetadata(registries());
            fixture.level.changedNotifications = 0;

            var quote = fixture.quote(1);

            assertNotNull(quote);
            assertTrue(quote.isReady());
            assertTrue(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
            assertEquals(beforeMachine, fixture.machine.saveWithoutMetadata(registries()));
            assertEquals(beforeCell, stack.get(DCPAttachments.DYSON_AE_CELL_CONTENTS.get()));
            assertEquals(0, fixture.level.changedNotifications);
            assertEquals(0, fixture.source.getAbsoluteMiningInventory().getItemAmount(IRON).signum());
            inventory.insertExact(IRON, BigNumber.valueOf(1), false);
            assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        } finally {
            field(OreProcessingHubBlockEntity.class, "processingCellValidator").set(null, oldValidator);
            field(OreProcessingHubBlockEntity.class, "processingCellFactory").set(null, oldFactory);
        }
    }

    @Test
    void quotesReadOnlyLoadedNeighborEnergyAndRecheckPortChanges() throws Exception {
        var fixture = new Fixture();
        fixture.energy(0);
        var port = allocate(LaserEnergyInputPortBlockEntity.class);
        field(BlockEntity.class, "worldPosition").set(port, SOURCE_POS.east());
        field(BlockEntity.class, "blockState").set(port, Blocks.FURNACE.defaultBlockState());
        field(LaserEnergyInputPortBlockEntity.class, "energy").set(port, BigNumber.valueOf(24_000));
        fixture.level.place(port);
        var quote = fixture.quote(1);
        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertEquals(0, BigNumber.valueOf(24_000).compareTo(port.getStoredEnergy()));

        fixture.level.unloaded.add(port.getBlockPos());

        assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertEquals(CraftingQuantity.of(12_000), fixture.quote(1).missingEnergyFe());
    }

    @Test
    void actualTickAndQuoteUseTheSameBatchRoundingAndUpgradedOutput() throws Exception {
        var fixture = new Fixture();
        fixture.upgrades(1, 1, 1);
        fixture.stock(10_000);
        fixture.energy(2);
        var quote = fixture.quote(10_000);

        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertEquals(CraftingQuantity.of(2), quote.energyRequiredFe());
        assertEquals(CraftingQuantity.of(1_000_000_000_000L), quote.outputAmount());
        fixture.machine.tick();

        assertEquals(0, fixture.source.getAbsoluteMiningInventory().getItemAmount(IRON).signum());
        assertEquals(0, fixture.source.getAvailableOreProcessingEnergy().signum());
        assertEquals(quote.outputAmount(), CraftingQuantity.from(fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"))));
        assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
    }

    @Test
    void actualTickProcessesTheAffordablePartialBatchWhenEnergyContainsAFraction() throws Exception {
        var fixture = new Fixture();
        fixture.upgrades(1, 0, 1);
        fixture.stock(12_500);
        fixture.energy(BigNumber.fromBigDecimal(new java.math.BigDecimal("1.5")));
        var affordable = fixture.quote(8_333);
        var unaffordable = fixture.quote(12_500);

        assertNotNull(affordable);
        assertNotNull(unaffordable);
        assertTrue(affordable.isReady());
        assertFalse(unaffordable.isReady());
        assertEquals(CraftingQuantity.one(), affordable.energyRequiredFe());
        fixture.machine.tick();

        assertEquals(CraftingQuantity.of(4_167), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON)));
        assertEquals(CraftingQuantity.of(8_333), CraftingQuantity.from(fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"))));
        assertEquals(0, BigNumber.fromBigDecimal(new java.math.BigDecimal("0.5"))
                .compareTo(fixture.source.getAvailableOreProcessingEnergy()));
        fixture.machine.tick();
        assertEquals(CraftingQuantity.of(8_333), CraftingQuantity.from(fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"))));
    }

    @Test
    void quoteAndActualTickKeepTheMinimumFeeAtExtremelyHighEnergyUpgrades() throws Exception {
        var fixture = new Fixture();
        fixture.upgrades(0, 0, (long) Integer.MAX_VALUE + 1);
        fixture.energy(BigNumber.fromBigDecimal(new java.math.BigDecimal("0.5")));
        var unfunded = fixture.quote(1);

        assertNotNull(unfunded);
        assertEquals(CraftingQuantity.one(), unfunded.energyRequiredFe());
        assertFalse(unfunded.isReady());
        fixture.machine.tick();
        assertEquals(CraftingQuantity.of(3), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON)));
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());

        fixture.energy(1);
        assertTrue(fixture.quote(1).isReady());
        fixture.machine.tick();
        assertEquals(CraftingQuantity.of(2), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON)));
        assertEquals(0, fixture.source.getAvailableOreProcessingEnergy().signum());
        assertEquals(CraftingQuantity.one(), CraftingQuantity.from(fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"input", "energy", "quota", "parallel"})
    void reportsInputEnergyQuotaAndParallelLimitsSeparately(String limit) throws Exception {
        var fixture = new Fixture();
        fixture.upgrades(1, 0, 0);
        fixture.stock(2);
        fixture.energy(24_000);
        switch (limit) {
            case "input" -> fixture.stock(1);
            case "energy" -> fixture.energy(23_999);
            case "quota" -> fixture.machine.configureSmelting(IRON.toString(),
                    OreProcessingSmeltSettings.Mode.LIMITED.ordinal(), "1");
            case "parallel" -> fixture.upgrades(0, 0, 0);
            default -> throw new AssertionError(limit);
        }

        var quote = fixture.quote(2);

        assertNotNull(quote);
        assertFalse(quote.isReady());
        assertEquals(limit.equals("input"), !quote.missingInput().isZero());
        assertEquals(limit.equals("energy"), !quote.missingEnergyFe().isZero());
        assertEquals(limit.equals("quota"), quote.quotaExceeded());
        assertEquals(limit.equals("parallel"), quote.parallelExceeded());
        assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
    }

    @Test
    void keepsFreeProcessingBoundedByItsActualParallelAndSmeltingRules() throws Exception {
        var fixture = new Fixture();
        DCPConfig.ORE_PROCESSING_COST.set(0L);
        fixture.energy(0);

        assertTrue(fixture.quote(1).isReady());
        assertEquals(CraftingQuantity.zero(), fixture.quote(1).energyRequiredFe());
        assertTrue(fixture.quote(2).parallelExceeded());
        fixture.machine.configureSmelting(IRON.toString(), OreProcessingSmeltSettings.Mode.OFF.ordinal(), "");
        assertTrue(fixture.quote(1).quotaExceeded());
    }

    @Test
    void doesNotLetThePatternChooseBlastingOverTheHubsSmeltingPriority() throws Exception {
        var fixture = new Fixture();
        RecipeHolder<BlastingRecipe> blasting = new RecipeHolder<>(ResourceLocation.parse("test:blast"),
                new BlastingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.IRON_ORE),
                        new ItemStack(Items.GOLD_INGOT), 0.5F, 100));
        fixture.level.recipes.replaceRecipes(List.of(fixture.recipe, blasting));
        var wrong = pattern(fixture.level, Items.IRON_ORE, Items.GOLD_INGOT, 1);

        assertNull(CookingProcessingMachineAdapter.quote(fixture.machine, fixture.player, wrong,
                CraftingQuantity.one()));
        assertEquals(fixture.recipe.id(), fixture.quote(1).recipe().recipeId());
    }

    @Test
    void selectsBlastingOnlyWhenNoNonemptySmeltingResultExists() throws Exception {
        var fixture = new Fixture();
        RecipeHolder<BlastingRecipe> blasting = new RecipeHolder<>(ResourceLocation.parse("test:blast"),
                new BlastingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.IRON_ORE),
                        new ItemStack(Items.IRON_INGOT, 2), 0.5F, 100));
        fixture.level.recipes.replaceRecipes(List.of(blasting));
        fixture.pattern = pattern(fixture.level, Items.IRON_ORE, Items.IRON_INGOT, 2);
        OreProcessingHubBlockEntity.invalidateRecipeCaches();

        var quote = fixture.quote(1);

        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertEquals(CookingProcessingPatternAdmission.RecipeKind.BLASTING, quote.recipe().kind());
        assertEquals(CraftingQuantity.of(2), quote.outputAmount());
        assertEquals(0.5F, quote.recipe().experiencePerOperation());
        assertEquals(100, quote.recipe().cookingTime());
    }

    @ParameterizedTest
    @ValueSource(strings = {"same-output", "different-output"})
    void unboundProcessingPatternsKeepTheAutomaticSmeltingPriority(String alternative) throws Exception {
        var fixture = new Fixture();
        var blasting = new RecipeHolder<>(ResourceLocation.parse("test:coexisting_blast"),
                new BlastingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.IRON_ORE),
                        new ItemStack(alternative.equals("same-output") ? Items.IRON_INGOT : Items.GOLD_INGOT),
                        0.5F, 100));
        fixture.level.recipes.replaceRecipes(List.of(fixture.recipe, blasting));
        OreProcessingHubBlockEntity.invalidateRecipeCaches();
        var source = fixture.source.saveWithoutMetadata(registries()).copy();
        var machine = fixture.machine.saveWithoutMetadata(registries()).copy();

        var quote = fixture.quote(1);

        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertEquals(fixture.recipe.id(), quote.recipe().recipeId());
        assertEquals(CookingProcessingPatternAdmission.RecipeKind.SMELTING, quote.recipe().kind());
        assertTrue(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertEquals(source, fixture.source.saveWithoutMetadata(registries()));
        assertEquals(machine, fixture.machine.saveWithoutMetadata(registries()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "crafting", "wrong-input"})
    void anExplicitInvalidRecipeCannotFallBackToTheAutomaticSelection(String invalid) throws Exception {
        var fixture = new Fixture();
        RecipeHolder<?> alternative = invalid.equals("crafting")
                ? DysonDedicatedPatternTestSupport.crafting("not_cooking", Items.IRON_ORE, Items.IRON_INGOT)
                : DysonDedicatedPatternTestSupport.smelting("other_input", Items.GOLD_ORE, Items.IRON_INGOT);
        fixture.level.recipes.replaceRecipes(List.of(fixture.recipe, alternative));
        OreProcessingHubBlockEntity.invalidateRecipeCaches();
        ResourceLocation selected = invalid.equals("missing")
                ? ResourceLocation.parse("test:missing_cooking_recipe") : alternative.id();
        var source = fixture.source.saveWithoutMetadata(registries()).copy();
        var machine = fixture.machine.saveWithoutMetadata(registries()).copy();

        assertNull(fixture.machine.previewCookingBatch(fixture.player, Items.IRON_ORE, selected));
        assertNull(fixture.machine.reserveCookingParallel(fixture.player, Items.IRON_ORE, selected,
                BigNumber.valueOf(1)));
        assertFalse(fixture.machine.reserveCookingParallel(fixture.machine.cookingParallelAccountId(),
                UUID.randomUUID(), fixture.player, Items.IRON_ORE, selected, BigNumber.valueOf(1)));
        assertEquals(fixture.recipe.id(), fixture.quote(1).recipe().recipeId());
        assertEquals(source, fixture.source.saveWithoutMetadata(registries()));
        assertEquals(machine, fixture.machine.saveWithoutMetadata(registries()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"diamond", "barrier", "command_block"})
    void realMachineDoesNotAuthorizeForgedPatternOutputs(String output) throws Exception {
        var fixture = new Fixture();
        CompoundTag before = fixture.source.saveWithoutMetadata(registries());
        var forged = pattern(fixture.level, Items.IRON_ORE,
                BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(output)), 64);

        assertNull(CookingProcessingMachineAdapter.quote(fixture.machine, fixture.player, forged,
                CraftingQuantity.one()));
        assertEquals(before, fixture.source.saveWithoutMetadata(registries()));
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"stock", "energy", "quota", "upgrade", "source", "removed",
            "unloaded", "owner", "disabled", "machine-replaced", "recipe-removed", "recipe-replaced"})
    void invalidatesReadyQuotesWhenTheirRealConditionsChange(String change) throws Exception {
        var fixture = new Fixture();
        var quote = fixture.quote(1);
        assertNotNull(quote);
        assertTrue(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));

        switch (change) {
            case "stock" -> fixture.stock(2);
            case "energy" -> fixture.energy(24_001);
            case "quota" -> fixture.machine.configureSmelting(IRON.toString(),
                    OreProcessingSmeltSettings.Mode.OFF.ordinal(), "");
            case "upgrade" -> fixture.upgrades(1, 0, 0);
            case "source" -> fixture.level.entities.remove(SOURCE_POS);
            case "removed" -> fixture.machine.setRemoved();
            case "unloaded" -> fixture.level.unloaded.add(MACHINE_POS);
            case "owner" -> field(OreProcessingHubBlockEntity.class, "ownerUuid")
                    .set(fixture.machine, UUID.randomUUID());
            case "disabled" -> DCPConfig.ORE_PROCESSING_ENABLED.set(false);
            case "machine-replaced" -> fixture.level.entities.remove(MACHINE_POS);
            case "recipe-removed" -> fixture.level.recipes.replaceRecipes(List.of());
            case "recipe-replaced" -> fixture.level.recipes.replaceRecipes(List.of(
                    new RecipeHolder<>(fixture.recipe.id(), smelting(Items.IRON_ORE, Items.IRON_INGOT))));
            default -> throw new AssertionError(change);
        }

        assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertFalse(quote.isReadyAndCurrent(null, fixture.player, fixture.pattern));
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
    }

    @Test
    void rejectsUnloadedEnergySourcesAndDifferentPlayerWorlds() throws Exception {
        var fixture = new Fixture();
        fixture.level.unloaded.add(SOURCE_POS);
        assertNull(fixture.quote(1));
        fixture.level.unloaded.clear();
        var setLevel = Entity.class.getDeclaredMethod("setLevel", Level.class);
        setLevel.setAccessible(true);
        setLevel.invoke(fixture.player, allocate(MemoryLevel.class));

        assertNull(fixture.quote(1));
    }

    @Test
    void quotesLayeredFluxCountsAndCostsWithoutAFullCountConversion() throws Exception {
        var fixture = new Fixture();
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        field(OreProcessingHubBlockEntity.class, "parallelUpgradeLevel")
                .set(fixture.machine, new BigInteger("12500000000"));
        fixture.stock(huge);
        fixture.energy(huge.deepCopy().multiplySmallInteger(12_000));

        var quote = CookingProcessingMachineAdapter.quote(fixture.machine, fixture.player,
                fixture.pattern, CraftingQuantity.from(huge));

        assertNotNull(quote);
        assertTrue(quote.isReady());
        assertEquals(CraftingQuantity.from(huge), quote.inputAmount());
        assertEquals(CraftingQuantity.from(huge), quote.outputAmount());
        assertEquals(CraftingQuantity.from(huge.deepCopy().multiplySmallInteger(12_000)),
                quote.energyRequiredFe());
        assertTrue(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertEquals(0, huge.compareTo(fixture.source.getAbsoluteMiningInventory().getItemAmount(IRON)));
    }

    @Test
    void cachesTheMachineSelectionPerInputAndReloadThenRechecksById() throws Exception {
        var fixture = new Fixture();
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (int index = 0; index < 10_000; index++) {
            recipes.add(new RecipeHolder<>(ResourceLocation.parse("test:unrelated_" + index),
                    smelting(Items.GOLD_ORE, Items.GOLD_INGOT)));
        }
        recipes.add(fixture.recipe);
        fixture.level.recipes.replaceRecipes(recipes);
        OreProcessingHubBlockEntity.invalidateRecipeCaches();
        fixture.level.recipes.typeLookups = 0;
        fixture.level.recipes.idLookups = 0;

        for (int request = 0; request < 40; request++) assertNotNull(fixture.quote(1));

        assertEquals(1, fixture.level.recipes.typeLookups);
        assertEquals(80, fixture.level.recipes.idLookups);
        OreProcessingHubBlockEntity.invalidateRecipeCaches();
        assertNotNull(fixture.quote(1));
        assertEquals(2, fixture.level.recipes.typeLookups);
        assertEquals(82, fixture.level.recipes.idLookups);
    }

    @Test
    void defensiveSnapshotCopiesCannotChangeMachineBalancesOrItsNextQuote() throws Exception {
        var fixture = new Fixture();
        var state = fixture.machine.previewCookingBatch(fixture.player, Items.IRON_ORE);
        assertNotNull(state);
        state.available().subtract(BigNumber.valueOf(1));
        state.permitted().subtract(BigNumber.valueOf(1));
        state.energy().subtract(BigNumber.valueOf(12_000));
        state.output().setCount(64);

        assertTrue(state.matches(fixture.machine.previewCookingBatch(fixture.player, Items.IRON_ORE)));
        assertEquals(CraftingQuantity.one(), fixture.quote(1).outputAmount());
        assertEquals(CraftingQuantity.of(12_000), fixture.quote(1).energyRequiredFe());
    }

    @Test
    void independentReservationBlocksAutomaticProcessingAndStaleQuotesUntilRefunded() throws Exception {
        var fixture = new Fixture();
        var quote = fixture.quote(1);
        assertNotNull(quote);
        UUID account = fixture.machine.cookingParallelAccountId();
        UUID reservation = quote.reserveParallel(fixture.machine, fixture.player, fixture.pattern);
        assertNotNull(reservation);
        assertFalse(quote.isReadyAndCurrent(fixture.machine, fixture.player, fixture.pattern));
        assertTrue(fixture.quote(1).parallelExceeded());
        fixture.machine.tick();
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
        assertEquals(CraftingQuantity.of(3), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON)));
        assertTrue(fixture.machine.refundCookingParallel(account, reservation));
        assertTrue(fixture.machine.refundCookingParallel(account, reservation));
        assertFalse(fixture.machine.completeCookingParallel(account, reservation));
        assertTrue(fixture.quote(1).isReady());
        fixture.machine.tick();
        assertEquals(CraftingQuantity.one(), CraftingQuantity.from(fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"))));
        assertTrue(fixture.quote(1).parallelExceeded());
    }

    @Test
    void automaticUsagePreventsAnotherOrderUntilTheWorldTickReallyAdvances() throws Exception {
        var fixture = new Fixture();
        fixture.machine.tick();
        assertTrue(fixture.quote(1).parallelExceeded());
        assertNull(fixture.quote(1).reserveParallel(fixture.machine, fixture.player, fixture.pattern));
        fixture.machine.tick();
        assertEquals(CraftingQuantity.of(2), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON)));
        fixture.level.gameTime++;
        var quote = fixture.quote(1);
        assertTrue(quote.isReady());
        UUID account = fixture.machine.cookingParallelAccountId();
        UUID reservation = quote.reserveParallel(fixture.machine, fixture.player, fixture.pattern);
        assertNotNull(reservation);
        assertTrue(fixture.machine.completeCookingParallel(account, reservation));
        assertTrue(fixture.machine.completeCookingParallel(account, reservation));
        assertFalse(fixture.machine.refundCookingParallel(account, reservation));
        assertTrue(fixture.quote(1).parallelExceeded());
        fixture.level.gameTime++;
        assertTrue(fixture.quote(1).isReady());
    }

    @Test
    void pendingReservationsSurviveReloadAndStillOccupyFutureTickCapacity() throws Exception {
        var fixture = new Fixture();
        UUID account = fixture.machine.cookingParallelAccountId();
        UUID reservation = fixture.quote(1).reserveParallel(fixture.machine, fixture.player, fixture.pattern);
        assertNotNull(reservation);
        CompoundTag saved = fixture.machine.saveWithoutMetadata(registries());
        var restored = blockEntity(OreProcessingHubBlockEntity.class, MACHINE_POS);
        restored.loadWithComponents(saved, registries());
        fixture.level.place(restored);
        fixture.level.gameTime += 40;
        assertEquals(account, restored.cookingParallelAccountId());
        assertFalse(fixture.machine.refundCookingParallel(account, reservation));
        var quote = CookingProcessingMachineAdapter.quote(restored, fixture.player,
                fixture.pattern, CraftingQuantity.one());
        assertNotNull(quote);
        assertTrue(quote.parallelExceeded());
        restored.tick();
        assertTrue(restored.getProductInventory().itemEntries().isEmpty());
        assertTrue(restored.completeCookingParallel(account, reservation));
        assertTrue(CookingProcessingMachineAdapter.quote(restored, fixture.player,
                fixture.pattern, CraftingQuantity.one()).parallelExceeded());
        fixture.level.gameTime++;
        assertTrue(CookingProcessingMachineAdapter.quote(restored, fixture.player,
                fixture.pattern, CraftingQuantity.one()).isReady());
    }

    @Test
    void sameTickReloadAndUpgradeChangesDoNotResetUsedParallelism() throws Exception {
        var fixture = new Fixture();
        DCPConfig.ORE_PROCESSING_COST.set(0L);
        fixture.machine.tick();
        CompoundTag saved = fixture.machine.saveWithoutMetadata(registries());
        fixture.machine.loadWithComponents(saved, registries());
        assertTrue(fixture.quote(1).parallelExceeded());
        fixture.upgrades(1, 0, 0);
        var state = fixture.machine.previewCookingBatch(fixture.player, Items.IRON_ORE);
        assertNotNull(state);
        assertEquals(CraftingQuantity.of(99_999_999), CraftingQuantity.from(state.parallelAvailable()));
        fixture.upgrades(0, 0, 0);
        assertTrue(fixture.quote(1).parallelExceeded());
        fixture.level.gameTime++;
        assertTrue(fixture.quote(1).isReady());
    }

    @ParameterizedTest
    @ValueSource(strings = {"account", "removed", "unloaded", "replaced"})
    void settlementsCannotAffectAnotherOrNoLongerLoadedMachine(String change) throws Exception {
        var fixture = new Fixture();
        UUID account = fixture.machine.cookingParallelAccountId();
        UUID reservation = fixture.quote(1).reserveParallel(fixture.machine, fixture.player, fixture.pattern);
        assertNotNull(reservation);
        switch (change) {
            case "account" -> account = UUID.randomUUID();
            case "removed" -> fixture.machine.setRemoved();
            case "unloaded" -> fixture.level.unloaded.add(MACHINE_POS);
            case "replaced" -> fixture.level.place(blockEntity(OreProcessingHubBlockEntity.class, MACHINE_POS));
            default -> throw new AssertionError(change);
        }
        assertFalse(fixture.machine.completeCookingParallel(account, reservation));
        assertFalse(fixture.machine.refundCookingParallel(account, reservation));
        assertEquals(CraftingQuantity.of(3), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON)));
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
    }

    @Test
    void anUnreadableQuotaSurvivesSavingAndCannotAuthorizeEitherProcessingPath() throws Exception {
        var fixture = new Fixture();
        CompoundTag saved = fixture.machine.saveWithoutMetadata(registries());
        saved.put(OreProcessingParallelQuota.NBT_KEY, StringTag.valueOf("bad quota"));
        fixture.machine.loadWithComponents(saved, registries());
        assertNull(fixture.machine.cookingParallelAccountId());
        assertTrue(fixture.quote(1).parallelExceeded());
        assertNull(fixture.quote(1).reserveParallel(fixture.machine, fixture.player, fixture.pattern));
        fixture.machine.tick();
        assertTrue(fixture.machine.getProductInventory().itemEntries().isEmpty());
        assertEquals(saved.get(OreProcessingParallelQuota.NBT_KEY), fixture.machine
                .saveWithoutMetadata(registries()).get(OreProcessingParallelQuota.NBT_KEY));
    }

    @Test
    void automaticProcessingSharesOneQuotaAcrossAllInputResources() throws Exception {
        var fixture = new Fixture();
        DCPConfig.ORE_PROCESSING_COST.set(0L);
        fixture.upgrades(1, 0, 0);
        fixture.stock(70_000_000);
        fixture.source.getAbsoluteMiningInventory().addItem(new ItemStack(Items.GOLD_ORE),
                BigNumber.valueOf(70_000_000));
        fixture.level.recipes.replaceRecipes(List.of(fixture.recipe,
                new RecipeHolder<>(ResourceLocation.parse("test:gold"),
                        smelting(Items.GOLD_ORE, Items.GOLD_INGOT))));
        OreProcessingHubBlockEntity.invalidateRecipeCaches();
        fixture.machine.configureSmelting("minecraft:gold_ore",
                OreProcessingSmeltSettings.Mode.ALL.ordinal(), "");
        assertEquals(CraftingQuantity.of(70_000_000), CraftingQuantity.from(fixture.machine
                .previewCookingBatch(fixture.player, Items.GOLD_ORE).permitted()));
        fixture.machine.tick();
        BigNumber remaining = fixture.source.getAbsoluteMiningInventory().getItemAmount(IRON);
        remaining.add(fixture.source.getAbsoluteMiningInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:gold_ore")));
        assertEquals(CraftingQuantity.of(40_000_000), CraftingQuantity.from(remaining));
        BigNumber produced = fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:iron_ingot"));
        produced.add(fixture.machine.getProductInventory()
                .getItemAmount(ResourceLocation.parse("minecraft:gold_ingot")));
        assertEquals(CraftingQuantity.of(100_000_000), CraftingQuantity.from(produced));
        fixture.machine.tick();
        assertTrue(fixture.quote(1).parallelExceeded());
        assertEquals(CraftingQuantity.from(remaining), CraftingQuantity.from(fixture.source
                .getAbsoluteMiningInventory().getItemAmount(IRON).add(fixture.source.getAbsoluteMiningInventory()
                        .getItemAmount(ResourceLocation.parse("minecraft:gold_ore")))));
    }

    @Test
    void layeredParallelReservationsAreNotNarrowedToAnIntegerApiWindow() throws Exception {
        var fixture = new Fixture();
        DCPConfig.ORE_PROCESSING_COST.set(0L);
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        field(OreProcessingHubBlockEntity.class, "parallelUpgradeLevel")
                .set(fixture.machine, new BigInteger("12500000000"));
        fixture.stock(huge);
        UUID account = fixture.machine.cookingParallelAccountId();
        UUID reservation = CookingProcessingMachineAdapter.quote(fixture.machine, fixture.player,
                fixture.pattern, CraftingQuantity.from(huge))
                .reserveParallel(fixture.machine, fixture.player, fixture.pattern);
        assertNotNull(reservation);
        assertTrue(fixture.quote(1).parallelExceeded());
        assertTrue(fixture.machine.completeCookingParallel(account, reservation));
        fixture.machine.loadWithComponents(fixture.machine.saveWithoutMetadata(registries()), registries());
        assertEquals(account, fixture.machine.cookingParallelAccountId());
        assertTrue(fixture.quote(1).parallelExceeded());
        fixture.level.gameTime++;
        assertTrue(fixture.quote(1).isReady());
    }

    @Test
    void fractionalParallelReservationsDoNotConsumeWholeOperationCapacity() throws Exception {
        var fixture = new Fixture();
        assertNull(fixture.machine.reserveCookingParallel(fixture.player, Items.IRON_ORE,
                BigNumber.fromBigDecimal(new java.math.BigDecimal("0.5"))));
        assertTrue(fixture.quote(1).isReady());
    }

    @Test
    void callerOwnedIdsRecoverSaveFailuresWithoutReservingASecondTime() throws Exception {
        var fixture = new Fixture();
        UUID account = fixture.machine.cookingParallelAccountId();
        UUID request = UUID.randomUUID();
        fixture.level.failNextNotification = true;
        assertThrows(IllegalStateException.class, () -> fixture.machine.reserveCookingParallel(
                account, request, fixture.player, Items.IRON_ORE, BigNumber.valueOf(1)));
        fixture.machine.loadWithComponents(fixture.machine.saveWithoutMetadata(registries()), registries());
        assertTrue(fixture.quote(1).parallelExceeded());
        assertTrue(fixture.machine.reserveCookingParallel(account, request,
                fixture.player, Items.IRON_ORE, BigNumber.valueOf(1)));
        assertFalse(fixture.machine.reserveCookingParallel(account, request,
                fixture.player, Items.IRON_ORE, BigNumber.valueOf(2)));
        assertTrue(fixture.machine.completeCookingParallel(account, request));
        assertFalse(fixture.machine.reserveCookingParallel(account, request,
                fixture.player, Items.IRON_ORE, BigNumber.valueOf(1)));
        assertTrue(fixture.quote(1).parallelExceeded());
        fixture.level.gameTime++;
        assertTrue(fixture.quote(1).isReady());
    }

    static final class Fixture {
        final MemoryLevel level;
        final CosmicMiningHubBlockEntity source;
        final OreProcessingHubBlockEntity machine;
        final ServerPlayer player;
        final RecipeHolder<SmeltingRecipe> recipe;
        IPatternDetails pattern;

        Fixture() throws ReflectiveOperationException {
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.unloaded = new HashSet<>();
            level.storage = new MemoryDataStorage();
            level.recipes = new CountingRecipeManager();
            MemoryServer server = allocate(MemoryServer.class);
            server.world = level;
            level.server = server;
            source = blockEntity(CosmicMiningHubBlockEntity.class, SOURCE_POS);
            machine = blockEntity(OreProcessingHubBlockEntity.class, MACHINE_POS);
            level.place(source);
            level.place(machine);
            source.setOwner(OWNER);
            machine.setOwner(OWNER);
            player = allocate(ServerPlayer.class);
            player.setUUID(OWNER);
            var setLevel = Entity.class.getDeclaredMethod("setLevel", Level.class);
            setLevel.setAccessible(true);
            setLevel.invoke(player, level);
            assertTrue(source.canUse(player));
            assertTrue(machine.canUse(player));
            recipe = new RecipeHolder<>(ResourceLocation.parse("test:iron"),
                    smelting(Items.IRON_ORE, Items.IRON_INGOT));
            level.recipes.replaceRecipes(List.of(recipe));
            pattern = pattern(level, Items.IRON_ORE, Items.IRON_INGOT, 1);
            machine.configureSmelting(IRON.toString(), OreProcessingSmeltSettings.Mode.ALL.ordinal(), "");
            stock(3);
            energy(24_000);
        }

        CookingProcessingMachineAdapter.Quote quote(long operations) {
            return CookingProcessingMachineAdapter.quote(machine, player, pattern, CraftingQuantity.of(operations));
        }

        void upgrades(long parallel, long output, long energy) throws IllegalAccessException, NoSuchFieldException {
            field(OreProcessingHubBlockEntity.class, "parallelUpgradeLevel").set(machine, BigInteger.valueOf(parallel));
            field(OreProcessingHubBlockEntity.class, "outputUpgradeLevel").set(machine, BigInteger.valueOf(output));
            field(OreProcessingHubBlockEntity.class, "energyUpgradeLevel").set(machine, BigInteger.valueOf(energy));
        }

        void stock(long amount) { stock(BigNumber.valueOf(amount)); }
        void stock(BigNumber amount) {
            assertTrue(source.getAbsoluteMiningInventory().restoreItems(Map.of(IRON, amount)));
        }
        void energy(long amount) throws ReflectiveOperationException { energy(BigNumber.valueOf(amount)); }
        void energy(BigNumber amount) throws ReflectiveOperationException {
            field(CosmicMiningHubBlockEntity.class, "energy").set(source, amount.deepCopy());
        }
    }

    private static IPatternDetails pattern(Level level, Item input, Item output, int count) {
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(input), 1)),
                List.of(new GenericStack(AEItemKey.of(output), count)));
        IPatternDetails decoded = PatternDetailsHelper.decodePattern(encoded, level);
        assertNotNull(decoded);
        return decoded;
    }

    private static SmeltingRecipe smelting(Item input, Item output) {
        return new SmeltingRecipe("", CookingBookCategory.MISC, Ingredient.of(input),
                new ItemStack(output), 0.7F, 200);
    }

    private static final class CountingRecipeManager extends RecipeManager {
        private int typeLookups;
        private int idLookups;

        private CountingRecipeManager() { super(registries()); }

        @Override
        public Optional<RecipeHolder<?>> byKey(ResourceLocation id) {
            idLookups++;
            return super.byKey(id);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                Optional<RecipeHolder<RecipeValue>> getRecipeFor(
                RecipeType<RecipeValue> type, Input input, Level level) {
            typeLookups++;
            return super.getRecipeFor(type, input, level);
        }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel world;
        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("must not start a server");
        }
        @Override public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? world : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();
        private MemoryDataStorage() { super(null, null, registries()); }
        @Override @SuppressWarnings("unchecked")
        public <Value extends SavedData> Value get(SavedData.Factory<Value> factory, String name) {
            return (Value) values.get(name);
        }
        @Override public void set(String name, SavedData value) { values.put(name, value); }
        @Override public void save() { throw new AssertionError("must not save a world"); }
    }

    static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Set<BlockPos> unloaded;
        private MemoryDataStorage storage;
        private MemoryServer server;
        private CountingRecipeManager recipes;
        private int changedNotifications;
        private long gameTime;
        boolean failNextNotification;
        java.util.function.Predicate<BlockPos> failNotification;
        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("must not start a world");
        }
        void place(BlockEntity entity) { entities.put(entity.getBlockPos(), entity); entity.setLevel(this); }
        void unload(BlockPos position) { unloaded.add(position); }
        void reload(BlockPos position) { unloaded.remove(position); }
        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public RecipeManager getRecipeManager() { return recipes; }
        @Override public RegistryAccess registryAccess() { return registries(); }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public long getGameTime() { return gameTime; }
        @Override public boolean hasChunkAt(BlockPos position) { return !unloaded.contains(position); }
        @Override public BlockEntity getBlockEntity(BlockPos position) {
            assertTrue(hasChunkAt(position), "must not read unloaded blocks");
            return entities.get(position);
        }
        @Override public BlockState getBlockState(BlockPos position) {
            BlockEntity entity = getBlockEntity(position);
            return entity == null ? Blocks.AIR.defaultBlockState() : entity.getBlockState();
        }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
        @Override public void blockEntityChanged(BlockPos position) {
            if (failNotification != null && failNotification.test(position)) {
                throw new IllegalStateException("injected conditional save notification failure");
            }
            if (failNextNotification) {
                failNextNotification = false;
                throw new IllegalStateException("injected save notification failure");
            }
            changedNotifications++;
        }
        @Override public void invalidateCapabilities(BlockPos position) { }
        @Override public void updateNeighborsAt(BlockPos position, Block block) { }
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static <Value extends BlockEntity> Value blockEntity(Class<Value> type, BlockPos position)
            throws ReflectiveOperationException {
        Constructor<Value> constructor = type.getDeclaredConstructor(
                BlockEntityType.class, BlockPos.class, BlockState.class);
        constructor.setAccessible(true);
        return constructor.newInstance(BlockEntityType.FURNACE, position, Blocks.FURNACE.defaultBlockState());
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }
}
