package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.UUID;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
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

class BiologicalHubLifecycleTest {
    private static final UUID OWNER = UUID.fromString("cd366942-727b-4a93-b763-c3cf9ac7076f");
    private static final UUID OTHER = UUID.fromString("4b5fdd4c-566e-4fd5-aab7-b6ec88ed3803");

    @Test
    void newAndLegacyHubsDefaultToRunningWithZeroUpgradeLevels() {
        BiologicalCatchHubBlockEntity placed = catchHub();
        BiologicalCatchHubBlockEntity restored = catchHub();
        restored.loadAdditional(new CompoundTag(), null);

        for (BiologicalCatchHubBlockEntity hub : new BiologicalCatchHubBlockEntity[]{placed, restored}) {
            assertTrue(hub.isRunning());
            assertEquals(BigInteger.ZERO, hub.parallelUpgradeLevel());
            assertEquals(BigInteger.ZERO, hub.outputUpgradeLevel());
            assertEquals(BigInteger.ZERO, hub.energyUpgradeLevel());
        }
    }

    @Test
    void stoppedStatePersistsAndCanBeResumed() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        hub.toggleRunning();
        assertFalse(hub.isRunning());

        CompoundTag saved = new CompoundTag();
        hub.saveAdditional(saved, null);
        BiologicalCatchHubBlockEntity restored = catchHub();
        restored.loadAdditional(saved, null);
        assertFalse(restored.isRunning());

