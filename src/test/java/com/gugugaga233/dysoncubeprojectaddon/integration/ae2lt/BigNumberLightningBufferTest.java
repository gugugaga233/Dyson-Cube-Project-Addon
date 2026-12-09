package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BigNumberLightningBufferTest {
    @Test
    void storesAndPersistsLightningCountsBeyondLongRange() {
        BigNumberLightningBuffer buffer = new BigNumberLightningBuffer();
        BigNumber amount = BigNumber.scientific("7.5", "100000");
        buffer.add(amount);

        CompoundTag tag = new CompoundTag();
        buffer.save(tag, "lightning");
        BigNumberLightningBuffer restored = new BigNumberLightningBuffer();
        restored.load(tag, "lightning");

        assertEquals(0, amount.compareTo(restored.getStored()));
    }

    @Test
    void extractionUsesLongSizedApiBatchesWithoutLosingTheBigNumberRemainder() {
        BigNumberLightningBuffer buffer = new BigNumberLightningBuffer();
        BigNumber amount = BigNumber.scientific("7.5", "100000");
        BigNumber batch = BigNumber.valueOf(Long.MAX_VALUE);
        buffer.add(amount);

        assertEquals(0, batch.compareTo(buffer.extract(batch, true)));
        assertEquals(0, amount.compareTo(buffer.getStored()));
        assertEquals(0, batch.compareTo(buffer.extract(batch, false)));
        assertEquals(0, amount.subtract(batch).compareTo(buffer.getStored()));
    }
}
