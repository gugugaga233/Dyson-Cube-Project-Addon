package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.cell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchSourceAllocator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingPlanSession;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlanner;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class DysonBatchStorageAccessTest {
    @Test
    void clearsDedicatedProbeWhenMountedStorageThrows() {
        var inventory = cell();
        AEItemKey key = AEItemKey.of(Items.IRON_INGOT);
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(key.getId(), huge.toFluxValue())));
        var wrapper = new DriveWatcher(inventory, () -> {}) {
            @Override
            public long extract(appeng.api.stacks.AEKey what, long count, Actionable mode,
                                appeng.api.networking.security.IActionSource source) {
                throw new IllegalStateException("test mount unavailable");
            }
        };
        var mounted = new DysonNetworkBatchSources.Cell(inventory, wrapper, 0);

        assertThrows(IllegalStateException.class, () -> DysonBatchStorageAccess.canTransfer(
                mounted, key, CraftingQuantity.one(), true, SOURCE));
        assertThrows(IllegalStateException.class, () -> DysonBatchStorageAccess.canExtractSnapshot(
                mounted, inventory.readSnapshot(), key, CraftingQuantity.one(), SOURCE));
        assertEquals(1L, inventory.extract(key, 1L, Actionable.SIMULATE, SOURCE));
        assertEquals(huge, amount(inventory, key.getId()));
        assertTrue(inventory.tryApplyExactTransaction(
                Map.of(key.getId(), huge.toFluxValue()), Map.of()));
        assertEquals(0L, inventory.extract(key, 1L, Actionable.SIMULATE, SOURCE));
    }

    @Test
    void dedicatedProbeAllowsAbsorbedTransfersWithoutChangingOrdinarySimulation() {
        var inventory = cell();
        AEItemKey key = AEItemKey.of(Items.IRON_INGOT);
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(key.getId(), huge.toFluxValue())));
        var mounted = new DysonNetworkBatchSources.Cell(inventory, new DriveWatcher(inventory, () -> {}), 0);

        assertTrue(DysonBatchStorageAccess.canTransfer(mounted, key, CraftingQuantity.one(), true, SOURCE));
        assertTrue(DysonBatchStorageAccess.canTransfer(mounted, key, CraftingQuantity.one(), false, SOURCE));
        assertTrue(DysonBatchStorageAccess.canExtractSnapshot(
                mounted, inventory.readSnapshot(), key, CraftingQuantity.one(), SOURCE));
        assertEquals(huge, amount(inventory, key.getId()));
        assertEquals(1L, mounted.visible().extract(key, 1L, Actionable.SIMULATE, SOURCE));
        assertEquals(1L, mounted.visible().insert(key, 1L, Actionable.SIMULATE, SOURCE));
        assertEquals(huge, amount(inventory, key.getId()));
        UUID receipt = UUID.randomUUID();
        assertTrue(inventory.tryApplyExactTransaction(receipt,
                Map.of(key.getId(), CraftingQuantity.one().toFluxValue()), Map.of()));
        assertTrue(inventory.tryApplyExactTransaction(receipt,
                Map.of(key.getId(), CraftingQuantity.one().toFluxValue()), Map.of()));
        assertEquals(huge, amount(inventory, key.getId()));
        assertTrue(inventory.hasAppliedTransaction(receipt));
    }

    @Test
    void respectsMountedExtractionAndInsertionFilters() {
        var inventory = cell();
        AEItemKey key = AEItemKey.of(Items.IRON_INGOT);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(key.getId(), CraftingQuantity.of(9).toFluxValue())));
        var wrapper = new DriveWatcher(inventory, () -> {});
        var mounted = new DysonNetworkBatchSources.Cell(inventory, wrapper, 0);
        wrapper.setAllowExtraction(false);
        wrapper.setExtractFiltering(true, true);
        wrapper.setAllowInsertion(false);

        assertFalse(DysonBatchStorageAccess.canTransfer(mounted, key, CraftingQuantity.one(), true, SOURCE));
        assertFalse(DysonBatchStorageAccess.canTransfer(mounted, key, CraftingQuantity.one(), false, SOURCE));
        assertFalse(DysonBatchStorageAccess.canExtractSnapshot(
                mounted, inventory.readSnapshot(), key, CraftingQuantity.one(), SOURCE));
        assertEquals(CraftingQuantity.of(9), amount(inventory, key.getId()));
    }

    @Test
    void snapshotFromAnotherCellCannotAuthorizeMountedExtraction() {
        var first = cell();
        var second = cell();
        AEItemKey key = AEItemKey.of(Items.IRON_INGOT);
        assertTrue(first.tryApplyExactTransaction(Map.of(), Map.of(key.getId(), CraftingQuantity.of(9).toFluxValue())));
        var mounted = new DysonNetworkBatchSources.Cell(second, new DriveWatcher(second, () -> {}), 0);

        assertFalse(DysonBatchStorageAccess.canExtractSnapshot(
                mounted, first.readSnapshot(), key, CraftingQuantity.one(), SOURCE));
        assertEquals(CraftingQuantity.zero(), amount(second, key.getId()));
    }

    @Test
    void plansAndDebitsAnEntireLayeredRecipeChainWithoutNarrowingInputs() {
        var fixture = new DysonBatchTestSupport.Grid();
        var inventory = cell();
        AEItemKey raw = AEItemKey.of(Items.RAW_IRON);
        AEItemKey intermediate = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey output = AEItemKey.of(Items.IRON_BLOCK);
        CraftingQuantity requested = BatchQuantityInput.parse("1E(1E11)");
        CraftingQuantity stock = requested.multiply(CraftingQuantity.of(9));
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(raw.getId(), stock.toFluxValue())));
        fixture.mount(new DriveWatcher(inventory, () -> {}), 0);
        var recipes = Map.of(output, List.of(new WorkbenchRecipe<>("block", output, CraftingQuantity.one(),
                        Map.of(intermediate, CraftingQuantity.of(9)), true)),
                intermediate, List.of(new WorkbenchRecipe<>("ingot", intermediate, CraftingQuantity.of(9),
                        Map.of(raw, CraftingQuantity.one()), true)));
        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
        var plan = new WorkbenchBatchPlanner<AEItemKey>(key -> recipes.getOrDefault(key, List.of()))
                .plan(output, requested, snapshot.available(), new CraftingPlanSession<>(64, 5_000_000_000L)).compile();
        var allocation = BatchSourceAllocator.allocate(plan.inputDebits(), snapshot.sources()).orElseThrow();

        assertEquals(1, allocation.claims().size());
        var claim = allocation.claims().getFirst();
        assertEquals(requested, claim.amount());
        assertEquals(requested, plan.finalOutputs().get(output));
        assertTrue(claim.source().token().cell().inventory().tryApplyExactTransaction(UUID.randomUUID(),
                Map.of(raw.getId(), claim.amount().toFluxValue()), Map.of()));
        assertEquals(stock.subtract(requested), amount(inventory, raw.getId()));
        assertEquals(2, plan.recipeOperations().size());
    }

    @Test
    void rejectsActuallyInsufficientInputBeforeCreatingAnyCredit() {
        var inventory = cell();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(input, CraftingQuantity.of(8).toFluxValue())));

        assertFalse(inventory.tryApplyExactTransaction(UUID.randomUUID(),
                Map.of(input, CraftingQuantity.of(9).toFluxValue()),
                Map.of(output, CraftingQuantity.one().toFluxValue())));
        assertEquals(CraftingQuantity.of(8), amount(inventory, input));
        assertEquals(CraftingQuantity.zero(), amount(inventory, output));
    }
}
