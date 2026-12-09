package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyTransfer;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.time.Duration;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.EnergyStorage;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;

class DysonHubEnergyStorageTest {
    @Test
    void storageReportsLiveSphereBalanceInsteadOfTwentyTickSnapshot() {
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        DysonSphereStructure sphere = new DysonSphereStructure();
        data.getSpheres().put("selected", sphere);
        BigNumber staleSnapshot = new BigNumber(0);

        setStoredEnergy(sphere, BigNumber.scientific("7.5", "100000"));

        BigNumber current = DysonHubBlockEntity.currentEnergyForStorage(
                data, "selected", staleSnapshot);
        BigNumber expected = BigNumber.scientific("7.5", "100000");
        assertEquals(0, expected.compareTo(current));

        sphere.extractEnergy(BigNumber.scientific("2.5", "100000"), false);

        assertEquals(0, BigNumber.scientific("5", "100000").compareTo(
                DysonHubBlockEntity.currentEnergyForStorage(data, "selected", staleSnapshot)));
    }

    @Test
    void highLayerBalanceStaysStableAcrossLiveReadsAndSimulationsBetweenPowerBatches() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            DysonSphereStructure sphere = new DysonSphereStructure();
            sphere.setTotalWrappedExact(AbsoluteInteger.parse("4.41E987"));
            BigNumber generatedPerTick = sphere.getRawEnergy();
            BigNumber generatedPerBatch = generatedPerTick.multiplySmallInteger(5L);
            DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
            data.getSpheres().put("selected", sphere);
            IBigNumberEnergyStorage storage = selectedSphereStorage(data, "selected");
            BigNumber expected = new BigNumber(0);

