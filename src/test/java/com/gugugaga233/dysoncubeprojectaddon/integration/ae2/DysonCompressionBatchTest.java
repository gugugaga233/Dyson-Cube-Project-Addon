package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.AE2CompressionPatternRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionPatternTarget;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

class DysonCompressionBatchTest {
    @BeforeAll
    static void bindCompressionPattern() {
        ResourceLocation id = AE2Integration.COMPRESSION_PATTERN.getId();
        GameData.unfreezeData();
        try {
            if (BuiltInRegistries.ITEM.getOptional(id).isEmpty()) {
                Registry.register(BuiltInRegistries.ITEM, id,
                        PatternDetailsHelper.encodedPatternItemBuilder(CompressionPatternDetails::decode)
                                .itemProperties(new Item.Properties().stacksTo(1)).build());
            }
            var blank = appeng.core.definitions.AEItems.BLANK_PATTERN;
            if (BuiltInRegistries.ITEM.getOptional(blank.id()).isEmpty()) {
                Registry.register(BuiltInRegistries.ITEM, blank.id(), new Item(new Item.Properties()));
            }
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    @Test
    void targetComponentIsValueBasedDefensiveAndReadsTheLegacyStackFormat() {
        ItemStack original = sail(7).toStack();
        CompressionPatternTarget target = new CompressionPatternTarget(original);
        CompressionPatternTarget same = new CompressionPatternTarget(original.copyWithCount(13));
        assertEquals(target, same);
        assertEquals(target.hashCode(), same.hashCode());
        original.set(DCPAttachments.COMPRESSION_LEVEL.get(), BigInteger.valueOf(99));
        ItemStack returned = target.toStack();
        returned.set(DCPAttachments.COMPRESSION_LEVEL.get(), BigInteger.valueOf(100));
        assertEquals(sail(7), AEItemKey.of(target.toStack()));

        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var ops = net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, registries);
        var legacy = ItemStack.CODEC.encodeStart(ops, sail(7).toStack()).getOrThrow();
        assertEquals(target, CompressionPatternTarget.CODEC.parse(ops, legacy).getOrThrow());
        assertEquals(legacy, CompressionPatternTarget.CODEC.encodeStart(ops, target).getOrThrow());
    }

    @Test
    void identityRoundTripsAndKeepsLevelAndMaterialComponentsSeparate() {
        AEItemKey first = sail(1);
        AEItemKey second = sail(2);
        ItemStack changed = second.toStack();
        changed.set(DCPAttachments.SOLAR_SAIL.get(), 144);
        AEItemKey differentMaterial = AEItemKey.of(changed);

        assertNotEquals(BatchItemIdentity.token(first), BatchItemIdentity.token(second));
        assertNotEquals(BatchItemIdentity.token(second), BatchItemIdentity.token(differentMaterial));
        for (AEItemKey key : java.util.List.of(first, second, differentMaterial)) {
            assertTrue(BatchItemIdentity.isSupportedOutput(key));
            assertEquals(key, BatchItemIdentity.resolve(BatchItemIdentity.token(key)));
        }
    }

    @Test
    void entryGateRejectsArbitraryComponentsDurabilityAndRemainingItems() {
        ItemStack namedStone = new ItemStack(Items.STONE);
        namedStone.set(DataComponents.CUSTOM_NAME, Component.literal("custom"));
        ItemStack namedSail = sail(2).toStack();
        namedSail.set(DataComponents.CUSTOM_NAME, Component.literal("custom"));
        assertFalse(BatchItemIdentity.isSupportedOutput(AEItemKey.of(namedStone)));
        assertFalse(BatchItemIdentity.isSupportedOutput(AEItemKey.of(namedSail)));
        assertFalse(BatchItemIdentity.isSupportedOutput(AEItemKey.of(Items.IRON_PICKAXE)));
        assertFalse(BatchItemIdentity.isSupportedOutput(AEItemKey.of(Items.WATER_BUCKET)));
        assertTrue(DysonStorageCellRules.hasCustomComponents(sail(2)));
    }

    @Test
    void customCompressionPatternDescribesExactNineToOneUpgrade() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var description = DysonWorkbenchPatterns.describe(pattern(sail(7), level), level);
        assertNotNull(description);
        assertEquals(sail(8), description.output());
        assertEquals(Map.of(sail(7), CraftingQuantity.of(9)), description.inputs());
    }

