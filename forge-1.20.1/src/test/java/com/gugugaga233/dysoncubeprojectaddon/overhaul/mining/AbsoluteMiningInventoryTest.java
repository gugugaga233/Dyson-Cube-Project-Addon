package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.Test;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

class AbsoluteMiningInventoryTest {
    @Test
    void adjacentItemAndFluidHandlersDebitOnlyTheirActualReceipt() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        ResourceLocation iron = new ResourceLocation("minecraft", "iron_ingot");
        ResourceLocation water = new ResourceLocation("minecraft", "water");
        ItemStack ingot = new ItemStack(Items.IRON_INGOT);
        inventory.addItem(ingot, BigNumber.valueOf(20));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(1000));
        ItemStackHandler chest = new ItemStackHandler(1) {
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (simulate) return ItemStack.EMPTY;
                assertEquals(0, inventory.getItemAmount(iron).signum());
                return super.insertItem(slot, stack, false);
            }
            @Override public int getSlotLimit(int slot) { return 7; }
        };
        FluidTank tank = new FluidTank(250) {
            @Override public int fill(FluidStack fluid, FluidAction action) {
                if (action.simulate()) return fluid.getAmount();
                assertEquals(0, inventory.getFluidAmount(water).signum());
                return super.fill(fluid, action);
            }
        };
        assertTrue(inventory.exportItem(iron, ingot, chest));
        assertTrue(inventory.exportFluid(water, Fluids.WATER, tank));
        assertFalse(inventory.exportItem(iron, ingot, chest));
        assertFalse(inventory.exportFluid(water, Fluids.WATER, tank));

        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(inventory.save());
        assertEquals(7, chest.getStackInSlot(0).getCount());
        assertEquals(13, restored.getItemAmount(iron).getEnergyStoredLong());
        assertEquals(250, tank.getFluidAmount());
        assertEquals(750, restored.getFluidAmount(water).getEnergyStoredLong());
    }

    @Test
    void adjacentHandlersDoNotReceiveInventoryThatCannotBeDebited() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        ResourceLocation iron = new ResourceLocation("minecraft", "iron_ingot");
        ResourceLocation water = new ResourceLocation("minecraft", "water");
        BigNumber huge = BigNumber.scientific("1", "1000");
        ItemStack ingot = new ItemStack(Items.IRON_INGOT);
        inventory.addItem(ingot, huge);
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), huge);
        ItemStackHandler chest = new ItemStackHandler(1);
        FluidTank tank = new FluidTank(1000);

        assertFalse(inventory.exportItem(iron, ingot, chest));
        assertFalse(inventory.exportFluid(water, Fluids.WATER, tank));
        assertTrue(chest.getStackInSlot(0).isEmpty());
        assertEquals(0, tank.getFluidAmount());
        assertEquals(0, huge.compareTo(inventory.getItemAmount(iron)));
        assertEquals(0, huge.compareTo(inventory.getFluidAmount(water)));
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
    void ordinaryHandlersRejectFinitePayoutIfScientificLedgerCannotDebit() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber initialItems = BigNumber.scientific("1", "1000000");
        BigNumber initialFluid = BigNumber.scientific("1", "900000");
        inventory.addItem(new ItemStack(Items.GOLD_INGOT), initialItems);
        inventory.addFluid(new FluidStack(Fluids.LAVA, 1), initialFluid);

        assertAll(
                () -> assertTrue(inventory.extractItem(0, 4096, true).isEmpty()),
                () -> assertTrue(inventory.drainFluid(0, Integer.MAX_VALUE, true).isEmpty()),
                () -> assertTrue(inventory.extractItem(0, 4096, false).isEmpty()),
                () -> assertTrue(inventory.drainFluid(0, Integer.MAX_VALUE, false).isEmpty()),
                () -> assertEquals(0, initialItems.compareTo(inventory.getItemAmount(0))),
                () -> assertEquals(0, initialFluid.compareTo(inventory.getFluidAmount(0))));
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
        BigNumber expectedRemaining = amount.deepCopy();
        expectedRemaining.subtract(BigNumber.scientific("2", "999999"));
        assertEquals(0, expectedRemaining.compareTo(inventory.getItemAmount(0)));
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
    void finiteMeExtractionDoesNotReportAnUnchangedLedgerDebit() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        ResourceLocation iron = new ResourceLocation("minecraft", "iron_ingot");
        ResourceLocation water = new ResourceLocation("minecraft", "water");
        BigNumber initial = BigNumber.scientific("1", "100");
        inventory.addItem(new ItemStack(Items.IRON_INGOT), initial);
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), initial);
        long request = Long.MAX_VALUE / 4;

        assertAll(
                () -> assertEquals(0, inventory.quoteItem(iron, request)),
                () -> assertEquals(0, inventory.quoteFluid(water, request)),
                () -> assertEquals(0, inventory.extractItem(iron, request, true)),
                () -> assertEquals(0, inventory.extractFluid(water, request, true)),
                () -> assertEquals(0, inventory.extractItem(iron, request, false)),
                () -> assertEquals(0, inventory.extractFluid(water, request, false)),
                () -> assertEquals(0, initial.compareTo(inventory.getItemAmount(iron))),
                () -> assertEquals(0, initial.compareTo(inventory.getFluidAmount(water))));
    }

    @Test
    void finiteMeExtractionQuotesAndDebitsOnlyTheExactIntegerAmount() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        ResourceLocation iron = new ResourceLocation("minecraft", "iron_ingot");
        ResourceLocation water = new ResourceLocation("minecraft", "water");
        inventory.addItem(new ItemStack(Items.IRON_INGOT), new BigNumber("83.5"));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1), new BigNumber("83.5"));
        assertEquals(83, inventory.quoteItem(iron, 100));
        assertEquals(83, inventory.quoteFluid(water, 100));
        assertEquals(83, inventory.extractItem(iron, 100, true));
        assertEquals(83, inventory.extractFluid(water, 100, true));
        assertEquals(83, inventory.extractItem(iron, 100, false));
        assertEquals(83, inventory.extractFluid(water, 100, false));
        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(inventory.save());
        assertEquals(0, new BigNumber("0.5").compareTo(restored.getItemAmount(iron)));
        assertEquals(0, new BigNumber("0.5").compareTo(restored.getFluidAmount(water)));
    }
}
