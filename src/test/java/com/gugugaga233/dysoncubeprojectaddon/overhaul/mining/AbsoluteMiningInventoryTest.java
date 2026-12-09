package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class AbsoluteMiningInventoryTest {
    @Test
    void hugeOreAccumulationAndNbtRoundTripStayBounded() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (String exponent : new String[] {"10000", "100000", "1000000"}) {
                AbsoluteMiningInventory source = new AbsoluteMiningInventory();
                BigNumber startingAmount = BigNumber.scientific("1.23456789", exponent);
                source.addItem(new ItemStack(Items.IRON_INGOT), startingAmount);
                source.addItem(new ItemStack(Items.IRON_INGOT), BigNumber.valueOf(1));
                source.addFluid(new FluidStack(Fluids.WATER, 1), startingAmount);
                source.addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(1));

                AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
                restored.load(source.save());

                assertEquals(0, startingAmount.compareTo(restored.getItemAmount(0)));
                assertEquals(0, startingAmount.compareTo(restored.getFluidAmount(0)));
            }
        });
    }

    @Test
    void preservesScientificBigNumbersAcrossNbtRoundTrip() {
        AbsoluteMiningInventory source = new AbsoluteMiningInventory();
        BigNumber itemAmount = BigNumber.scientific("9", "1000000");
        BigNumber fluidAmount = BigNumber.scientific("7", "900000");
        source.addItem(new ItemStack(Items.IRON_INGOT), itemAmount);
        source.addFluid(new FluidStack(Fluids.WATER, 1), fluidAmount);

        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(source.save());

        assertEquals(0, itemAmount.compareTo(restored.getItemAmount(0)));
        assertEquals(0, fluidAmount.compareTo(restored.getFluidAmount(0)));
    }

    @Test
    void ordinaryHandlersExposeFiniteBatchesFromScientificLedger() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber initialItems = BigNumber.valueOf(1_000_000L);
        BigNumber initialFluid = BigNumber.valueOf(1_000_000L);
        inventory.addItem(new ItemStack(Items.GOLD_INGOT), initialItems);
        inventory.addFluid(new FluidStack(Fluids.LAVA, 1), initialFluid);

        ItemStack extracted = inventory.extractItem(0, 4096, false);
        FluidStack drained = inventory.drainFluid(0, Integer.MAX_VALUE, false);

        assertEquals(4096, extracted.getCount());
        assertEquals(1_000_000, drained.getAmount());
        BigNumber expectedItems = initialItems.deepCopy();
        expectedItems.extract(BigNumber.valueOf(4096));
        BigNumber expectedFluid = initialFluid.deepCopy();
        expectedFluid.extract(BigNumber.valueOf(Integer.MAX_VALUE));
        assertEquals(0, expectedItems.compareTo(inventory.getItemAmount(0)));
        assertEquals(0, expectedFluid.compareTo(inventory.getFluidAmount(0)));
    }

    @Test
    void exactExtractionUsesBigNumberWithoutExpansion() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber amount = BigNumber.scientific("3", "1000000");
        inventory.addItem(new ItemStack(Items.DIAMOND), amount);

        BigNumber extracted = inventory.extractItemExact(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.DIAMOND),
                BigNumber.scientific("2", "999999"), false);

        assertEquals(0, BigNumber.scientific("2", "999999").compareTo(extracted));
        assertEquals(0, BigNumber.scientific("2.8", "1000000")
                .compareTo(inventory.getItemAmount(0)));
    }

    @Test
    void finiteItemExtractionDoesNotReportSwallowedDelta() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber amount = BigNumber.scientific("1", "10000");
        inventory.addItem(new ItemStack(Items.DIAMOND), amount);

        assertEquals(0, inventory.extractItem(0, 64, true).getCount());
        assertEquals(0, inventory.extractItem(0, 64, false).getCount());
        assertEquals(0, amount.compareTo(inventory.getItemAmount(0)));
        assertEquals(0, inventory.quoteItem(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.DIAMOND), 64));
    }

    @Test
    void exactItemExtractionAcceptsSwallowedDelta() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber amount = BigNumber.scientific("1", "10000");
        inventory.addItem(new ItemStack(Items.DIAMOND), amount);
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.DIAMOND);

        assertEquals(0, BigNumber.valueOf(1).compareTo(
                inventory.extractItemExact(id, BigNumber.valueOf(1), true)));
        assertEquals(0, amount.compareTo(inventory.getItemAmount(id)));
        assertEquals(0, BigNumber.valueOf(1).compareTo(
                inventory.extractItemExact(id, BigNumber.valueOf(1), false)));
        assertEquals(0, amount.compareTo(inventory.getItemAmount(id)));
    }

    @Test
    void exactFluidExtractionAcceptsAbsorptionAcrossSaveAndRestore() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), amount);
        var id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(Fluids.WATER);
        BigNumber requested = BigNumber.valueOf(250);

        assertEquals(0, requested.compareTo(inventory.extractFluidExact(id, requested, true)));
        assertEquals(0, amount.compareTo(inventory.getFluidAmount(id)));
        assertEquals(0, requested.compareTo(inventory.extractFluidExact(id, requested, false)));

        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(inventory.save());
        assertEquals(0, amount.compareTo(restored.getFluidAmount(id)));
        assertEquals(0, requested.compareTo(restored.extractFluidExact(id, requested, false)));
        assertEquals(0, amount.compareTo(restored.getFluidAmount(id)));
        assertEquals(0, BigNumber.valueOf(250).compareTo(requested));
    }

    @Test
    void restoringAnAbortedBatchReturnsTheExactExtractedAmount() {
        for (BigNumber initial : new BigNumber[]{BigNumber.valueOf(10_000),
                BigNumber.scientific("1.23456789", "10000")}) {
            AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
            inventory.addItem(new ItemStack(Items.IRON_ORE), initial);
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.IRON_ORE);
            BigNumber batch = initial.deepCopy();

            BigNumber extracted = inventory.extractItemExact(id, batch, false);
            assertEquals(0, batch.compareTo(extracted));
            inventory.addItem(new ItemStack(Items.IRON_ORE), extracted);

            assertEquals(0, initial.compareTo(inventory.getItemAmount(id)));
        }
    }

    @Test
    void finiteFluidExtractionDoesNotReportSwallowedDelta() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber amount = BigNumber.scientific("1", "10000");
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), amount);

        assertEquals(0, inventory.drainFluid(0, 250, true).getAmount());
        assertEquals(0, inventory.drainFluid(0, 250, false).getAmount());
        assertEquals(0, amount.compareTo(inventory.getFluidAmount(0)));
    }

    @Test
    void simulationDoesNotMutateScientificLedger() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        inventory.addItem(new ItemStack(Items.DIAMOND), BigNumber.valueOf(1000));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(1000));

        inventory.extractItem(0, 64, true);
        inventory.drainFluid(0, 250, true);

        assertEquals(0, BigNumber.valueOf(1000).compareTo(inventory.getItemAmount(0)));
        assertEquals(0, BigNumber.valueOf(1000).compareTo(inventory.getFluidAmount(0)));
    }

    @Test
    void resourceSnapshotsRemainIterableWhenEarlierEntriesAreRemoved() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        inventory.addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(1000));
        inventory.addItem(new ItemStack(Items.GOLD_ORE), BigNumber.valueOf(2000));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(1000));
        inventory.addFluid(new FluidStack(Fluids.LAVA, 1), BigNumber.valueOf(2000));
        var itemSnapshot = inventory.itemEntries();
        var fluidSnapshot = inventory.fluidEntries();

        for (AbsoluteMiningInventory.ExactEntry entry : itemSnapshot) {
            inventory.extractItemExact(entry.id(), entry.amount(), false);
        }
        for (AbsoluteMiningInventory.ExactEntry entry : fluidSnapshot) {
            inventory.extractFluidExact(entry.id(), entry.amount(), false);
        }

        assertEquals(0, inventory.getStoredFluidTypes());
        assertEquals(0, inventory.getTotalFluidAmount().signum());
        assertEquals(0, inventory.getTotalItemAmount().signum());
    }

    @Test
    void cachedSlotIndexesFollowItemAndFluidRemovalAndInsertion() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        inventory.addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(10));
        inventory.addItem(new ItemStack(Items.GOLD_ORE), BigNumber.valueOf(20));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(100));
        inventory.addFluid(new FluidStack(Fluids.LAVA, 1), BigNumber.valueOf(200));

        assertEquals(Items.GOLD_ORE, inventory.getItemInSlot(1).getItem());
        assertEquals(Fluids.LAVA, inventory.getFluidInTank(1).getFluid());
        inventory.extractItem(0, 10, false);
        inventory.drainFluid(0, 100, false);
        assertEquals(Items.GOLD_ORE, inventory.getItemInSlot(0).getItem());
        assertEquals(Fluids.LAVA, inventory.getFluidInTank(0).getFluid());

        inventory.addItem(new ItemStack(Items.DIAMOND), BigNumber.valueOf(30));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(300));
        assertEquals(Items.DIAMOND, inventory.getItemInSlot(1).getItem());
        assertEquals(Fluids.WATER, inventory.getFluidInTank(1).getFluid());
    }
}