    @Test
    void compactCompressionRecipeIdsKeepEverySupportedComponentDistinct() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ItemStack changedSails = sail(7).toStack();
        changedSails.set(DCPAttachments.SOLAR_SAIL.get(), 144);
        ItemStack explicitZeroBeams = sail(7).toStack();
        explicitZeroBeams.set(DCPAttachments.BEAM.get(), 0);
        ItemStack changedBeams = sail(7).toStack();
        changedBeams.set(DCPAttachments.BEAM.get(), 144);
        var keys = List.of(sail(7), sail(8), AEItemKey.of(changedSails), AEItemKey.of(explicitZeroBeams),
                AEItemKey.of(changedBeams), AEItemKey.of(CompressedItem.withLevel(
                        DCPContent.Items.COMPRESSED_BEAM.get(), BigInteger.valueOf(7))));
        var identities = new java.util.HashSet<String>();
        assertEquals(keys.size(), new java.util.HashSet<>(keys).size());
        for (var key : keys) {
            var description = DysonWorkbenchPatterns.describe(pattern(key, level), level);
            assertNotNull(description);
            assertTrue(identities.add(description.id()), "different compressed keys must not share a recipe ID");
            assertEquals(description.id(), DysonWorkbenchPatterns.describe(pattern(key, level), level).id());
            assertEquals(Map.of(key, CraftingQuantity.of(9)), description.inputs());
        }
    }

    @Test
    void customCompressionRevalidatesItsDeclaredInputAfterDecoding() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var details = pattern(sail(7), level);
        assertNotNull(DysonWorkbenchPatterns.describe(details, level));
        details.getInputs()[0].getPossibleInputs()[0] = new appeng.api.stacks.GenericStack(sail(6), 1);
        assertNull(DysonWorkbenchPatterns.describe(details, level));
    }

    @Test
    void encodedCompressionRecipeAcceptsExactLevelButNotMixedComponents() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var recipe = new CompressionRecipe(CraftingBookCategory.MISC, DCPContent.Items.COMPRESSED_SAIL.get());
        RecipeHolder<CraftingRecipe> holder = new RecipeHolder<>(
                ResourceLocation.parse("dyson_batch_test:compression"), recipe);
        ItemStack[] inputs = new ItemStack[9];
        Arrays.setAll(inputs, ignored -> sail(7).toStack());
        var encoded = DysonWorkbenchPatternTestSupport.encode(level, holder, false, inputs);
        var description = DysonWorkbenchPatterns.describe(encoded, level);
        assertNotNull(description);
        assertEquals(sail(8), description.output());
        assertEquals(Map.of(sail(7), CraftingQuantity.of(9)), description.inputs());
        inputs[8] = sail(6).toStack();
        assertFalse(recipe.matches(CraftingInput.of(3, 3, Arrays.asList(inputs)), level));
        inputs[8] = sail(7).toStack();
        inputs[8].set(DCPAttachments.SOLAR_SAIL.get(), 144);
        var mixed = DysonWorkbenchPatternTestSupport.encode(level, holder, false, inputs);
        assertNull(DysonWorkbenchPatterns.describe(mixed, level));
    }

    @Test
    void patternMakingRecipeWithReturnedTargetIsNotMaterialCompression() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var recipe = new AE2CompressionPatternRecipe(CraftingBookCategory.MISC);
        var inputs = DysonWorkbenchPatternTestSupport.grid(
                appeng.core.definitions.AEItems.BLANK_PATTERN.stack(), sail(2).toStack());
        var crafting = CraftingInput.of(3, 3, Arrays.asList(inputs));
        assertTrue(ItemStack.isSameItemSameComponents(sail(2).toStack(), recipe.getRemainingItems(crafting).get(1)));
        RecipeHolder<CraftingRecipe> holder = new RecipeHolder<>(
                ResourceLocation.parse("dyson_batch_test:pattern_making"), recipe);
        var encoded = DysonWorkbenchPatternTestSupport.encode(level, holder, false, inputs);
        assertNull(DysonWorkbenchPatterns.describe(encoded, level));
    }

    @Test
    void baseCompressionAcceptsRealPlainSailPackagesButNotComponentedVariants() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var base = DCPContent.Items.SOLAR_SAIL_PACKAGE.get();
        var recipe = new CompressionRecipe(CraftingBookCategory.MISC, DCPContent.Items.COMPRESSED_SAIL.get(),
                Optional.of(base), true);
        RecipeHolder<CraftingRecipe> holder = new RecipeHolder<>(
                ResourceLocation.parse("dyson_batch_test:base_compression"), recipe);
        ItemStack[] inputs = new ItemStack[9];
        Arrays.setAll(inputs, ignored -> new ItemStack(base));
        var encoded = DysonWorkbenchPatternTestSupport.encode(level, holder, false, inputs);
        var description = DysonWorkbenchPatterns.describe(encoded, level);
        assertNotNull(description);
        assertEquals(sail(1), description.output());
        assertEquals(Map.of(AEItemKey.of(base), CraftingQuantity.of(9)), description.inputs());
        inputs[0].set(DataComponents.CUSTOM_NAME, Component.literal("custom"));
        var altered = DysonWorkbenchPatternTestSupport.encode(level, holder, false, inputs);
        assertNull(DysonWorkbenchPatterns.describe(altered, level));
    }

    @Test
    void previewAndSubmitKeepCompressedLevelsDistinctAndDoNotCreateNormalCpuJobs() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var provider = new DysonCpuSessionTestSupport.Provider(pattern(sail(7), level));
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(sail(7), 18);
        fixture.network.inventory.contents.add(sail(6), 900);
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(fixture.network.inventory, 0));
        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, sail(8), CraftingQuantity.of(2));
        assertEquals("ready", preview.status());
        var response = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                BatchItemIdentity.token(sail(8)).toString(), "2", 0));
        assertEquals("18", material(response, sail(7)).available());
        assertEquals(18, fixture.network.inventory.contents.get(sail(7)));
        assertEquals(900, fixture.network.inventory.contents.get(sail(6)));
        assertEquals(0, fixture.network.modulatedPowerCalls);

        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        var result = DysonAETerminalMenu.submitBatch(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + BatchItemIdentity.token(sail(8)) + "|2");
        assertEquals("committed", result.status());
        assertEquals(0, fixture.network.inventory.contents.get(sail(7)));
        assertEquals(900, fixture.network.inventory.contents.get(sail(6)));
        assertEquals(2, fixture.network.inventory.contents.get(sail(8)));
        assertEquals(Map.of(BatchItemIdentity.token(sail(7)), CraftingQuantity.of(18)), journal.get(request).inputs());
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @Test
    void hugeCompressedChainUsesExactCellTokensAndReloadsOnlyItsFinalOutput() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var provider = new DysonCpuSessionTestSupport.Provider(pattern(sail(7), level), pattern(sail(8), level));
        fixture.network.service.addGlobalCraftingProvider(provider);
        CraftingQuantity requested = BatchQuantityInput.parse("1e30");
        CraftingQuantity rawNeeded = requested.multiply(CraftingQuantity.of(81));
        AEItemKey raw = sail(7);
        AEItemKey intermediate = sail(8);
        AEItemKey finalOutput = sail(9);
        ItemStack variantStack = raw.toStack();
        variantStack.set(DCPAttachments.SOLAR_SAIL.get(), 144);
        AEItemKey variant = AEItemKey.of(variantStack);
        CraftingQuantity otherStock = BatchQuantityInput.parse("1e40");
        ItemStack backing = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        AtomicInteger activities = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(backing, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(
                BatchItemIdentity.token(raw), rawNeeded.toFluxValue(),
                BatchItemIdentity.token(sail(6)), otherStock.toFluxValue(),
                BatchItemIdentity.token(variant), otherStock.toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, activities::incrementAndGet), 0));
        CompoundTag before = backing.get(DysonBatchTestSupport.CONTENTS).copy();
        int savesBefore = saves.get();

        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, finalOutput, requested);
        var response = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                BatchItemIdentity.token(finalOutput).toString(), "1e30", 0));
        assertEquals("ready", preview.status());
        assertEquals(3, response.rows().size());
        assertEquals(BatchPlanPreview.compactCount(rawNeeded), material(response, raw).needed());
        assertEquals(BatchPlanPreview.compactCount(rawNeeded), material(response, raw).available());
        assertEquals(BatchPlanPreview.compactCount(requested.multiply(CraftingQuantity.of(9))),
                material(response, intermediate).craftable());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(savesBefore, saves.get());
        assertEquals(0, activities.get());
        assertEquals(0, fixture.network.modulatedPowerCalls);
        assertEquals(0, fixture.network.cacheInvalidations);

        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        String payload = request + "|" + BatchItemIdentity.token(finalOutput) + "|1e30";
        var result = DysonAETerminalMenu.submitBatch(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, journal, owner, terminal, payload);
        assertEquals("committed", result.status());
        assertEquals(Map.of(BatchItemIdentity.token(raw), rawNeeded), journal.get(request).inputs());
        assertEquals(BatchItemIdentity.token(finalOutput), journal.get(request).output());
        assertEquals(requested, journal.get(request).requested());
        assertTrue(journal.get(request).remaining().isEmpty());
        assertCellQuantity(inventory, raw, CraftingQuantity.zero());
        assertCellQuantity(inventory, intermediate, CraftingQuantity.zero());
        assertCellQuantity(inventory, finalOutput, requested);
        assertCellQuantity(inventory, sail(6), otherStock);
        assertCellQuantity(inventory, variant, otherStock);
        assertTrue(inventory.exactEntries().stream().noneMatch(entry -> entry.id().equals(raw.getId())));
        assertTrue(inventory.getAvailableStacks().get(finalOutput) > 0);
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
        assertTrue(fixture.network.inventory.contents.isEmpty());

        var reloaded = DysonBatchTestSupport.cell(backing.copy());
        assertCellQuantity(reloaded, raw, CraftingQuantity.zero());
        assertCellQuantity(reloaded, intermediate, CraftingQuantity.zero());
        assertCellQuantity(reloaded, finalOutput, requested);
        assertCellQuantity(reloaded, sail(6), otherStock);
        assertCellQuantity(reloaded, variant, otherStock);
        assertTrue(reloaded.getAvailableStacks().get(finalOutput) > 0);
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var restoredJournal = DysonBatchRequestSavedData.load(journal.save(new CompoundTag(), registries), registries);
        fixture.network.mounts.clear();
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(new DriveWatcher(reloaded, () -> { }), 0));
        assertEquals("committed", DysonAETerminalMenu.submitBatch(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, restoredJournal, owner, terminal, payload).status());
        assertCellQuantity(reloaded, finalOutput, requested);
        assertCellQuantity(reloaded, sail(6), otherStock);
        assertCellQuantity(reloaded, variant, otherStock);
    }

    @Test
    void hugeWrongLevelAndMaterialStocksCannotCoverMissingCompressedInputs() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        fixture.network.service.addGlobalCraftingProvider(
                new DysonCpuSessionTestSupport.Provider(pattern(sail(7), level), pattern(sail(8), level)));
        CraftingQuantity requested = BatchQuantityInput.parse("1e30");
        CraftingQuantity otherStock = BatchQuantityInput.parse("1e40");
        ItemStack variantStack = sail(7).toStack();
        variantStack.set(DCPAttachments.SOLAR_SAIL.get(), 144);
        AEItemKey variant = AEItemKey.of(variantStack);
        ItemStack backing = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(backing, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(
                BatchItemIdentity.token(sail(6)), otherStock.toFluxValue(),
                BatchItemIdentity.token(variant), otherStock.toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(new DriveWatcher(inventory, () -> { }), 0));
        CompoundTag before = backing.get(DysonBatchTestSupport.CONTENTS).copy();
        int savesBefore = saves.get();

        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, sail(9), requested);
        var response = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                BatchItemIdentity.token(sail(9)).toString(), "1e30", 0));
        assertEquals("inputs", preview.status());
        assertEquals(BatchPlanPreview.compactCount(requested.multiply(CraftingQuantity.of(81))),
                material(response, sail(7)).missing());
        assertEquals("0", material(response, sail(7)).available());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(savesBefore, saves.get());
        assertEquals(0, fixture.network.modulatedPowerCalls);
        assertEquals(0, fixture.network.cacheInvalidations);
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @ParameterizedTest
    @CsvSource({"0, 1e100", "1, 1e100", "75, 1e100", "100, 1e100", "75, 1e(1e1000)"})
    void beamOrdersUseRealLeafCostsAndDeliverOnlyTheirRequestedCompressionLevel(int compressionLevel,
                                                                                  String amountText)
            throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        fixture.network.powerLimit = 0;
        var provider = new DysonCpuSessionTestSupport.Provider(
                beamPatterns(level, compressionLevel).toArray(IPatternDetails[]::new));
        fixture.network.service.addGlobalCraftingProvider(provider);
        CraftingQuantity requested = BatchQuantityInput.parse(amountText);
        CraftingQuantity packages = compressionLevel == 0 ? CraftingQuantity.zero() : requested;
        for (int index = 0; index < compressionLevel; index++) {
            packages = packages.multiply(CraftingQuantity.of(9));
        }
        CraftingQuantity beams = compressionLevel == 0 ? requested : packages.multiply(CraftingQuantity.of(4));
        CraftingQuantity iron = beams.multiply(CraftingQuantity.of(1015))
                .ceilDivideByRecipeYield(CraftingQuantity.of(8));
        var ironKey = AEItemKey.of(Items.IRON_NUGGET);
        var copperKey = AEItemKey.of(Items.COPPER_BLOCK);
        var output = compressionLevel == 0 ? AEItemKey.of(DCPContent.Items.BEAM.get())
                : AEItemKey.of(CompressedItem.withLevel(DCPContent.Items.COMPRESSED_BEAM.get(),
                        BigInteger.valueOf(compressionLevel)));
        ItemStack backing = new ItemStack(Items.STONE);
        var inventory = DysonBatchTestSupport.cell(backing);
        Map<ResourceLocation, sonar.fluxnetworks.api.energy.BigNumber> initial = new java.util.LinkedHashMap<>();
        initial.put(ironKey.getId(), iron.multiply(CraftingQuantity.of(2)).toFluxValue());
        if (!packages.isZero()) initial.put(copperKey.getId(), packages.multiply(CraftingQuantity.of(2)).toFluxValue());
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), initial));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> { }), 0));
        var before = backing.get(DysonBatchTestSupport.CONTENTS).copy();

        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, output, requested);
        assertEquals("ready", preview.status());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        var journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        var result = DysonAETerminalMenu.submitBatch(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + BatchItemIdentity.token(output) + "|" + amountText);

        assertEquals("committed", result.status());
        Map<ResourceLocation, CraftingQuantity> debits = new java.util.LinkedHashMap<>();
        debits.put(ironKey.getId(), iron);
        if (!packages.isZero()) debits.put(copperKey.getId(), packages);
        assertEquals(debits.keySet(), journal.get(request).inputs().keySet());
        debits.forEach((key, expected) -> {
            var actual = journal.get(request).inputs().get(key);
            var precision = new java.math.MathContext(55, java.math.RoundingMode.HALF_EVEN);
            assertEquals(expected.toFluxValue().getCoefficient().round(precision),
                    actual.toFluxValue().getCoefficient().round(precision));
            assertEquals(0, expected.toFluxValue().compareExponentLevel(actual.toFluxValue()));
            assertTrue(actual.toFluxValue().getCoefficient().precision() <= 60);
            assertCellQuantity(inventory, BatchItemIdentity.resolve(key),
                    CraftingQuantity.from(initial.get(key)).subtract(actual));
        });
        assertTrue(journal.get(request).remaining().isEmpty());
        assertCellQuantity(inventory, output, requested);
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory,
                ResourceLocation.withDefaultNamespace("iron_ingot")));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory,
                ResourceLocation.withDefaultNamespace("iron_block")));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory,
                ResourceLocation.withDefaultNamespace("iron_bars")));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory,
                AEItemKey.of(DCPContent.Items.BEAM_PACKAGE.get()).getId()));
        for (int index = 1; index < compressionLevel; index++) {
            assertCellQuantity(inventory, AEItemKey.of(CompressedItem.withLevel(
                    DCPContent.Items.COMPRESSED_BEAM.get(), BigInteger.valueOf(index))), CraftingQuantity.zero());
        }
        assertEquals(0, fixture.network.simulatedPowerCalls);
        assertEquals(0, fixture.network.modulatedPowerCalls);
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
        assertCellQuantity(DysonBatchTestSupport.cell(backing.copy()), output, requested);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e100", "1e(1e1000)"})
    void missingLevelSeventyFiveMaterialsHaveVisibleCompactCounts(String amountText) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        fixture.network.service.addGlobalCraftingProvider(new DysonCpuSessionTestSupport.Provider(
                beamPatterns(level, 75).toArray(IPatternDetails[]::new)));
        ItemStack backing = new ItemStack(Items.STONE);
        var inventory = DysonBatchTestSupport.cell(backing);
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> { }), 0));
        CompoundTag original = backing.get(DysonBatchTestSupport.CONTENTS);
        CompoundTag before = original == null ? null : original.copy();
        var output = AEItemKey.of(CompressedItem.withLevel(DCPContent.Items.COMPRESSED_BEAM.get(),
                BigInteger.valueOf(75)));
        CraftingQuantity requested = BatchQuantityInput.parse(amountText);

        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid,
                DysonBatchTestSupport.SOURCE, output, requested);
        var page = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                BatchItemIdentity.token(output).toString(), amountText, 0));

        assertEquals("inputs", preview.status());
        assertNotNull(page);
        assertFalse(page.rows().isEmpty());
        List<BatchPlanPreview.Material> materials = new ArrayList<>(page.rows());
        for (int pageIndex = 1; pageIndex < page.pages(); pageIndex++) {
            var next = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                    BatchItemIdentity.token(output).toString(), amountText, pageIndex));
            assertNotNull(next);
            materials.addAll(next.rows());
        }
        for (var key : List.of(AEItemKey.of(Items.IRON_NUGGET), AEItemKey.of(Items.COPPER_BLOCK))) {
            String token = BatchItemIdentity.token(key).toString();
            var row = materials.stream().filter(candidate -> candidate.item().equals(token)).findFirst().orElseThrow();
            assertEquals("0", row.available());
            assertEquals(row.needed(), row.missing());
            assertFalse(row.needed().isBlank());
            assertNotEquals("0", row.needed());
            if (amountText.contains("(1e")) assertTrue(row.needed().contains("E("));
            assertTrue(row.needed().length() < 64);
            assertFalse(row.needed().contains("array"));
        }
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.modulatedPowerCalls);
    }

    private static List<IPatternDetails> beamPatterns(
            DysonWorkbenchPatternTestSupport.RecipeLevel level, int compressionLevel) {
        List<IPatternDetails> patterns = new ArrayList<>();
        var ingot = DysonWorkbenchPatternTestSupport.shaped("beam_iron_ingot", new ItemStack(Items.IRON_INGOT),
                Map.of('N', Ingredient.of(Items.IRON_NUGGET)), "NNN", "NNN", "NNN");
        patterns.add(DysonWorkbenchPatternTestSupport.encode(level, ingot, false, repeated(Items.IRON_NUGGET, 9)));
        var block = DysonWorkbenchPatternTestSupport.shaped("beam_iron_block", new ItemStack(Items.IRON_BLOCK),
                Map.of('I', Ingredient.of(Items.IRON_INGOT)), "III", "III", "III");
        patterns.add(DysonWorkbenchPatternTestSupport.encode(level, block, false, repeated(Items.IRON_INGOT, 9)));
        var bars = DysonWorkbenchPatternTestSupport.shaped("beam_iron_bars", new ItemStack(Items.IRON_BARS, 16),
                Map.of('I', Ingredient.of(Items.IRON_INGOT)), "III", "III");
        patterns.add(DysonWorkbenchPatternTestSupport.encode(level, bars, false,
                DysonWorkbenchPatternTestSupport.grid(repeated(Items.IRON_INGOT, 6))));
        var beam = DysonWorkbenchPatternTestSupport.shaped("beam", new ItemStack(DCPContent.Items.BEAM.get(), 2),
                Map.of('N', Ingredient.of(Items.IRON_NUGGET), 'I', Ingredient.of(Items.IRON_BLOCK),
                        'B', Ingredient.of(Items.IRON_BARS)), "NIN", "BIB", "NIN");
        patterns.add(DysonWorkbenchPatternTestSupport.encode(level, beam, false,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_NUGGET), new ItemStack(Items.IRON_BLOCK),
                        new ItemStack(Items.IRON_NUGGET), new ItemStack(Items.IRON_BARS), new ItemStack(Items.IRON_BLOCK),
                        new ItemStack(Items.IRON_BARS), new ItemStack(Items.IRON_NUGGET), new ItemStack(Items.IRON_BLOCK),
                        new ItemStack(Items.IRON_NUGGET))));
        if (compressionLevel == 0) return patterns;
        var packaging = DysonWorkbenchPatternTestSupport.shaped("beam_package",
                new ItemStack(DCPContent.Items.BEAM_PACKAGE.get()),
                Map.of('B', Ingredient.of(DCPContent.Items.BEAM.get()), 'C', Ingredient.of(Items.COPPER_BLOCK)),
                " B ", "BCB", " B ");
        patterns.add(DysonWorkbenchPatternTestSupport.encode(level, packaging, false,
                DysonWorkbenchPatternTestSupport.grid(ItemStack.EMPTY, new ItemStack(DCPContent.Items.BEAM.get()),
                        ItemStack.EMPTY, new ItemStack(DCPContent.Items.BEAM.get()), new ItemStack(Items.COPPER_BLOCK),
                        new ItemStack(DCPContent.Items.BEAM.get()), ItemStack.EMPTY,
                        new ItemStack(DCPContent.Items.BEAM.get()), ItemStack.EMPTY)));
        var first = new RecipeHolder<CraftingRecipe>(ResourceLocation.parse("dyson_batch_test:first_beam"),
                new CompressionRecipe(CraftingBookCategory.MISC, DCPContent.Items.COMPRESSED_BEAM.get(),
                        Optional.of(DCPContent.Items.BEAM_PACKAGE.get()), true));
        patterns.add(DysonWorkbenchPatternTestSupport.encode(level, first, false,
                repeated(DCPContent.Items.BEAM_PACKAGE.get(), 9)));
        for (int index = 1; index < compressionLevel; index++) {
            patterns.add(pattern(AEItemKey.of(CompressedItem.withLevel(DCPContent.Items.COMPRESSED_BEAM.get(),
                    BigInteger.valueOf(index))), level));
        }
        return patterns;
    }

    private static ItemStack[] repeated(Item item, int count) {
        ItemStack[] inputs = new ItemStack[count];
        Arrays.setAll(inputs, ignored -> new ItemStack(item));
        return inputs;
    }

    private static BatchPlanPreview.Material material(BatchPlanPreview.Response preview, AEItemKey key) {
        String identity = BatchItemIdentity.token(key).toString();
        return preview.rows().stream().filter(row -> row.item().equals(identity)).findFirst().orElseThrow();
    }

    private static void assertCellQuantity(DysonStorageCellInventory inventory, AEItemKey key, CraftingQuantity amount) {
        assertEquals(amount, CraftingQuantity.from(inventory.getExactAmount(BatchItemIdentity.token(key))));
    }

    private static CompressionPatternDetails pattern(AEItemKey input,
                                                       DysonWorkbenchPatternTestSupport.RecipeLevel level) {
        ItemStack definition = new ItemStack(AE2Integration.COMPRESSION_PATTERN.get());
        definition.set(DCPAttachments.AE2_COMPRESSION_TARGET.get(), new CompressionPatternTarget(input.toStack()));
        return CompressionPatternDetails.decode(AEItemKey.of(definition), level);
    }

    private static AEItemKey sail(int level) {
        return AEItemKey.of(CompressedItem.withLevel(DCPContent.Items.COMPRESSED_SAIL.get(), BigInteger.valueOf(level)));
    }
}
