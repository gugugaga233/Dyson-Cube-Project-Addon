package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.config.Actionable;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonStorageCellInventoryTest {
    @Test
    void acceptsOrdinaryStackWhenFluxPrecisionAbsorbsCellCredit() {
        ResourceLocation storedId = ResourceLocation.parse("minecraft:iron_ingot");
        BigNumber storedAmount = BigNumber.scientific("1", "100000000000");
        CompoundTag contents = new CompoundTag();
        DysonStorageCellInventory.saveEntries(contents, Map.of(storedId, storedAmount));
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        DysonStorageCellInventory inventory = new DysonStorageCellInventory(stack, null,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        AEItemKey insertedKey = AEItemKey.of(Items.IRON_INGOT);

        assertEquals(64L, inventory.insert(insertedKey, 64L, Actionable.SIMULATE,
                DysonBatchTestSupport.SOURCE));
        assertEquals(0, storedAmount.compareTo(inventory.exactEntries().getFirst().amount()));
        assertEquals(64L, inventory.insert(insertedKey, 64L, Actionable.MODULATE,
                DysonBatchTestSupport.SOURCE));

        Map<ResourceLocation, BigNumber> persisted = new LinkedHashMap<>();
        DysonStorageCellInventory.loadEntries(
                stack.getOrDefault(DysonBatchTestSupport.CONTENTS, new CompoundTag()), persisted);
        assertEquals(0, storedAmount.compareTo(persisted.get(storedId)));
    }

    @Test
    void ordinaryStackInsertionIntoFortyOneDigitBalanceRemainsVisible() {
        ResourceLocation storedId = ResourceLocation.parse("minecraft:iron_ingot");
        BigNumber storedAmount = BigNumber.scientific("1", "41");
        CompoundTag contents = new CompoundTag();
        DysonStorageCellInventory.saveEntries(contents, Map.of(storedId, storedAmount));
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        DysonStorageCellInventory inventory = new DysonStorageCellInventory(stack, null,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);

        assertEquals(64L, inventory.insert(AEItemKey.of(Items.IRON_INGOT), 64L,
                Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
        assertTrue(inventory.exactEntries().getFirst().amount().compareTo(storedAmount) > 0);
    }

    @Test
    void singleTransferProbeMatchesFullValidationWithoutChangingStoredValues() {
        ResourceLocation existing = ResourceLocation.parse("test:existing");
        ResourceLocation missing = ResourceLocation.parse("test:missing");
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        Map<ResourceLocation, BigNumber> full = new LinkedHashMap<>();
        full.put(existing, huge);
        for (int index = 1; index < 300; index++) {
            full.put(ResourceLocation.parse("test:resource_" + index), BigNumber.valueOf(index));
        }
        for (Map<ResourceLocation, BigNumber> entries : java.util.List.of(
                Map.<ResourceLocation, BigNumber>of(),
                Map.of(existing, BigNumber.valueOf(8L)), full)) {
            for (ResourceLocation id : java.util.List.of(existing, missing)) {
                for (BigNumber amount : java.util.List.of(BigNumber.valueOf(-1L),
                        BigNumber.valueOf(0L), BigNumber.valueOf(1L),
                        BigNumber.valueOf(9L), huge)) {
                    for (boolean debit : new boolean[] {true, false}) {
                        Map<ResourceLocation, BigNumber> values = Map.of(id, amount);
                        boolean expected = DysonStorageCellInventory.calculateTransactionResult(entries,
                                debit ? values : Map.of(), debit ? Map.of() : values) != null;
                        assertEquals(expected, DysonStorageCellInventory.canApplySingleExactTransfer(
                                entries, id, amount, debit), id + ":" + amount + ":" + debit);
                    }
                }
            }
        }
        assertEquals(300, full.size());
        assertEquals(0, BigNumber.scientific("1", "100000000000").compareTo(huge));
        assertFalse(DysonStorageCellInventory.canApplySingleExactTransfer(full, null, huge, true));
        assertFalse(DysonStorageCellInventory.canApplySingleExactTransfer(full, existing, null, false));
    }

    @Test
    void bulkItemAmountAboveLongMaxSurvivesCellNbtAndTooltipDisplay() {
        ResourceLocation diamond = ResourceLocation.parse("minecraft:diamond");
        BigNumber amount = BigNumber.scientific("1", "100");
        BigNumber afterInsert = DysonStorageCellInventory.nextStoredAmount(
                BigNumber.valueOf(Long.MAX_VALUE), amount);
        assertNotNull(afterInsert);
        assertTrue(afterInsert.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);

        CompoundTag savedCell = new CompoundTag();
        DysonStorageCellInventory.saveEntries(savedCell, Map.of(diamond, amount));
        Map<ResourceLocation, BigNumber> loadedEntries = new LinkedHashMap<>();
        DysonStorageCellInventory.loadEntries(savedCell, loadedEntries);
        BigNumber loadedTotal = DysonStorageCellInventory.sumAmounts(loadedEntries);

        assertEquals(1, loadedEntries.size());
        assertEquals(0, amount.compareTo(loadedEntries.get(diamond)));
        assertEquals(NumberUtils.getCompactBigNumber(amount),
                DysonStorageCellInventory.formatTotalDisplay(loadedTotal));
        assertTrue(loadedTotal.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
    }

    @Test
    void aeKeyCounterShowsFiniteLongWindowWithoutCappingStoredBulkAmount() {
        BigNumber amount = BigNumber.scientific("1", "100");
        KeyCounter counter = new KeyCounter();
        counter.add(AEItemKey.of(Items.DIAMOND), DysonStorageCellInventory.aeViewAmount(amount));

        assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW,
                counter.get(AEItemKey.of(Items.DIAMOND)));
        assertTrue(amount.compareTo(BigNumber.valueOf(counter.get(AEItemKey.of(Items.DIAMOND)))) > 0);
    }

    @Test
    void exactEntryAmountIsDefensiveAgainstMutableBigNumbers() {
        ResourceLocation id = ResourceLocation.parse("minecraft:iron_ingot");
        sonar.fluxnetworks.api.energy.BigNumber original =
                sonar.fluxnetworks.api.energy.BigNumber.valueOf(4L);
        DysonStorageCellInventory.ExactEntry entry =
                new DysonStorageCellInventory.ExactEntry(id, original);

        sonar.fluxnetworks.api.energy.BigNumber returned = entry.amount();
        returned.add(sonar.fluxnetworks.api.energy.BigNumber.valueOf(8L));

        assertEquals(0, original.compareTo(sonar.fluxnetworks.api.energy.BigNumber.valueOf(4L)));
        assertEquals(0, entry.amount().compareTo(sonar.fluxnetworks.api.energy.BigNumber.valueOf(4L)));
    }

    @Test
    void keepsInMemoryTransactionIdsWhenMergingStoredCellState() {
        UUID storedId = UUID.randomUUID();
        UUID inMemoryId = UUID.randomUUID();
        ListTag storedTransactions = new ListTag();
        storedTransactions.add(StringTag.valueOf(storedId.toString()));
        CompoundTag stored = new CompoundTag();
        stored.put("transactions", storedTransactions);

        Set<UUID> merged = DysonStorageCellInventory.mergeTransactions(
                new LinkedHashSet<>(Set.of(inMemoryId)), stored);

        assertTrue(merged.contains(storedId));
        assertTrue(merged.contains(inMemoryId));
    }

    @Test
    void protectionMarkerDoesNotPretendAnUnappliedTransactionAlreadyRan() {
        UUID unresolved = UUID.randomUUID();
        CompoundTag stored = new CompoundTag();
        ListTag protectedIds = new ListTag();
        protectedIds.add(StringTag.valueOf(unresolved.toString()));
        stored.put("protectedTransactions", protectedIds);

        Set<UUID> applied = DysonStorageCellInventory.mergeTransactions(
                new LinkedHashSet<>(), stored, Set.of(unresolved));

        assertFalse(applied.contains(unresolved));
    }

    @Test
    void retainsAnOldReceiptWhileItsBatchTransferIsStillInFlight() {
        Set<UUID> applied = new LinkedHashSet<>();
        UUID unresolved = UUID.randomUUID();
        applied.add(unresolved);
        for (int index = 0; index < 2_000; index++) applied.add(UUID.randomUUID());

        assertTrue(DysonStorageCellInventory.trimTransactions(applied, Set.of(unresolved)));
        assertEquals(1_025, applied.size());
        assertTrue(applied.contains(unresolved));
    }

    @Test
    void keepsAnInFlightReceiptAfterManyTransactionsAndSaveLoad() {
        UUID inFlight = UUID.randomUUID();
        Set<UUID> applied = new LinkedHashSet<>();
        applied.add(inFlight);
        for (int index = 0; index < 2_048; index++) applied.add(UUID.randomUUID());
        Set<UUID> protectedIds = Set.of(inFlight);

        assertTrue(DysonStorageCellInventory.trimTransactions(applied, protectedIds));
        assertEquals(1_025, applied.size());
        assertTrue(applied.contains(inFlight));

        CompoundTag stored = new CompoundTag();
        DysonStorageCellInventory.saveTransactions(stored, "transactions", applied);
        DysonStorageCellInventory.saveTransactions(stored, "protectedTransactions", protectedIds);
        Set<UUID> restoredApplied = DysonStorageCellInventory.loadTransactions(stored);
        Set<UUID> restoredProtected = DysonStorageCellInventory.loadTransactions(
                stored, "protectedTransactions");

        assertFalse(DysonStorageCellInventory.trimTransactions(restoredApplied, restoredProtected));
        assertEquals(1_025, restoredApplied.size());
        assertTrue(restoredApplied.contains(inFlight));
    }

    @Test
    void keepsARecentReceiptWindowAndPrunesOnlyUnprotectedEntries() {
        Set<UUID> applied = new LinkedHashSet<>();
        UUID settled = UUID.randomUUID();
        UUID unresolved = UUID.randomUUID();
        applied.add(settled);
        applied.add(unresolved);

        assertFalse(DysonStorageCellInventory.trimTransactions(applied, Set.of(unresolved)));
        assertEquals(2, applied.size());
        assertTrue(applied.contains(settled));
        assertTrue(applied.contains(unresolved));
    }

    @Test
    void preservesProtectedAppliedReceiptsAcrossNbtRoundTripAndMoreThanWindowSize() {
        UUID unresolved = UUID.randomUUID();
        Set<UUID> applied = new LinkedHashSet<>();
        applied.add(unresolved);
        for (int index = 0; index < 2_000; index++) applied.add(UUID.randomUUID());
        Set<UUID> protectedIds = Set.of(unresolved);
        CompoundTag serialized = new CompoundTag();

        DysonStorageCellInventory.saveTransactions(serialized, "transactions", applied);
        DysonStorageCellInventory.saveTransactions(serialized, "protectedTransactions", protectedIds);

        Set<UUID> restoredProtected = DysonStorageCellInventory.loadTransactions(
                serialized, "protectedTransactions");
        Set<UUID> restoredApplied = DysonStorageCellInventory.loadTransactions(serialized);
        assertTrue(restoredApplied.contains(unresolved));
        assertTrue(DysonStorageCellInventory.trimTransactions(restoredApplied, restoredProtected));
        assertEquals(1_025, restoredApplied.size());
        assertTrue(restoredApplied.contains(unresolved));
    }

    @Test
    void unresolvedProtectionMarkerSurvivesNbtWithoutClaimingTransactionWasApplied() {
        UUID unresolved = UUID.randomUUID();
        CompoundTag serialized = new CompoundTag();
        DysonStorageCellInventory.saveTransactions(serialized, "transactions", Set.of());
        DysonStorageCellInventory.saveTransactions(serialized, "protectedTransactions", Set.of(unresolved));

        Set<UUID> restoredApplied = DysonStorageCellInventory.loadTransactions(serialized);
        Set<UUID> restoredProtected = DysonStorageCellInventory.loadTransactions(
                serialized, "protectedTransactions");

        assertTrue(restoredApplied.isEmpty());
        assertEquals(Set.of(unresolved), restoredProtected);
    }

    @Test
    void acceptsBatchWhenFluxPrecisionSwallowsDebit() {
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000"));

        Map<ResourceLocation, sonar.fluxnetworks.api.energy.BigNumber> result =
                DysonStorageCellInventory.calculateTransactionResult(
                        Map.of(input, huge.toFluxValue()),
                        Map.of(input, CraftingQuantity.one().toFluxValue()),
                        Map.of(output, CraftingQuantity.one().toFluxValue()));

        assertNotNull(result);
        assertEquals(0, huge.toFluxValue().compareTo(result.get(input)));
        assertEquals(0, CraftingQuantity.one().toFluxValue().compareTo(result.get(output)));
    }

    @Test
    void stillRejectsInsufficientInputsBeforeCreditingOutputs() {
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        assertNull(DysonStorageCellInventory.calculateTransactionResult(
                Map.of(input, CraftingQuantity.of(8).toFluxValue()),
                Map.of(input, CraftingQuantity.of(9).toFluxValue()),
                Map.of(output, CraftingQuantity.one().toFluxValue())));
    }

    @Test
    void acceptsAbsorbedDebitOrCreditWithoutMutatingArguments() {
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000"));
        var before = Map.of(input, huge.toFluxValue(), output, huge.toFluxValue());
        var swallowedDebit = DysonStorageCellInventory.calculateTransactionResult(before,
                Map.of(input, CraftingQuantity.one().toFluxValue()),
                Map.of(output, CraftingQuantity.one().toFluxValue()));
        assertNotNull(swallowedDebit);
        assertEquals(0, huge.toFluxValue().compareTo(swallowedDebit.get(input)));
        assertEquals(0, huge.toFluxValue().compareTo(swallowedDebit.get(output)));

        var swallowedCredit = DysonStorageCellInventory.calculateTransactionResult(
                Map.of(input, CraftingQuantity.of(2).toFluxValue(), output, huge.toFluxValue()),
                Map.of(input, CraftingQuantity.one().toFluxValue()),
                Map.of(output, CraftingQuantity.one().toFluxValue()));
        assertNotNull(swallowedCredit);
        assertEquals(0, CraftingQuantity.one().toFluxValue().compareTo(swallowedCredit.get(input)));
        assertEquals(0, huge.toFluxValue().compareTo(swallowedCredit.get(output)));
        assertEquals(0, huge.toFluxValue().compareTo(before.get(input)));
        assertEquals(0, huge.toFluxValue().compareTo(before.get(output)));
    }

    @Test
    void absorbedCreditAllowsNewTypesBeyondTheFormerCapacity() {
        ResourceLocation existing = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation newType = ResourceLocation.parse("minecraft:iron_block");
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000"));
        Map<ResourceLocation, sonar.fluxnetworks.api.energy.BigNumber> full = new LinkedHashMap<>();
        full.put(existing, huge.toFluxValue());
        for (int index = 1; index < 300; index++) {
            full.put(ResourceLocation.parse("test:resource_" + index), CraftingQuantity.one().toFluxValue());
        }

        var accepted = DysonStorageCellInventory.calculateTransactionResult(
                full, Map.of(), Map.of(existing, CraftingQuantity.one().toFluxValue()));

        assertNotNull(accepted);
        assertEquals(300, accepted.size());
        assertEquals(0, huge.toFluxValue().compareTo(accepted.get(existing)));
        var extended = DysonStorageCellInventory.calculateTransactionResult(
                full, Map.of(), Map.of(newType, CraftingQuantity.one().toFluxValue()));
        assertNotNull(extended);
        assertEquals(301, extended.size());
        assertEquals(300, full.size());
    }

    @Test
    void rejectedLaterDebitLeavesEarlierInputsUnchanged() {
        ResourceLocation first = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation second = ResourceLocation.parse("minecraft:gold_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        var before = Map.of(first, CraftingQuantity.of(8).toFluxValue(),
                second, CraftingQuantity.one().toFluxValue());
        Map<ResourceLocation, sonar.fluxnetworks.api.energy.BigNumber> debits = new LinkedHashMap<>();
        debits.put(first, CraftingQuantity.of(8).toFluxValue());
        debits.put(second, CraftingQuantity.of(2).toFluxValue());

        assertNull(DysonStorageCellInventory.calculateTransactionResult(before, debits,
                Map.of(output, CraftingQuantity.one().toFluxValue())));
        assertEquals(0, CraftingQuantity.of(8).toFluxValue().compareTo(before.get(first)));
        assertEquals(0, CraftingQuantity.one().toFluxValue().compareTo(before.get(second)));
    }
}
