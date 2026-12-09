package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalLootInventoryTransferTest {
    @Test
    void playerReceivesOneLegalStackAndTheRemainderStaysCached() {
        BiologicalLootInventory inventory = inventory("6650");
        AtomicInteger received = new AtomicInteger();

        assertEquals(64, inventory.transferStack(0, stack -> {
            received.set(stack.getCount());
            stack.setCount(0);
        }));

        assertEquals(64, received.get());
        assertAmount("6586", inventory.total());
    }

    @Test
    void fullOrPartiallyFullPlayerInventoryRefundsUndeliveredItems() {
        BiologicalLootInventory inventory = inventory("100");

        assertEquals(0, inventory.transferStack(0, stack -> { }));
        assertAmount("100", inventory.total());
        assertEquals(7, inventory.transferStack(0, stack -> stack.shrink(7)));
        assertAmount("93", inventory.total());
    }

    @Test
    void playerTakeSkipsAnUninsertableEntryAndTakesTheNextAvailableType() {
        BiologicalLootInventory inventory = inventory("5");
        inventory.add(new ItemStack(Items.BONE), BigNumber.valueOf(7));
        AtomicInteger received = new AtomicInteger();

        assertEquals(7, inventory.transferFirstInsertable(stack -> {
            if (stack.is(Items.BONE)) {
                received.set(stack.getCount());
                stack.setCount(0);
            }
        }));

        assertEquals(7, received.get());
        assertAmount("5", inventory.total());
        assertTrue(inventory.entries().getFirst().stack().is(Items.PIG_SPAWN_EGG));
    }

    @Test
    void failedPartialDeliveryRefundsOnlyWhatThePlayerDidNotReceive() {
        BiologicalLootInventory inventory = inventory("40");

        assertThrows(IllegalStateException.class, () -> inventory.transferStack(0, stack -> {
            stack.shrink(7);
            throw new IllegalStateException("delivery interrupted");
        }));

        assertAmount("33", inventory.total());
    }

    @Test
    void failedPlayerDeliveryRefundsItsRemainingReservation() {
        BiologicalLootInventory inventory = inventory("40");

        assertThrows(IllegalStateException.class, () -> inventory.transferStack(0, stack -> {
            throw new IllegalStateException("inventory unavailable");
        }));

        assertAmount("40", inventory.total());
    }

    @Test
    void simulationAndWholeBigNumberExtractionDoNotUseStackCounts() {
        BiologicalLootInventory inventory = inventory("1e1000");
        ItemStack egg = new ItemStack(Items.PIG_SPAWN_EGG);

        assertAmount("1e1000", inventory.extractMatching(egg, new BigNumber("1e1000"), true));
        assertAmount("1e1000", inventory.total());
        assertAmount("1e1000", inventory.extractMatching(egg, new BigNumber("1e1000"), false));
        assertTrue(inventory.entries().isEmpty());
    }

    @Test
    void aShortCacheNeverReportsMoreThanItsRealBalance() {
        BiologicalLootInventory inventory = inventory("3");

        assertAmount("3", inventory.extractMatching(new ItemStack(Items.PIG_SPAWN_EGG),
                new BigNumber("1e30"), false));
        assertAmount("0", inventory.total());
    }

    @Test
    void absorbedSmallDebitIsAllowedButEmptyCacheStillRejects() {
        BiologicalLootInventory inventory = inventory("1e1000");

        assertEquals(1, inventory.extract(0, 1, false).getCount());
        assertAmount("1e1000", inventory.total());
        assertTrue(new BiologicalLootInventory().extract(0, 1, false).isEmpty());
    }

    @Test
    void aHugeOtherEntryCannotCoverARealShortageOrReplaceItemComponents() {
        BiologicalLootInventory inventory = inventory("1e1000");
        inventory.add(new ItemStack(Items.BONE), BigNumber.valueOf(3));
        ItemStack named = new ItemStack(Items.PIG_SPAWN_EGG);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("different egg"));

        assertAmount("0", inventory.extractMatching(named, BigNumber.valueOf(1), false));
        assertEquals(3, inventory.extract(1, 64, true).getCount());
        assertEquals(3, inventory.extract(1, 64, false).getCount());
        assertAmount("0", inventory.extractMatching(new ItemStack(Items.BONE), BigNumber.valueOf(1), false));
        assertAmount("1e1000", inventory.total());
    }

    @Test
    void saveReloadAndRefundKeepComponentsSeparate() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        ItemStack named = new ItemStack(Items.PIG_SPAWN_EGG);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("kept components"));
        BiologicalLootInventory original = inventory("5");
        original.add(named, new BigNumber("1e40"));
        BiologicalLootInventory restored = new BiologicalLootInventory();
        restored.load(provider, original.save(provider));

        assertEquals(2, restored.entries().size());
        assertAmount("1e40", restored.extractMatching(named, new BigNumber("1e40"), true));
        assertEquals(0, restored.transferStack(1, stack ->
                assertTrue(ItemStack.isSameItemSameComponents(named, stack))));
        assertAmount("5", restored.extractMatching(new ItemStack(Items.PIG_SPAWN_EGG),
                BigNumber.valueOf(10), false));
        assertAmount("1e40", restored.total());
    }

    private static BiologicalLootInventory inventory(String amount) {
        BiologicalLootInventory inventory = new BiologicalLootInventory();
        inventory.add(new ItemStack(Items.PIG_SPAWN_EGG), new BigNumber(amount));
        return inventory;
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }
}
