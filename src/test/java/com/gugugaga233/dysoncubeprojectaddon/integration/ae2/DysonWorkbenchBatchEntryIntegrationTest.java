package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.cell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.config.Actionable;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.crafting.CraftingPlan;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DysonWorkbenchBatchEntryIntegrationTest {
    @ParameterizedTest
    @ValueSource(strings = {"plain", "pattern-name", "output-name"})
    void productionCpuClassificationLeavesProcessingOrdersWaitingForRealOutput(String variant) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var blocks = (List<?>) DysonCpuSessionTestSupport.field(fixture.cpu,
                CraftingCPUCluster.class, "blockEntities");
        for (Object block : blocks) ((CraftingBlockEntity) block).setLevel(level);
        var logic = new DysonMultiCraftingCpuLogic(fixture.cpu);
        DysonCpuSessionTestSupport.field(fixture.cpu, CraftingCPUCluster.class, "craftingLogic", logic);
        AEItemKey dirt = AEItemKey.of(Items.DIRT);
        ItemStack outputStack = new ItemStack(Items.IRON_BLOCK);
        if (variant.equals("output-name")) {
            outputStack.set(DataComponents.CUSTOM_NAME, Component.literal("My multiblock controller"));
        }
        AEItemKey output = AEItemKey.of(outputStack);
        IPatternDetails pattern = processingPattern(level, dirt, output);
        if (variant.equals("pattern-name")) {
            ItemStack namedPattern = pattern.getDefinition().toStack();
            namedPattern.set(DataComponents.CUSTOM_NAME, Component.literal("My multiblock materials"));
            pattern = PatternDetailsHelper.decodePattern(namedPattern, level);
        }
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(dirt, 2);
        var dysonCell = cell();
        assertTrue(dysonCell.tryApplyExactTransaction(Map.of(),
                Map.of(dirt.getId(), CraftingQuantity.of(10).toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(dysonCell, () -> {}), 0));
        KeyCounter used = new KeyCounter();
        used.add(dirt, 1);
        var plan = new CraftingPlan(pattern.getPrimaryOutput(), 32, false, false, used,
                new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));

        assertEquals(output, pattern.getPrimaryOutput().what());
        assertEquals(64L, pattern.getPrimaryOutput().amount());
        assertNull(DysonWorkbenchPatterns.describe(pattern, level));
        assertFalse(DysonWorkbenchPatterns.isWorkbenchPlan(plan, level, fixture.network.grid,
                fixture.network.service));
        assertFalse(logic.canSubmit(plan));
        var result = logic.trySubmitJob(fixture.network.grid, plan, SOURCE, null);

        assertTrue(result.successful());
        assertNull(result.link());
        var link = logic.getLastLink();
        assertNotNull(link);
        assertTrue(link.isStandalone());
        assertEquals(1, fixture.network.inventory.contents.get(dirt));
        assertEquals(CraftingQuantity.of(10), amount(dysonCell, dirt.getId()));
        logic.tickCraftingLogic(fixture.network.energy, fixture.network.service);
        assertEquals(Map.of(output, 1L), provider.dispatched);
        assertEquals(64, logic.getWaitingFor(output));
        assertEquals(0, fixture.network.inventory.contents.get(output));
        assertEquals(CraftingQuantity.zero(), amount(dysonCell, output.getId()));
        assertFalse(link.isDone());
        assertTrue(logic.hasJob());
        long acceptedByCpu = fixture.network.service.insertIntoCpus(output, 64, Actionable.MODULATE);
        assertEquals(0, acceptedByCpu);
        assertEquals(0, logic.getWaitingFor(output));
        assertFalse(logic.hasJob());
        assertEquals(64, fixture.network.inventory.insert(output, 64 - acceptedByCpu, Actionable.MODULATE, SOURCE));
        logic.tickCraftingLogic(fixture.network.energy, fixture.network.service);
        assertEquals(64, fixture.network.inventory.contents.get(output));
        assertEquals(CraftingQuantity.of(10), amount(dysonCell, dirt.getId()));
        assertFalse(logic.hasJob());
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:diamond", "minecraft:barrier"})
    void rejectsHandAuthoredProcessingPatternWithoutDebitsOrDeliveries(String outputId) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        AEItemKey dirt = AEItemKey.of(Items.DIRT);
        AEItemKey output = BatchItemIdentity.resolve(ResourceLocation.parse(outputId));
        IPatternDetails details = processingPattern(level, dirt, output);
        var provider = new DysonCpuSessionTestSupport.Provider(details);
        fixture.network.service.addGlobalCraftingProvider(provider);
        var inventory = cell();
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(dirt.getId(), CraftingQuantity.of(10).toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        assertTrue(DysonWorkbenchBatchExecutor.hasBatchUnits(fixture.network.grid));
        assertTrue(fixture.network.grid.getEnergyService().isNetworkPowered());
        assertTrue(fixture.network.service.getCraftingFor(output).contains(details));
        int powerCalls = fixture.network.modulatedPowerCalls;

        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid, SOURCE,
                output, CraftingQuantity.of(64));
        var result = DysonAETerminalMenu.submitBatch(level, fixture.network.grid, SOURCE,
                journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + BatchItemIdentity.token(output) + "|64");

        assertEquals(output, details.getPrimaryOutput().what());
        assertEquals(64L, details.getPrimaryOutput().amount());
        assertNull(DysonWorkbenchPatterns.describe(details, level));
        assertEquals("recipe", preview.status());
        assertEquals("recipe", result.status());
        assertEquals(CraftingQuantity.of(10), amount(inventory, dirt.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, output.getId()));
        assertEquals(powerCalls, fixture.network.modulatedPowerCalls);
        assertNull(journal.get(request));
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @Test
    void rejectsRenamedMultiblockMarkerAndDoesNotTreatItsMaterialsAsARecipe() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        ItemStack namedMarkerStack = new ItemStack(Items.IRON_BLOCK);
        namedMarkerStack.set(DataComponents.CUSTOM_NAME, Component.literal("My multiblock controller"));
        AEItemKey namedMarker = AEItemKey.of(namedMarkerStack);
        AEItemKey dirt = AEItemKey.of(Items.DIRT);
        IPatternDetails pattern = processingPattern(level, dirt, namedMarker);
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        fixture.network.service.addGlobalCraftingProvider(provider);
        var inventory = cell();
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(dirt.getId(), CraftingQuantity.of(10).toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));
        int powerCalls = fixture.network.modulatedPowerCalls;
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();

        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid, SOURCE,
                namedMarker, CraftingQuantity.one());
        var result = DysonAETerminalMenu.submitBatch(level, fixture.network.grid, SOURCE,
                journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + ResourceLocation.withDefaultNamespace("iron_block") + "|1");

        assertEquals(namedMarker, pattern.getPrimaryOutput().what());
        assertFalse(BatchItemIdentity.isSupportedOutput(namedMarker));
        assertThrows(IllegalArgumentException.class, () -> BatchItemIdentity.token(namedMarker));
        assertNull(DysonWorkbenchPatterns.describe(pattern, level));
        assertEquals("invalid", preview.status());
        assertEquals("recipe", result.status());
        assertEquals(CraftingQuantity.of(10), amount(inventory, dirt.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, AEItemKey.of(Items.IRON_BLOCK).getId()));
        assertEquals(powerCalls, fixture.network.modulatedPowerCalls);
        assertNull(journal.get(request));
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"processing", "removed", "output", "amount", "components", "inputs"})
    void terminalRechecksPatternsAndRecipesAfterAReadyPreview(String change) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var recipe = recipe("rechecked_recipe", Items.DIAMOND, 64, Ingredient.of(Items.DIRT));
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, recipe, false,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.DIRT)));
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        fixture.network.service.addGlobalCraftingProvider(provider);
        var inventory = cell();
        AEItemKey dirt = AEItemKey.of(Items.DIRT);
        AEItemKey diamonds = AEItemKey.of(Items.DIAMOND);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(dirt.getId(), CraftingQuantity.of(10).toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));
        var preview = DysonWorkbenchBatchExecutor.preview(level, fixture.network.grid, SOURCE,
                diamonds, CraftingQuantity.of(64));
        assertEquals("ready", preview.status());
        String previewId = UUID.randomUUID().toString();
        String token = BatchItemIdentity.token(diamonds).toString();
        BatchPreviewSession session = new BatchPreviewSession();
        session.remember(previewId, token, "64", fixture.network.grid, 100, preview);
        var replacement = new DysonCpuSessionTestSupport.Provider(processingPattern(level, dirt, diamonds));
        switch (change) {
            case "processing" -> {
                fixture.network.service.removeGlobalCraftingProvider(provider);
                fixture.network.service.addGlobalCraftingProvider(replacement);
                assertFalse(fixture.network.service.getCraftingFor(diamonds).contains(pattern));
                assertTrue(fixture.network.service.getCraftingFor(diamonds)
                        .contains(replacement.patterns.getFirst()));
            }
            case "removed" -> level.remove(recipe.id());
            case "output" -> level.add(recipe("rechecked_recipe", Items.BARRIER, 64,
                    Ingredient.of(Items.DIRT)));
            case "amount" -> level.add(recipe("rechecked_recipe", Items.DIAMOND, 1,
                    Ingredient.of(Items.DIRT)));
            case "components" -> {
                ItemStack renamed = new ItemStack(Items.DIAMOND, 64);
                renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Changed recipe output"));
                level.add(recipe("rechecked_recipe", renamed, Ingredient.of(Items.DIRT)));
            }
            case "inputs" -> level.add(recipe("rechecked_recipe", Items.DIAMOND, 64,
                    Ingredient.of(Items.GOLD_INGOT)));
            default -> throw new AssertionError("unknown recipe change");
        }
        int powerCalls = fixture.network.modulatedPowerCalls;
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();

        var result = DysonAETerminalMenu.submitPreviewedBatch(level, fixture.network.grid, SOURCE,
                journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + token + "|64|" + previewId, session, 101);

        assertEquals("recipe", result.status());
        assertEquals(CraftingQuantity.of(10), amount(inventory, dirt.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, diamonds.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, AEItemKey.of(Items.BARRIER).getId()));
        assertEquals(powerCalls, fixture.network.modulatedPowerCalls);
        assertNull(journal.get(request));
        assertTrue(provider.dispatched.isEmpty());
        assertTrue(replacement.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @Test
    void terminalSubmitConsumesEnoughIngredientsSpreadAcrossMoreThan128MountedCells() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var recipe = recipe("distributed_ingot_to_nuggets", Items.IRON_NUGGET, 9,
                Ingredient.of(Items.IRON_INGOT));
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, recipe, false,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        fixture.network.service.addGlobalCraftingProvider(provider);
        AEItemKey ingots = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        var inventories = new java.util.ArrayList<DysonStorageCellInventory>();
        for (int index = 0; index < 129; index++) {
            var inventory = cell();
            assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                    Map.of(ingots.getId(), CraftingQuantity.one().toFluxValue())));
            fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(inventory, () -> {}), 0));
            inventories.add(inventory);
        }
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();

        var result = submitPreviewed(level, fixture.network.grid, journal, nuggets, "1161", request);

        assertEquals("committed", result.status());
        assertEquals(CraftingQuantity.zero(), inventories.stream()
                .map(inventory -> amount(inventory, ingots.getId()))
                .reduce(CraftingQuantity.zero(), CraftingQuantity::add));
        assertEquals(CraftingQuantity.of(1161), inventories.stream()
                .map(inventory -> amount(inventory, nuggets.getId()))
                .reduce(CraftingQuantity.zero(), CraftingQuantity::add));
        assertEquals(Map.of(ingots.getId(), CraftingQuantity.of(129)), journal.get(request).inputs());
        assertTrue(journal.get(request).remaining().isEmpty());
        assertEquals(DysonBatchRequestSavedData.State.COMMITTED, journal.get(request).state());
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @Test
    void expiredPreviewCannotConsumeInputsOrCreateAnOrder() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var recipe = recipe("ingot_to_nuggets", Items.IRON_NUGGET, 9,
                Ingredient.of(Items.IRON_INGOT));
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, recipe, false,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        fixture.network.service.addGlobalCraftingProvider(new DysonCpuSessionTestSupport.Provider(pattern));
        var inventory = cell();
        AEItemKey ingots = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(ingots.getId(), CraftingQuantity.of(10).toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));

        String previewId = UUID.randomUUID().toString();
        String token = BatchItemIdentity.token(nuggets).toString();
        BatchPreviewSession session = new BatchPreviewSession();
        session.remember(previewId, token, "9", fixture.network.grid, 100,
                new BatchPlanPreview.Plan("ready", List.of()));
        UUID request = UUID.randomUUID();
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();

        var result = DysonAETerminalMenu.submitPreviewedBatch(level, fixture.network.grid, SOURCE,
                journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + token + "|9|" + previewId, session, 201);

        assertEquals("stale", result.status());
        assertEquals(CraftingQuantity.of(10), amount(inventory, ingots.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, nuggets.getId()));
        assertEquals(null, journal.get(request));
    }

    @ParameterizedTest
    @ValueSource(strings = {"10000", "1E50"})
    void terminalSubmitCraftsNuggetsFromHugeMountedIngotBalance(String requestedText) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var ingotToNuggets = recipe("ingot_to_nuggets", Items.IRON_NUGGET, 9,
                Ingredient.of(Items.IRON_INGOT));
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, ingotToNuggets, false,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        fixture.network.service.addGlobalCraftingProvider(provider);
        var inventory = cell();
        AEItemKey ingots = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        CraftingQuantity stored = BatchQuantityInput.parse("1.8135E211");
        CraftingQuantity requested = BatchQuantityInput.parse(requestedText);
        CraftingQuantity debit = requested.ceilDivideByRecipeYield(CraftingQuantity.of(9));
        CraftingQuantity produced = debit.multiply(CraftingQuantity.of(9));
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(ingots.getId(), stored.toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();

        var result = submitPreviewed(level, fixture.network.grid, journal,
                AEItemKey.of(Items.IRON_NUGGET), requestedText, request);

        assertEquals("committed", result.status());
        assertEquals(stored.subtract(debit), amount(inventory, ingots.getId()));
        assertEquals(produced, amount(inventory, nuggets.getId()));
        assertEquals(Map.of(ingots.getId(), debit), journal.get(request).inputs());
        assertEquals(nuggets.getId(), journal.get(request).output());
        assertTrue(journal.get(request).remaining().isEmpty());
        assertEquals(DysonBatchRequestSavedData.State.COMMITTED, journal.get(request).state());
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @Test
    void terminalSubmitFindsRealAe2PatternsAndCommitsTwoIronBlocksFrom162Nuggets() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var nuggetToIngot = recipe("nugget_to_ingot", Items.IRON_INGOT,
                Ingredient.of(Items.IRON_NUGGET, Items.GOLD_NUGGET), 9);
        var blockToIngots = recipe("block_to_ingots", Items.IRON_INGOT, 9,
                Ingredient.of(Items.IRON_BLOCK));
        var ingotToBlock = recipe("ingot_to_block", Items.IRON_BLOCK,
                Ingredient.of(Items.IRON_INGOT), 9);
        List<IPatternDetails> patterns = List.of(
                DysonWorkbenchPatternTestSupport.encode(level, blockToIngots, false,
                        DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_BLOCK))),
                DysonWorkbenchPatternTestSupport.encode(level, nuggetToIngot, true,
                        DysonWorkbenchPatternTestSupport.grid(nuggets(9))),
                DysonWorkbenchPatternTestSupport.encode(level, ingotToBlock, false,
                        DysonWorkbenchPatternTestSupport.grid(ingots(9))));
        var provider = new DysonCpuSessionTestSupport.Provider(patterns.toArray(IPatternDetails[]::new));
        fixture.network.service.addGlobalCraftingProvider(provider);
        var inventory = cell();
        AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        AEItemKey ingots = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey blocks = AEItemKey.of(Items.IRON_BLOCK);
        assertEquals(2, fixture.network.service.getCraftingFor(ingots).size());
        assertTrue(fixture.network.service.getCraftingFor(ingots).stream()
                .allMatch(pattern -> DysonWorkbenchPatterns.describe(pattern, level) != null));
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(nuggets.getId(), CraftingQuantity.of(162).toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID request = UUID.randomUUID();

        var result = submitPreviewed(level, fixture.network.grid, journal,
                AEItemKey.of(Items.IRON_BLOCK), "2", request, owner, terminal);

        assertEquals("committed", result.status());
        assertEquals(CraftingQuantity.zero(), amount(inventory, nuggets.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, ingots.getId()));
        assertEquals(CraftingQuantity.of(2), amount(inventory, blocks.getId()));
        assertEquals(DysonBatchRequestSavedData.State.COMMITTED, journal.get(request).state());
        assertEquals(Map.of(nuggets.getId(), CraftingQuantity.of(162)), journal.get(request).inputs());
        assertEquals(2, journal.get(request).operation());
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    @Test
    void terminalSubmitAggregatesSharedIntermediateAcrossRealRecipeBranches() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var fixture = DysonCpuSessionTestSupport.fixture();
        var nuggetToIngot = recipe("nugget_to_ingot", Items.IRON_INGOT,
                Ingredient.of(Items.IRON_NUGGET), 9);
        var ingotToBlock = recipe("ingot_to_block", Items.IRON_BLOCK,
                Ingredient.of(Items.IRON_INGOT), 9);
        var targetFromBranches = recipe("diamond_block_from_branches", Items.DIAMOND_BLOCK,
                Ingredient.of(Items.IRON_BLOCK), Ingredient.of(Items.IRON_BLOCK),
                Ingredient.of(Items.IRON_INGOT));
        List<IPatternDetails> patterns = List.of(
                DysonWorkbenchPatternTestSupport.encode(level, nuggetToIngot, false,
                        DysonWorkbenchPatternTestSupport.grid(nuggets(9))),
                DysonWorkbenchPatternTestSupport.encode(level, ingotToBlock, false,
                        DysonWorkbenchPatternTestSupport.grid(ingots(9))),
                DysonWorkbenchPatternTestSupport.encode(level, targetFromBranches, false,
                        DysonWorkbenchPatternTestSupport.grid(
                                new ItemStack(Items.IRON_BLOCK), new ItemStack(Items.IRON_BLOCK),
                                new ItemStack(Items.IRON_INGOT))));
        var provider = new DysonCpuSessionTestSupport.Provider(patterns.toArray(IPatternDetails[]::new));
        fixture.network.service.addGlobalCraftingProvider(provider);
        var inventory = cell();
        AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        AEItemKey ingots = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey blocks = AEItemKey.of(Items.IRON_BLOCK);
        AEItemKey diamonds = AEItemKey.of(Items.DIAMOND_BLOCK);
        CraftingQuantity nuggetDebit = CraftingQuantity.of(3420);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(nuggets.getId(), nuggetDebit.toFluxValue())));
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> {}), 0));
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();

        var result = submitPreviewed(level, fixture.network.grid, journal,
                AEItemKey.of(Items.DIAMOND_BLOCK), "20", request);

        assertEquals("committed", result.status());
        assertEquals(CraftingQuantity.zero(), amount(inventory, nuggets.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, ingots.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, blocks.getId()));
        assertEquals(CraftingQuantity.of(20), amount(inventory, diamonds.getId()));
        assertEquals(DysonBatchRequestSavedData.State.COMMITTED, journal.get(request).state());
        assertEquals(Map.of(nuggets.getId(), nuggetDebit), journal.get(request).inputs());
        assertEquals(2, journal.get(request).operation());
        assertTrue(provider.dispatched.isEmpty());
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.linkAttachments);
    }

    private static RecipeHolder<CraftingRecipe> recipe(
            String id, net.minecraft.world.item.Item output, Ingredient ingredient, int inputAmount) {
        return recipe(id, output, 1,
                java.util.Collections.nCopies(inputAmount, ingredient).toArray(Ingredient[]::new));
    }

    private static RecipeHolder<CraftingRecipe> recipe(
            String id, net.minecraft.world.item.Item output, Ingredient... ingredients) {
        return recipe(id, output, 1, ingredients);
    }

    private static RecipeHolder<CraftingRecipe> recipe(
            String id, net.minecraft.world.item.Item output, int outputAmount, Ingredient... ingredients) {
        return recipe(id, new ItemStack(output, outputAmount), ingredients);
    }

    private static RecipeHolder<CraftingRecipe> recipe(
            String id, ItemStack output, Ingredient... ingredients) {
        NonNullList<Ingredient> input = NonNullList.create();
        input.addAll(List.of(ingredients));
        return new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("dyson_batch_test", id),
                new ShapelessRecipe("", CraftingBookCategory.MISC, output, input));
    }

    private static IPatternDetails processingPattern(
            net.minecraft.world.level.Level level, AEItemKey input, AEItemKey output) {
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(input, 1)), List.of(new GenericStack(output, 64)));
        IPatternDetails decoded = PatternDetailsHelper.decodePattern(encoded, level);
        if (decoded == null) throw new AssertionError("AE2 did not decode its encoded processing pattern");
        return decoded;
    }

    private static ItemStack[] nuggets(int count) {
        return repeated(Items.IRON_NUGGET, count);
    }

    private static ItemStack[] ingots(int count) {
        return repeated(Items.IRON_INGOT, count);
    }

    private static ItemStack[] repeated(net.minecraft.world.item.Item item, int count) {
        ItemStack[] result = new ItemStack[count];
        for (int index = 0; index < count; index++) result[index] = new ItemStack(item);
        return result;
    }

    private static DysonWorkbenchBatchExecutor.Result submitPreviewed(
            net.minecraft.world.level.Level level, appeng.api.networking.IGrid grid,
            DysonBatchRequestSavedData journal, AEItemKey output, String amount, UUID request) {
        return submitPreviewed(level, grid, journal, output, amount, request,
                UUID.randomUUID(), UUID.randomUUID());
    }

    private static DysonWorkbenchBatchExecutor.Result submitPreviewed(
            net.minecraft.world.level.Level level, appeng.api.networking.IGrid grid,
            DysonBatchRequestSavedData journal, AEItemKey output, String amount, UUID request,
            UUID owner, UUID terminal) {
        String previewId = UUID.randomUUID().toString();
        var preview = DysonWorkbenchBatchExecutor.preview(level, grid, SOURCE, output,
                BatchQuantityInput.parse(amount));
        assertEquals("ready", preview.status());
        BatchPreviewSession session = new BatchPreviewSession();
        String token = BatchItemIdentity.token(output).toString();
        session.remember(previewId, token, amount, grid, 100, preview);
        String payload = request + "|" + token + "|" + amount + "|" + previewId;
        return DysonAETerminalMenu.submitPreviewedBatch(level, grid, SOURCE, journal,
                owner, terminal, payload, session, 101);
    }
}