            assertTrue(generatedPerTick.signum() > 0);
            for (int tick = 0; tick < 60; tick++) {
                if (tick % 5 == 0) {
                    sphere.generatePower(5L);
                    expected.addEnergy(generatedPerBatch);
                }
                BigNumber reported = storage.getEnergyStored();

                assertAmount(expected, reported);
                assertAmount(expected, BigNumberEnergyTransfer.available(storage, reported));
                assertAmount(expected, BigNumberEnergyOutputPortBlockEntity.probeAvailableEnergy(
                        storage, reported, data.getStoredEnergy()));
                reported.subtract(reported.deepCopy());
                assertAmount(expected, storage.getEnergyStored());
                assertTrue(sphere.getLastConsumedEnergy().isZero());
            }
        });
    }

    @Test
    void onlyRealFullExtractionChangesHighLayerSourceToZeroUntilNextPowerBatch() {
        DysonSphereStructure sphere = new DysonSphereStructure();
        sphere.setTotalWrappedExact(AbsoluteInteger.parse("4.41E987"));
        BigNumber generatedPerBatch = sphere.getRawEnergy().multiplySmallInteger(5L);
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        data.getSpheres().put("selected", sphere);
        IBigNumberEnergyStorage storage = selectedSphereStorage(data, "selected");

        for (int tick = 0; tick < 60; tick++) {
            if (tick % 5 == 0) sphere.generatePower(5L);
            BigNumber reported = storage.getEnergyStored();
            BigNumber probe = BigNumberEnergyOutputPortBlockEntity.probeAvailableEnergy(
                    storage, reported, data.getStoredEnergy());
            if (tick % 5 == 0) {
                assertAmount(generatedPerBatch, reported);
                assertAmount(reported, probe);
                assertAmount(reported, storage.getEnergyStored());
                assertAmount(reported, storage.extractEnergy(reported, false));
            } else {
                assertTrue(reported.isZero());
                assertTrue(probe.isZero());
            }

            assertTrue(storage.getEnergyStored().isZero());
            assertTrue(BigNumberEnergyTransfer.available(storage, generatedPerBatch).isZero());
        }
    }

    @Test
    void consecutiveFiniteOutputsStayAvailableWhenHighLayerConsumptionIsAbsorbed() {
        DysonSphereStructure sphere = new DysonSphereStructure();
        sphere.setTotalWrappedExact(AbsoluteInteger.parse("4.41E987"));
        BigNumber generatedPerBatch = sphere.getRawEnergy().multiplySmallInteger(5L);
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        data.getSpheres().put("selected", sphere);
        IBigNumberEnergyStorage storage = selectedSphereStorage(data, "selected");
        BigNumber expected = new BigNumber(0);
        long[] requests = {1L, 64L, Integer.MAX_VALUE, Long.MAX_VALUE};

        for (int tick = 0; tick < 60; tick++) {
            if (tick % 5 == 0) {
                sphere.generatePower(5L);
                expected.addEnergy(generatedPerBatch);
            }
            BigNumber request = BigNumber.valueOf(requests[tick % requests.length]);
            assertAmount(request, storage.extractEnergy(request, true));
            assertAmount(expected, storage.getEnergyStored());
            assertAmount(request, storage.extractEnergy(request, false));
            assertAmount(expected, storage.getEnergyStored());

            EnergyStorage target = new EnergyStorage(Integer.MAX_VALUE);
            BigNumber received = BigNumberEnergyTransfer.push(storage, null, null, target,
                    Long.MAX_VALUE, refund -> {
                        throw new AssertionError("A fully accepting FE target must not need a refund");
                    });
            assertAmount(BigNumber.valueOf(Integer.MAX_VALUE), received);
            assertEquals(Integer.MAX_VALUE, target.getEnergyStored());
            assertAmount(expected, storage.getEnergyStored());
        }
    }

    @Test
    void fullAndFiniteExtractionPreserveNativeSemanticsAboveTheLocalExponentLayers() {
        BigNumber amount = BigNumber.valueOf(7L);
        amount.setEnergyLevel("2");
        DysonSphereStructure sphere = new DysonSphereStructure();
        setStoredEnergy(sphere, amount);
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        data.getSpheres().put("selected", sphere);
        IBigNumberEnergyStorage storage = selectedSphereStorage(data, "selected");

        assertAmount(amount, storage.getEnergyStored());
        assertAmount(BigNumber.valueOf(Long.MAX_VALUE),
                storage.extractEnergy(BigNumber.valueOf(Long.MAX_VALUE), false));
        assertAmount(amount, storage.getEnergyStored());
        DysonSphereStructure restored = new DysonSphereStructure();
        restored.deserializeNBT(null, sphere.serializeNBT(null));
        data.getSpheres().put("selected", restored);

        assertAmount(amount, storage.extractEnergy(amount, true));
        assertAmount(amount, storage.getEnergyStored());
        assertAmount(amount, storage.extractEnergy(amount, false));
        assertTrue(storage.getEnergyStored().isZero());
        assertTrue(storage.extractEnergy(BigNumber.valueOf(1L), false).isZero());
    }

    @Test
    void selectedEmptyOrMissingSphereNeverBorrowsAnotherSphereOrItsSnapshot() {
        DysonSphereStructure selected = new DysonSphereStructure();
        DysonSphereStructure other = new DysonSphereStructure();
        BigNumber huge = BigNumber.valueOf(1L);
        huge.setEnergyLevel("4.41E987");
        setStoredEnergy(other, huge);
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        data.getSpheres().put("selected", selected);
        data.getSpheres().put("other", other);
        IBigNumberEnergyStorage storage = selectedSphereStorage(data, "selected");

        assertTrue(DysonHubBlockEntity.currentEnergyForStorage(data, "selected", huge).isZero());
        assertTrue(BigNumberEnergyOutputPortBlockEntity.probeAvailableEnergy(
                storage, storage.getEnergyStored(), data.getStoredEnergy()).isZero());
        assertTrue(storage.extractEnergy(huge, false).isZero());
        assertAmount(huge, other.getStoredEnergy());
        setStoredEnergy(selected, BigNumber.valueOf(3L));
        assertAmount(BigNumber.valueOf(3L), storage.extractEnergy(BigNumber.valueOf(10L), true));
        assertAmount(BigNumber.valueOf(3L), storage.getEnergyStored());
        assertAmount(BigNumber.valueOf(3L), storage.extractEnergy(BigNumber.valueOf(10L), false));
        assertTrue(storage.getEnergyStored().isZero());
        data.getSpheres().remove("selected");
        assertTrue(storage.getEnergyStored().isZero());
        assertTrue(storage.extractEnergy(huge, true).isZero());
        assertAmount(huge, other.getStoredEnergy());
    }

    private static IBigNumberEnergyStorage selectedSphereStorage(DysonSphereProgressSavedData data, String sourceId) {
        return new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                return new BigNumber(0);
            }

            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                return data.extractStoredEnergy(sourceId, maximum, simulate);
            }

            @Override public BigNumber getEnergyStored() {
                return DysonHubBlockEntity.currentEnergyForStorage(data, sourceId, new BigNumber(0));
            }

            @Override public boolean canExtract() { return true; }
            @Override public boolean canReceive() { return false; }
        };
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private static void setStoredEnergy(DysonSphereStructure sphere, BigNumber amount) {
        CompoundTag tag = new CompoundTag();
        tag.put("storedEnergy", amount.toTag());
        sphere.deserializeNBT(null, tag);
    }
}
