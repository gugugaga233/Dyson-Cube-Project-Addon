package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.cell;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.outputRequest;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.AEItemKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.PlanningFallback;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Transfer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class DysonWorkbenchBatchExecutorTest {
    private static final ResourceLocation OUTPUT = ResourceLocation.parse("minecraft:iron_block");

    @Test
    void mapsMissingWorkbenchIngredientsSeparatelyFromRecipeFallbacks() {
        var ingots = AEItemKey.of(Items.IRON_INGOT);
        var blocks = AEItemKey.of(Items.IRON_BLOCK);
        var available = Map.of(ingots, CraftingQuantity.of(8));
        var recipe = new WorkbenchRecipe<>("blocks", blocks, CraftingQuantity.one(),
                Map.of(ingots, CraftingQuantity.of(9)), true);

        PlanningFallback missing = assertThrows(PlanningFallback.class,
                () -> DysonWorkbenchBatchExecutor.planNewOutput(blocks, CraftingQuantity.one(), available,
                        key -> key.equals(blocks) ? List.of(recipe) : List.of()));
        PlanningFallback noRecipe = assertThrows(PlanningFallback.class,
                () -> DysonWorkbenchBatchExecutor.planNewOutput(blocks, CraftingQuantity.one(), available,
                        key -> List.of()));

        assertEquals("inputs", DysonWorkbenchBatchExecutor.planningFailureStatus(missing));
        assertEquals("recipe", DysonWorkbenchBatchExecutor.planningFailureStatus(noRecipe));
        assertEquals(Map.of(ingots, CraftingQuantity.of(8)), available);
    }

    @Test
    void newOutputPlanUsesMountedBigNumberInputsAcrossTwoRecipeLayers() {
        var fixture = new DysonBatchTestSupport.Grid();
        var inventory = cell();
        var nuggets = AEItemKey.of(Items.IRON_NUGGET);
        var ingots = AEItemKey.of(Items.IRON_INGOT);
        var blocks = AEItemKey.of(Items.IRON_BLOCK);
        CraftingQuantity stock = BatchQuantityInput.parse("9E20");
        CraftingQuantity requested = CraftingQuantity.of(1_000_000_000_000_000_000L);
        CraftingQuantity debit = requested.multiply(CraftingQuantity.of(81));
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(nuggets.getId(), stock.toFluxValue())));
        fixture.mount(new DriveWatcher(inventory, () -> {}), 0);
        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
        assertEquals(stock, snapshot.available().get(nuggets));
        assertTrue(debit.compareTo(CraftingQuantity.of(Long.MAX_VALUE)) > 0);
        Map<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> recipes = Map.of(
                ingots, List.of(new WorkbenchRecipe<>("ingots", ingots, CraftingQuantity.one(),
                        Map.of(nuggets, CraftingQuantity.of(9)), true)),
                blocks, List.of(new WorkbenchRecipe<>("blocks", blocks, CraftingQuantity.one(),
                        Map.of(ingots, CraftingQuantity.of(9)), true)));
        var plan = DysonWorkbenchBatchExecutor.planNewOutput(blocks, requested, snapshot.available(),
                key -> recipes.getOrDefault(key, List.of()));
        assertEquals(Map.of(nuggets, debit), plan.inputDebits());
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID request = UUID.randomUUID();

        assertEquals("committed", DysonWorkbenchBatchExecutor.executePrepared(
                fixture.grid, SOURCE, journal, owner, terminal, request, plan, snapshot).status());

        assertEquals(stock.subtract(debit), amount(inventory, nuggets.getId()));
        assertEquals(requested, amount(inventory, blocks.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, ingots.getId()));
        assertEquals(State.COMMITTED, journal.get(request).state());
        assertEquals("committed", DysonWorkbenchBatchExecutor.executePrepared(
                fixture.grid, SOURCE, journal, owner, terminal, request, plan, snapshot).status());
        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, journal, request);
        assertEquals(stock.subtract(debit), amount(inventory, nuggets.getId()));
        assertEquals(requested, amount(inventory, blocks.getId()));
    }

    @Test
    void independentBatchRequestConsumesIronNuggetsAndDeliversOnlyTwoIronBlocks() {
        var fixture = new DysonBatchTestSupport.Grid();
        var inventory = cell();
        var nuggets = AEItemKey.of(Items.IRON_NUGGET);
        var ingots = AEItemKey.of(Items.IRON_INGOT);
        var blocks = AEItemKey.of(Items.IRON_BLOCK);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(
                nuggets.getId(), CraftingQuantity.of(162).toFluxValue())));
        fixture.mount(new DriveWatcher(inventory, () -> {}), 0);
        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
        Map<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> recipes = Map.of(
                ingots, List.of(new WorkbenchRecipe<>("iron_ingots", ingots, CraftingQuantity.one(),
                        Map.of(nuggets, CraftingQuantity.of(9)), true)),
                blocks, List.of(new WorkbenchRecipe<>("iron_block", blocks, CraftingQuantity.one(),
                        Map.of(ingots, CraftingQuantity.of(9)), true)));
        var plan = DysonWorkbenchBatchExecutor.planNewOutput(blocks, CraftingQuantity.of(2),
                snapshot.available(), key -> recipes.getOrDefault(key, List.of()));

        assertEquals(Map.of(nuggets, CraftingQuantity.of(162)), plan.inputDebits());
        assertEquals(Map.of(blocks, CraftingQuantity.of(2)), plan.finalOutputs());
        assertFalse(plan.finalOutputs().containsKey(ingots));

        var journal = new DysonBatchRequestSavedData();
        var result = DysonWorkbenchBatchExecutor.executePrepared(fixture.grid, SOURCE, journal,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), plan, snapshot);

        assertEquals("committed", result.status());
        assertEquals(CraftingQuantity.zero(), amount(inventory, nuggets.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, ingots.getId()));
        assertEquals(CraftingQuantity.of(2), amount(inventory, blocks.getId()));
        assertEquals(State.COMMITTED, journal.get(result.requestId()).state());
    }

    @Test
    void preparedSnapshotCannotSpendRemovedCorruptOrSummarizedIngredients() {
        for (int scenario = 0; scenario < 3; scenario++) {
            var fixture = new DysonBatchTestSupport.Grid();
            ItemStack stack = new ItemStack(Items.STONE);
            var inventory = cell(stack);
            var nuggets = AEItemKey.of(Items.IRON_NUGGET);
            var ingots = AEItemKey.of(Items.IRON_INGOT);
            var blocks = AEItemKey.of(Items.IRON_BLOCK);
            assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                    Map.of(nuggets.getId(), CraftingQuantity.of(162).toFluxValue())));
            fixture.mount(new DriveWatcher(inventory, () -> {}), 0);
            var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
            Map<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> recipes = Map.of(
                    ingots, List.of(new WorkbenchRecipe<>("ingots", ingots, CraftingQuantity.one(),
                            Map.of(nuggets, CraftingQuantity.of(9)), true)),
                    blocks, List.of(new WorkbenchRecipe<>("blocks", blocks, CraftingQuantity.one(),
                            Map.of(ingots, CraftingQuantity.of(9)), true)));
            var plan = DysonWorkbenchBatchExecutor.planNewOutput(blocks, CraftingQuantity.of(2),
                    snapshot.available(), key -> recipes.getOrDefault(key, List.of()));
            CompoundTag current = stack.get(DysonBatchTestSupport.CONTENTS);
            if (scenario == 0) {
                DysonStorageCellInventory.saveEntries(current,
                        Map.of(nuggets.getId(), CraftingQuantity.of(80).toFluxValue()));
            } else if (scenario == 1) {
                current.getList("entries", net.minecraft.nbt.Tag.TAG_COMPOUND)
                        .getCompound(0).putString("amount", "broken quantity");
            } else {
                current.remove("entries");
                current.putBoolean("networkSummary", true);
            }
            CompoundTag beforeCommit = current.copy();
            var journal = new DysonBatchRequestSavedData();
            UUID request = UUID.randomUUID();

            var result = DysonWorkbenchBatchExecutor.executePrepared(fixture.grid, SOURCE, journal,
                    UUID.randomUUID(), UUID.randomUUID(), request, plan, snapshot);

            assertEquals("inputs", result.status());
            assertNull(journal.get(request));
            assertEquals(CraftingQuantity.zero(), amount(inventory, blocks.getId()));
            assertEquals(beforeCommit, stack.get(DysonBatchTestSupport.CONTENTS));
        }
    }

    @Test
    void independentBatchRequestAggregatesSharedIntermediateDemandAcrossParallelBranches() {
        var fixture = new DysonBatchTestSupport.Grid();
        var inventory = cell();
        var nuggets = AEItemKey.of(Items.IRON_NUGGET);
        var ingots = AEItemKey.of(Items.IRON_INGOT);
        var ironBlocks = AEItemKey.of(Items.IRON_BLOCK);
        var output = AEItemKey.of(Items.DIAMOND_BLOCK);
        CraftingQuantity requested = CraftingQuantity.of(20);
        CraftingQuantity nuggetDebit = CraftingQuantity.of(3420);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(
                nuggets.getId(), nuggetDebit.toFluxValue())));
        fixture.mount(new DriveWatcher(inventory, () -> {}), 0);
        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
        Map<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> recipes = Map.of(
                output, List.of(new WorkbenchRecipe<>("target", output, CraftingQuantity.one(),
                        Map.of(ironBlocks, CraftingQuantity.of(2), ingots, CraftingQuantity.one()), true)),
                ironBlocks, List.of(new WorkbenchRecipe<>("blocks", ironBlocks, CraftingQuantity.one(),
                        Map.of(ingots, CraftingQuantity.of(9)), true)),
                ingots, List.of(new WorkbenchRecipe<>("ingots", ingots, CraftingQuantity.one(),
                        Map.of(nuggets, CraftingQuantity.of(9)), true)));

        var plan = DysonWorkbenchBatchExecutor.planNewOutput(output, requested,
                snapshot.available(), key -> recipes.getOrDefault(key, List.of()));

        assertEquals(nuggetDebit, plan.inputDebits().get(nuggets));
        assertEquals(CraftingQuantity.of(20), plan.recipeOperations().get("target"));
        assertEquals(CraftingQuantity.of(40), plan.recipeOperations().get("blocks"));
        assertEquals(CraftingQuantity.of(380), plan.recipeOperations().get("ingots"));
        assertEquals(Map.of(output, requested), plan.finalOutputs());

        var journal = new DysonBatchRequestSavedData();
        var result = DysonWorkbenchBatchExecutor.executePrepared(fixture.grid, SOURCE, journal,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), plan, snapshot);

        assertEquals("committed", result.status());
        assertEquals(CraftingQuantity.zero(), amount(inventory, nuggets.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, ingots.getId()));
        assertEquals(CraftingQuantity.zero(), amount(inventory, ironBlocks.getId()));
        assertEquals(requested, amount(inventory, output.getId()));
        assertEquals(State.COMMITTED, journal.get(result.requestId()).state());
    }

    @Test
    void newOutputRequestAddsRequestedAmountToExistingTargetStock() {
        var fixture = new DysonBatchTestSupport.Grid();
        var inventory = cell();
        var ingots = AEItemKey.of(Items.IRON_INGOT);
        var blocks = AEItemKey.of(Items.IRON_BLOCK);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(
                ingots.getId(), CraftingQuantity.of(200).toFluxValue(),
                blocks.getId(), CraftingQuantity.of(20).toFluxValue())));
        fixture.mount(new DriveWatcher(inventory, () -> {}), 0);
        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
        var recipe = new WorkbenchRecipe<>("blocks", blocks, CraftingQuantity.one(),
                Map.of(ingots, CraftingQuantity.of(9)), true);
        var plan = DysonWorkbenchBatchExecutor.planNewOutput(blocks, CraftingQuantity.of(12),
                snapshot.available(), key -> key.equals(blocks) ? List.of(recipe) : List.of());
        var journal = new DysonBatchRequestSavedData();

        assertEquals("committed", DysonWorkbenchBatchExecutor.executePrepared(fixture.grid, SOURCE,
                journal, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), plan, snapshot).status());

        assertEquals(CraftingQuantity.of(32), amount(inventory, blocks.getId()));
        assertEquals(CraftingQuantity.of(92), amount(inventory, ingots.getId()));
    }

    @Test
    void samePriorityPrefersMountedCellWithExistingHugeStock() {
        var fixture = new DysonBatchTestSupport.Grid();
        var empty = cell();
        var stocked = cell();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        assertTrue(stocked.tryApplyExactTransaction(Map.of(), Map.of(OUTPUT, huge.toFluxValue())));
        fixture.mount(new DriveWatcher(empty, () -> {}), 10);
        fixture.mount(new DriveWatcher(stocked, () -> {}), 10);
        var journal = new DysonBatchRequestSavedData();
        UUID id = outputRequest(journal, OUTPUT, CraftingQuantity.one());

        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, journal, id);

        assertEquals(CraftingQuantity.zero(), amount(empty, OUTPUT));
        assertEquals(huge, amount(stocked, OUTPUT));
        assertEquals(State.COMMITTED, journal.get(id).state());
    }

    @Test
    void deliversLayeredOutputThroughOneExactTransaction() {
        var fixture = new DysonBatchTestSupport.Grid();
        var destination = cell();
        fixture.mount(new DriveWatcher(destination, () -> {}), 10);
        var journal = new DysonBatchRequestSavedData();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        UUID id = outputRequest(journal, OUTPUT, huge);

        assertEquals("committed", DysonWorkbenchBatchExecutor.deliver(
                fixture.grid, SOURCE, journal, id).status());
        assertEquals(huge, amount(destination, OUTPUT));
        assertEquals(1, journal.get(id).operation());
        assertTrue(journal.get(id).remaining().isEmpty());
        assertEquals("committed", DysonWorkbenchBatchExecutor.deliver(
                fixture.grid, SOURCE, journal, id).status());
        assertEquals(huge, amount(destination, OUTPUT));
    }

    @Test
    void finiteOutputHonorsOrdinaryStoragePriorityBeforeExactStorage() {
        var fixture = new DysonBatchTestSupport.Grid();
        var exact = cell();
        var ordinary = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_BLOCK), 5L, 0L);
        fixture.mount(exact, 1);
        fixture.mount(ordinary, 20);
        var journal = new DysonBatchRequestSavedData();
        UUID id = outputRequest(journal, OUTPUT, CraftingQuantity.of(12));

        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, journal, id);

        assertEquals(5L, ordinary.inserted);
        assertEquals(CraftingQuantity.of(7), amount(exact, OUTPUT));
        assertEquals(State.COMMITTED, journal.get(id).state());
        assertEquals(2, journal.get(id).operation());
    }

    @Test
    void higherPriorityExactStorageReceivesFiniteOutputFirst() {
        var fixture = new DysonBatchTestSupport.Grid();
        var exact = cell();
        var ordinary = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_BLOCK), 64L, 0L);
        fixture.mount(ordinary, -1);
        fixture.mount(exact, 20);
        var journal = new DysonBatchRequestSavedData();
        UUID id = outputRequest(journal, OUTPUT, CraftingQuantity.of(12));

        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, journal, id);

        assertEquals(0L, ordinary.inserted);
        assertEquals(CraftingQuantity.of(12), amount(exact, OUTPUT));
    }

    @Test
    void skipsInsertionBlockedMountAndAcceptsOutputAfterThreeHundredTypes() {
        var fixture = new DysonBatchTestSupport.Grid();
        var full = cell();
        var entries = new LinkedHashMap<ResourceLocation, sonar.fluxnetworks.api.energy.BigNumber>();
        for (int index = 0; index < 300; index++) {
            entries.put(ResourceLocation.parse("test:item_" + index), CraftingQuantity.one().toFluxValue());
        }
        assertTrue(full.tryApplyExactTransaction(Map.of(), entries));
        var blocked = new DriveWatcher(cell(), () -> {});
        blocked.setAllowInsertion(false);
        var accepting = cell();
        fixture.mount(blocked, 30);
        fixture.mount(full, 20);
        fixture.mount(accepting, -10);
        var journal = new DysonBatchRequestSavedData();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        UUID id = outputRequest(journal, OUTPUT, huge);

        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, journal, id);

        assertEquals(huge, amount(full, OUTPUT));
        assertEquals(301, full.getStoredTypeCount());
        assertEquals(CraftingQuantity.zero(), amount(accepting, OUTPUT));
        assertEquals(1, journal.get(id).operation());
    }

    @Test
    void neverFeedsAHugePendingOutputToRepeatedLongWindows() {
        var fixture = new DysonBatchTestSupport.Grid();
        var ordinary = new DysonBatchTestSupport.Ordinary(
                AEItemKey.of(Items.IRON_BLOCK), Long.MAX_VALUE, 0L);
        fixture.mount(ordinary, 100);
        var journal = new DysonBatchRequestSavedData();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        UUID id = outputRequest(journal, OUTPUT, huge);

        for (int attempt = 0; attempt < 3; attempt++) {
            assertEquals("pending", DysonWorkbenchBatchExecutor.deliver(
                    fixture.grid, SOURCE, journal, id).status());
        }
        assertEquals(huge, journal.get(id).remaining().get(OUTPUT));
        assertEquals(0, journal.get(id).operation());
        assertEquals(0, ordinary.insertCalls);

        var exact = cell();
        fixture.mount(exact, -10);
        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, journal, id);
        assertEquals(huge, amount(exact, OUTPUT));
        assertEquals(0, ordinary.insertCalls);
    }

    @Test
    void choosesNewCurrentMountAfterDisconnectAndJournalReload() {
        var fixture = new DysonBatchTestSupport.Grid();
        var removed = cell();
        fixture.mount(removed, 10);
        fixture.active = false;
        var journal = new DysonBatchRequestSavedData();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        UUID id = outputRequest(journal, OUTPUT, huge);
        assertEquals("pending", DysonWorkbenchBatchExecutor.deliver(
                fixture.grid, SOURCE, journal, id).status());

        var restored = DysonBatchRequestSavedData.load(journal.save(new CompoundTag(), null), null);
        var current = cell();
        fixture.mounts.clear();
        fixture.mount(current, 0);
        fixture.active = true;
        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, restored, id);

        assertEquals(huge, amount(current, OUTPUT));
        assertEquals(CraftingQuantity.zero(), amount(removed, OUTPUT));
        assertEquals(State.COMMITTED, restored.get(id).state());
    }

    @Test
    void resolvesPersistedCreditReceiptAfterCellMovesWithoutCreditingTwice() {
        var stack = new ItemStack(Items.STONE);
        var original = cell(stack);
        var journal = new DysonBatchRequestSavedData();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        UUID id = outputRequest(journal, OUTPUT, huge);
        var originalCell = new DysonNetworkBatchSources.Cell(original, original, 10);
        Transfer transfer = new Transfer(UUID.randomUUID(), originalCell.locator(), OUTPUT, huge, false);
        journal.put(journal.get(id).start(transfer));
        assertTrue(original.tryApplyExactTransaction(transfer.id(), Map.of(), Map.of(OUTPUT, huge.toFluxValue())));

        var reloaded = cell(stack.copy());
        var restored = DysonBatchRequestSavedData.load(journal.save(new CompoundTag(), null), null);
        var fixture = new DysonBatchTestSupport.Grid();
        fixture.mount(new DriveWatcher(reloaded, () -> {}), -100);
        assertEquals(original.batchIdentity(), reloaded.batchIdentity());
        assertTrue(DysonWorkbenchBatchExecutor.recoverInFlight(fixture.grid, SOURCE, restored, id));
        assertTrue(DysonWorkbenchBatchExecutor.recoverInFlight(fixture.grid, SOURCE, restored, id));
        DysonWorkbenchBatchExecutor.deliver(fixture.grid, SOURCE, restored, id);

        assertEquals(huge, amount(reloaded, OUTPUT));
        assertEquals(State.COMMITTED, restored.get(id).state());
        assertEquals(1, restored.get(id).operation());
    }

    @Test
    void doesNotReplayInFlightCreditOnReplacementCell() {
        var old = cell();
        var replacement = cell();
        var journal = new DysonBatchRequestSavedData();
        UUID id = outputRequest(journal, OUTPUT, CraftingQuantity.of(12));
        journal.put(journal.get(id).start(new Transfer(UUID.randomUUID(),
                new DysonNetworkBatchSources.Cell(old, old, 0).locator(), OUTPUT, CraftingQuantity.of(12), false)));
        var fixture = new DysonBatchTestSupport.Grid();
        fixture.mount(replacement, 0);

        assertNotEquals(old.batchIdentity(), replacement.batchIdentity());
        assertFalse(DysonWorkbenchBatchExecutor.recoverInFlight(fixture.grid, SOURCE, journal, id));
        assertEquals(CraftingQuantity.zero(), amount(replacement, OUTPUT));
        assertTrue(journal.get(id).inFlight() != null);
    }

    @Test
    void ordinaryOrLegacyPositionalInFlightTransfersRequireReview() {
        for (String locator : new String[]{"", "minecraft:overworld/42/0"}) {
            var fixture = new DysonBatchTestSupport.Grid();
            var journal = new DysonBatchRequestSavedData();
            UUID id = outputRequest(journal, OUTPUT, CraftingQuantity.of(12));
            journal.put(journal.get(id).start(new Transfer(UUID.randomUUID(), locator,
                    OUTPUT, CraftingQuantity.of(12), false)));

            assertFalse(DysonWorkbenchBatchExecutor.recoverInFlight(fixture.grid, SOURCE, journal, id));
            assertEquals(State.NEEDS_REVIEW, journal.get(id).state());
            assertEquals(CraftingQuantity.of(12), journal.get(id).remaining().get(OUTPUT));
        }
    }

    @Test
    void sumsOrdinarySourcesAboveLongWithoutAggregatedCounterOverflow() {
        var fixture = new DysonBatchTestSupport.Grid();
        AEItemKey key = AEItemKey.of(Items.IRON_INGOT);
        fixture.mount(new DysonBatchTestSupport.Ordinary(key, 0L, Long.MAX_VALUE), 10);
        fixture.mount(new DysonBatchTestSupport.Ordinary(key, 0L, Long.MAX_VALUE), -10);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(CraftingQuantity.of(Long.MAX_VALUE).multiply(CraftingQuantity.of(2)),
                snapshot.available().get(key));
        assertEquals(2, snapshot.sources().get(key).size());
    }
}
