package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonStorageAmountCompatibilityTest {
    @Test
    void readsLegacyCompactAbsoluteIntegerWithoutDecimalExpansion() {
        AbsoluteInteger legacy = FluxMath8.fromBigInteger(
                java.math.BigInteger.TEN.pow(10_000).add(java.math.BigInteger.valueOf(37L)));

        BigNumber migrated = DysonStorageAmountCodec.read(FluxMath8.toCompactTag(legacy));

        assertEquals(0, migrated.compareTo(FluxMath8.toBigNumber(legacy)));
    }

    @Test
    void keepsFluxLayeredNumberWhenReadingNewCellFormat() {
        BigNumber source = BigNumber.scientific("7", "100000000000");

        BigNumber restored = DysonStorageAmountCodec.read(source.toTag());

        assertEquals(0, restored.compareTo(source));
    }

    @Test
    void ignoresEmptyPersistedAmount() {
        assertEquals(0, DysonStorageAmountCodec.read(new CompoundTag()).signum());
    }
}