        restored.toggleRunning();
        assertTrue(restored.isRunning());
    }

    @Test
    void zeroLevelCaptureSettlesOneOutputOnTheTwentiethActiveTick() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100_000), false);

        for (int tick = 0; tick < 19; tick++) hub.tickCapture(true);
        assertAmount("0", hub.captured());
        assertAmount("0", hub.getOutputInventory().total());
        assertAmount("100000", hub.getBigEnergyStorage().getEnergyStored());

        hub.tickCapture(true);
        assertAmount("1", hub.captured());
        assertAmount("1", hub.getOutputInventory().total());
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());
        assertEquals("running", hub.status());
    }

    @Test
    void insufficientEnergyDoesNotSettleAndIsVisibleInTheSnapshot() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(99_999), false);

        for (int tick = 0; tick < 20; tick++) hub.tickCapture(true);

        assertAmount("0", hub.captured());
        assertAmount("0", hub.getOutputInventory().total());
        assertAmount("99999", hub.getBigEnergyStorage().getEnergyStored());
        assertSnapshotStatus(hub, "no_energy");

        hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(1), false);
        for (int tick = 0; tick < 20; tick++) hub.tickCapture(true);
        assertAmount("1", hub.captured());
        assertAmount("1", hub.getOutputInventory().total());
        assertAmount("0", hub.getBigEnergyStorage().getEnergyStored());
        assertSnapshotStatus(hub, "running");
    }

    @Test
    void noEnergyNeverProducesOrAdvancesTheCaptureCounter() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        for (int tick = 0; tick < 40; tick++) hub.tickCapture(true);

        assertAmount("0", hub.captured());
        assertAmount("0", hub.getOutputInventory().total());
        assertSnapshotStatus(hub, "no_energy");
    }

    @Test
    void refreshedSnapshotReportsTheCurrentCacheRatherThanTotalCaptured() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100_000), false);
        for (int tick = 0; tick < 20; tick++) hub.tickCapture(true);
        assertEquals("1", hub.createSnapshot(1L).outputCount);

        assertEquals(1, hub.getOutputInventory().extract(0, 1, false).getCount());

        assertEquals("0", hub.createSnapshot(2L).outputCount);
        assertAmount("1", hub.captured());
        assertSnapshotStatus(hub, "running");
    }

    @Test
    void oldSaveKeepsCachedEggsAndResumesAtZeroLevelOnItsNextCycle() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        BiologicalCatchHubBlockEntity original = catchHub();
        original.setOwner(OWNER);
        assertTrue(original.selectTarget(ResourceLocation.parse("minecraft:pig")));
        original.getOutputInventory().add(new ItemStack(Items.PIG_SPAWN_EGG), BigNumber.valueOf(69));
        original.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100_000), false);
        CompoundTag saved = new CompoundTag();
        original.saveAdditional(saved, provider);
        saved.remove("parallelUpgradeLevelBig");
        saved.remove("outputUpgradeLevelBig");
        saved.remove("energyUpgradeLevelBig");
        saved.remove("running");
        saved.putLong("cycle", 19L);
        saved.put("captured", BigNumber.valueOf(69).toTag());

        BiologicalCatchHubBlockEntity restored = catchHub();
        restored.loadAdditional(saved, provider);
        assertEquals(OWNER, restored.ownerUuid());
        assertEquals(BigInteger.ZERO, restored.parallelUpgradeLevel());
        assertTrue(restored.isRunning());
        restored.tickCapture(true);

        assertAmount("70", restored.captured());
        assertAmount("70", restored.getOutputInventory().total());
        assertAmount("0", restored.getBigEnergyStorage().getEnergyStored());
        ClientboundOpenBiologicalHubPacket snapshot = restored.createSnapshot(42L);
        assertEquals("minecraft:pig", snapshot.selectedTarget);
        assertEquals("running", snapshot.status);
        assertEquals("70", snapshot.outputCount);
        assertEquals("0", snapshot.parallelLevel);
        assertEquals(42L, snapshot.requestId);
    }

    @Test
    void stoppedStatusIsImmediateAndResumedCaptureAppearsInTheSnapshot() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        hub.toggleRunning();
        assertSnapshotStatus(hub, "stopped");
        hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100_000), false);
        for (int tick = 0; tick < 20; tick++) hub.tickCapture(true);

        assertAmount("0", hub.captured());
        assertAmount("0", hub.getOutputInventory().total());
        assertSnapshotStatus(hub, "stopped");

        hub.toggleRunning();
        assertSnapshotStatus(hub, "target_selected");
        for (int tick = 0; tick < 20; tick++) hub.tickCapture(true);

        assertAmount("1", hub.captured());
        assertAmount("1", hub.getOutputInventory().total());
        assertSnapshotStatus(hub, "running");
    }

    @Test
    void inactiveOwnershipGateIsVisibleAndDoesNotAdvanceCapture() {
        BiologicalCatchHubBlockEntity hub = catchHub();
        hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100_000), false);

        for (int tick = 0; tick < 20; tick++) hub.tickCapture(false);

        assertEquals(0L, hub.cycle());
        assertAmount("0", hub.captured());
        assertAmount("0", hub.getOutputInventory().total());
        assertSnapshotStatus(hub, "inactive");
        assertAmount("100000", hub.getBigEnergyStorage().getEnergyStored());

        for (int tick = 0; tick < 20; tick++) hub.tickCapture(true);
        assertAmount("1", hub.captured());
        assertSnapshotStatus(hub, "running");
    }

    @Test
    void detachedReleasedInstanceCannotBeReactivatedByAnOwnerCallback() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);

        hub.releaseOwnership();
        hub.setOwner(OTHER);

        assertEquals(OWNER, hub.ownerUuid());
        assertFalse(hub.isActiveHub());
    }

    @Test
    void removedInstanceRejectsOwnerChangesButChunkReloadCanResume() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);

        hub.setRemoved();
        hub.setOwner(OTHER);
        assertEquals(OWNER, hub.ownerUuid());
        assertFalse(hub.isActiveHub());

        hub.clearRemoved();
        hub.setOwner(OTHER);
        assertEquals(OTHER, hub.ownerUuid());
    }

    private static BiologicalCatchHubBlockEntity catchHub() {
        return new BiologicalCatchHubBlockEntity(
                BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
    }

    private static void assertSnapshotStatus(BiologicalCatchHubBlockEntity hub, String expected) {
        ClientboundOpenBiologicalHubPacket snapshot = hub.createSnapshot(1L);
        assertEquals(expected, snapshot.status);
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, actual.compareTo(new BigNumber(expected)));
    }

    private static final class TestHub extends BiologicalHubBlockEntity {
        private TestHub() {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState(),
                    "biological_catch_hub");
        }

        @Override
        public void tick() {
        }
    }
}
