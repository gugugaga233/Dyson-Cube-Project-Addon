package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BigNumberEnergyPortBufferTest {
    @Test
    void receivesAndPersistsEnergyBeyondLongRange() {
        BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(() -> { });
        BigNumber input = BigNumber.scientific("7.5", "10000");

        assertEquals(0, input.compareTo(buffer.receiveEnergy(input, false)));

        CompoundTag tag = new CompoundTag();
        buffer.save(tag, "EnergyBuffer");
        BigNumberEnergyBuffer restored = new BigNumberEnergyBuffer(() -> { });
        restored.load(tag, "EnergyBuffer");

        assertEquals(0, input.compareTo(restored.getEnergyStored()));
        assertEquals("7.5E10000",
                BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(restored.getEnergyStored()));
    }

    @Test
    void simulatedExtractionDoesNotChangeBufferAndRealExtractionDoes() {
        BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(() -> { });
        BigNumber input = BigNumber.scientific("9", "10000");
        BigNumber requested = BigNumber.scientific("4", "10000");
        buffer.receiveEnergy(input, false);

        assertEquals(0, requested.compareTo(buffer.extractEnergy(requested, true)));
        assertEquals(0, input.compareTo(buffer.getEnergyStored()));
        assertEquals(0, requested.compareTo(buffer.extractEnergy(requested, false)));
        assertEquals(0, BigNumber.scientific("5", "10000").compareTo(buffer.getEnergyStored()));
        assertTrue(buffer.extractEnergy(BigNumber.scientific("8", "10000"), false).signum() > 0);
        assertTrue(buffer.getEnergyStored().isEmpty());
    }
}
