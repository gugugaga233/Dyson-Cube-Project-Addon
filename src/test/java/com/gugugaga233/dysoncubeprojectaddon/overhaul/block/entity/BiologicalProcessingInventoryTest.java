package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.*;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootSimulator;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalTarget;
import java.math.BigInteger;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalProcessingInventoryTest {
    private static final ResourceLocation PIG = ResourceLocation.parse("minecraft:pig");

    @Test
    void noSelectedOutputDoesNotReserveEggsOrConsumeEnergy() {
        var hub = hub();
        fund(hub, "100000");
        var eggs = eggs("5");

        hub.settleInput(target(), prediction(), eggs.total(), amount -> {
            fail("Unselected output reserved eggs");
            return new BigNumber(0);
        }, amount -> fail("Unselected output attempted a refund"));

        assertEquals("select_output", hub.status());
        assertAmount("5", eggs.total());
        assertAmount("100000", hub.getAvailableEnergy());
        assertAmount("0", hub.processed());
        assertTrue(hub.getOutputInventory().entries().isEmpty());
    }

    @Test
    void selectedOutputWithoutEnoughEnergyLeavesTheCacheUntouched() {
        var hub = hub();
        hub.selectOutput(PIG, new ItemStack(Items.BONE));
        fund(hub, "99999");
        var eggs = eggs("5");

        hub.settleInput(target(), prediction(), eggs.total(), amount -> {
            fail("Insufficient energy reserved eggs");
            return new BigNumber(0);
        }, amount -> fail("Insufficient energy attempted a refund"));

        assertEquals("no_energy", hub.status());
        assertAmount("5", eggs.total());
        assertAmount("99999", hub.getAvailableEnergy());
        assertAmount("0", hub.processed());
    }

    @Test
    void processingProducesOnlyThePlayersFixedChoice() {
        var hub = hub();
        hub.selectOutput(PIG, new ItemStack(Items.BONE));
        fund(hub, "100000");
        var eggs = eggs("5");

        settle(hub, eggs);

        assertEquals("processed", hub.status());
        assertAmount("4", eggs.total());
        assertAmount("0", hub.getAvailableEnergy());
        assertAmount("1", hub.processed());
        assertEquals(1, hub.getOutputInventory().entries().size());
        assertTrue(hub.getOutputInventory().entries().getFirst().stack().is(Items.BONE));
        assertAmount("2", hub.getOutputInventory().total());
    }

    @Test
    void cachedBigNumberBatchDoesNotPassThroughTheNineStackInputSlots() {
        var hub = hub();
        hub.selectOutput(PIG, new ItemStack(Items.BONE));
        hub.setUpgradeLevels(BigInteger.valueOf(100), BigInteger.ZERO, BigInteger.ZERO);
        fund(hub, "1e35");
        var eggs = eggs("1e30");
        AtomicInteger reservations = new AtomicInteger();

        hub.settleInput(target(), prediction(), eggs.total(), amount -> {
            reservations.incrementAndGet();
            assertAmount("1e30", amount);
            return eggs.extractMatching(new ItemStack(Items.PIG_SPAWN_EGG), amount, false);
        }, amount -> eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount));

        assertEquals(1, reservations.get());
        assertAmount("0", eggs.total());
        assertAmount("1e30", hub.processed());
        assertAmount("2e30", hub.getOutputInventory().total());
        assertAmount("0", hub.getAvailableEnergy());
        for (int slot = 0; slot < hub.input().getSlots(); slot++) {
            assertTrue(hub.input().getStackInSlot(slot).isEmpty());
        }
    }

    @Test
    void aReservationThatBecameShortIsFullyRefundedBeforeChargingEnergy() {
        var hub = hub();
        hub.selectOutput(PIG, new ItemStack(Items.BONE));
        hub.setUpgradeLevels(BigInteger.ONE, BigInteger.ZERO, BigInteger.ZERO);
        fund(hub, "1000000");
        var eggs = eggs("3");

        hub.settleInput(target(), prediction(), BigNumber.valueOf(10),
                amount -> eggs.extractMatching(new ItemStack(Items.PIG_SPAWN_EGG), amount, false),
                amount -> eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount));

        assertEquals("no_input", hub.status());
        assertAmount("3", eggs.total());
        assertAmount("1000000", hub.getAvailableEnergy());
        assertAmount("0", hub.processed());
        assertTrue(hub.getOutputInventory().entries().isEmpty());
    }

    @Test
    void stoppedOrChangedPredictionNeverConsumesTheCachedEgg() {
        var hub = hub();
        hub.selectOutput(PIG, new ItemStack(Items.BONE));
        fund(hub, "100000");
        var eggs = eggs("5");
        hub.toggleRunning();

        settle(hub, eggs);
        assertEquals("stopped", hub.status());
        assertAmount("5", eggs.total());
        hub.toggleRunning();
        hub.settleInput(target(), BiologicalLootSimulator.Result.success(List.of(
                new BiologicalLootSimulator.PredictedDrop(new ItemStack(Items.PORKCHOP), BigNumber.valueOf(3)))),
                eggs.total(), amount -> fail("A stale selection reserved eggs"),
                amount -> fail("A stale selection refunded eggs"));

        assertEquals("select_output", hub.status());
        assertAmount("5", eggs.total());
        assertAmount("100000", hub.getAvailableEnergy());
    }

    @Test
    void savedChoiceAndCacheSurviveReloadButLegacySaveRequiresAnExplicitChoice() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var original = hub();
        original.selectOutput(PIG, new ItemStack(Items.BONE));
        original.getOutputInventory().add(new ItemStack(Items.PORKCHOP), BigNumber.valueOf(7));
        fund(original, "100000");
        CompoundTag saved = new CompoundTag();
        original.saveAdditional(saved, provider);
        var restored = hub();
        restored.loadAdditional(saved, provider);
        var eggs = eggs("1");

        settle(restored, eggs);

        assertAmount("0", eggs.total());
        assertAmount("1", restored.processed());
        assertAmount("9", restored.getOutputInventory().total());
        saved.remove("selectedOutputs");
        var legacy = hub();
        legacy.loadAdditional(saved, provider);
        eggs = eggs("1");
        settle(legacy, eggs);
        assertEquals("select_output", legacy.status());
        assertAmount("1", eggs.total());
        assertAmount("7", legacy.getOutputInventory().total());
        assertAmount("100000", legacy.getAvailableEnergy());
    }

    private static void settle(BiologicalProcessingHubBlockEntity hub, BiologicalLootInventory eggs) {
        ItemStack egg = new ItemStack(Items.PIG_SPAWN_EGG);
        hub.settleInput(target(), prediction(), eggs.total(),
                amount -> eggs.extractMatching(egg, amount, false), amount -> eggs.add(egg, amount));
    }

    private static BiologicalLootInventory eggs(String amount) {
        var eggs = new BiologicalLootInventory();
        eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), new BigNumber(amount));
        return eggs;
    }

    private static BiologicalTarget target() {
        return BiologicalCatalog.find(PIG).orElseThrow();
    }

    private static BiologicalLootSimulator.Result prediction() {
        return BiologicalLootSimulator.Result.success(List.of(
                new BiologicalLootSimulator.PredictedDrop(new ItemStack(Items.PORKCHOP), BigNumber.valueOf(3)),
                new BiologicalLootSimulator.PredictedDrop(new ItemStack(Items.BONE), BigNumber.valueOf(2))));
    }

    private static BiologicalProcessingHubBlockEntity hub() {
        return new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST,
                BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
    }

    private static void fund(BiologicalProcessingHubBlockEntity hub, String amount) {
        hub.getBigEnergyStorage().receiveEnergy(new BigNumber(amount), false);
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }
}
