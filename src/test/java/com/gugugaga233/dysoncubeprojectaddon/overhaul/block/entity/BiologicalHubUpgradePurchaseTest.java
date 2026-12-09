package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalHubUpgradePurchaseTest {
    @Test
    void firstLevelIsFreeThenEachClickUsesThePriceForTheCurrentCombinedLevel() {
        var hub = new TestHub(null);
        hub.receive("1e8");

        assertTrue(hub.purchaseUpgrade("parallel"));
        assertAmount("1e8", hub.getBigEnergyStorage().getEnergyStored());
        assertAmount("1e8", hub.nextUpgradeCost());

        assertTrue(hub.purchaseUpgrade("output"));
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());
        assertEquals(BigInteger.ONE, hub.parallelUpgradeLevel());
        assertEquals(BigInteger.ONE, hub.outputUpgradeLevel());
        assertAmount("1e16", hub.nextUpgradeCost());

        assertFalse(hub.purchaseUpgrade("energy"));
        assertEquals(BigInteger.ZERO, hub.energyUpgradeLevel());
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());

        hub.receive("1e16");
        assertTrue(hub.purchaseUpgrade("energy"));
        assertEquals(BigInteger.ONE, hub.energyUpgradeLevel());
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());
        assertAmount("1e24", hub.nextUpgradeCost());
    }

    @Test
    void paidUpgradeCanConsumeControllerSharedEnergyThroughTheProductionPath() {
        var controller = new BiologicalJointControllerBlockEntity(BlockEntityType.CHEST,
                BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        var hub = new TestHub(controller);
        hub.setUpgradeLevels(BigInteger.ONE, BigInteger.ZERO, BigInteger.ZERO);
        controller.getBigEnergyStorage().receiveEnergy(new BigNumber("1e8"), false);

        assertTrue(hub.purchaseUpgrade("output"));
        assertEquals(BigInteger.ONE, hub.outputUpgradeLevel());
        assertAmount("0", controller.getBigEnergyStorage().getEnergyStored());
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void allThreeLevelsAndTheNextPriceSurviveSaveAndReload() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var original = new TestHub(null);
        original.receive("10000000100000000");
        assertTrue(original.purchaseUpgrade("parallel"));
        assertTrue(original.purchaseUpgrade("output"));
        assertTrue(original.purchaseUpgrade("energy"));
        var saved = original.saveCustomOnly(provider);
        var restored = new TestHub(null);
        restored.loadCustomOnly(saved, provider);

        assertEquals(BigInteger.ONE, restored.parallelUpgradeLevel());
        assertEquals(BigInteger.ONE, restored.outputUpgradeLevel());
        assertEquals(BigInteger.ONE, restored.energyUpgradeLevel());
        assertAmount("1e24", restored.nextUpgradeCost());
        assertAmount("0", restored.getBigEnergyStorage().getEnergyStored());
        assertFalse(restored.purchaseUpgrade("energy"));
    }

    @Test
    void repeatedRequestsDoNotReuseTheFirstQuotedPrice() {
        var hub = new TestHub(null);
        hub.receive("1e8");

        assertTrue(hub.purchaseUpgrade("parallel"));
        assertTrue(hub.purchaseUpgrade("parallel"));
        assertFalse(hub.purchaseUpgrade("parallel"));
        assertEquals(BigInteger.valueOf(2), hub.parallelUpgradeLevel());
        assertAmount("1e16", hub.nextUpgradeCost());
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void unknownUpgradeNeverSpendsEnergy() {
        var hub = new TestHub(null);
        hub.setUpgradeLevels(BigInteger.ONE, BigInteger.ZERO, BigInteger.ZERO);
        hub.receive("1e8");

        assertFalse(hub.purchaseUpgrade("parallel_max"));
        assertAmount("1e8", hub.getBigEnergyStorage().getEnergyStored());
        assertEquals(BigInteger.ONE, hub.parallelUpgradeLevel());
    }

    @Test
    void purchasedLevelsReachTheJointSnapshotWithActualMetricsAndCurrentAffordability() {
        var hub = new TestHub(null);
        hub.receive("10000000100000000");
        assertTrue(hub.purchaseUpgrade("parallel"));
        assertTrue(hub.purchaseUpgrade("output"));
        assertTrue(hub.purchaseUpgrade("energy"));

        var displayed = ClientboundOpenBiologicalHubPacket.fromSnapshotTag(0L,
                hub.metrics().toSnapshotTag());

        assertEquals("1", displayed.parallelLevel);
        assertEquals("1", displayed.outputLevel);
        assertEquals("1", displayed.energyLevel);
        assertEquals(display("1e8"), displayed.parallelCapacity);
        assertEquals(display("1e8"), displayed.outputMultiplier);
        assertEquals(display("1"), displayed.energyPerInput);
        assertEquals(display("100000"), displayed.energyPerFullBatch);
        assertEquals(display("1e24"), displayed.upgradeCost);
        assertEquals(20, displayed.intervalTicks);
        assertFalse(displayed.upgradeAffordable);
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());

        hub.receive("1e24");
        assertTrue(hub.metrics().upgradeAffordable);
        assertAmount("1e24", hub.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void inactiveOrDamagedMachineCannotBuyEvenItsFreeFirstLevel() {
        var hub = new TestHub(null);
        hub.operational = false;

        assertFalse(hub.purchaseUpgrade("parallel"));
        assertEquals(BigInteger.ZERO, hub.parallelUpgradeLevel());
        assertFalse(hub.metrics().upgradeAffordable);
        assertAmount("0", hub.nextUpgradeCost());
    }

    private static String display(String amount) {
        return NumberUtils.getCompactBigNumber(new BigNumber(amount));
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }

    private static final class TestHub extends BiologicalHubBlockEntity {
        private final BiologicalJointControllerBlockEntity controller;
        private boolean operational = true;

        private TestHub(BiologicalJointControllerBlockEntity controller) {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState(), "test_biological");
            this.controller = controller;
        }

        @Override public BiologicalJointControllerBlockEntity jointController() { return controller; }
        @Override public boolean canOperate() { return operational; }
        @Override public void tick() { }

        private ClientboundOpenBiologicalHubPacket metrics() {
            return withMetrics(new ClientboundOpenBiologicalHubPacket(), 20);
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
            super.saveAdditional(tag, provider);
            saveBase(tag, provider);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
            super.loadAdditional(tag, provider);
            loadBase(tag, provider);
        }

        private void receive(String amount) {
            getBigEnergyStorage().receiveEnergy(new BigNumber(amount), false);
        }
    }
}
