package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

final class OreProcessingUpgradesTest {
    @Test
    void replacementPointsCanBeBoughtAgainButOldRequestsDoNotCharge() {
        OreProcessingUpgrades upgrades = new OreProcessingUpgrades();
        List<String> charges = new ArrayList<>();
        assertTrue(upgrades.purchase(0, amount -> { throw new AssertionError("First purchase is free"); }));
        assertFalse(upgrades.purchase(0, amount -> { throw new AssertionError("Replayed purchase"); }));
        assertFalse(upgrades.purchase(1, amount -> false));
        assertEquals(1, upgrades.purchaseRevision());
        assertEquals(0, BigNumber.scientific("1", "8").compareTo(upgrades.purchaseCost()));
        assertTrue(upgrades.purchase(1, amount -> charges.add(amount.toScientificString())));
        assertEquals(1, charges.size());
        assertEquals(0, BigNumber.scientific("1", "16").compareTo(upgrades.purchaseCost()));
        CompoundTag tag = new CompoundTag();
        upgrades.save(tag);
        OreProcessingUpgrades restored = new OreProcessingUpgrades();
        restored.load(tag);
        assertEquals(BigInteger.TWO, restored.remaining(BigInteger.ZERO));
        assertFalse(restored.purchase(1, amount -> { throw new AssertionError("Replay after reload"); }));
    }

    @Test
    void allocatedTermsRetainMultipliersAndMinimumCostAcrossReload() {
        OreProcessingUpgrades upgrades = new OreProcessingUpgrades();
        BigInteger qi = BigInteger.valueOf(3);
        assertTrue(upgrades.allocate("even", qi, BigNumber.valueOf(1L), BigNumber.valueOf(1L), 12_000));
        assertEquals(BigInteger.ZERO, upgrades.remaining(qi));
        CompoundTag tag = new CompoundTag();
        upgrades.save(tag);
        OreProcessingUpgrades restored = new OreProcessingUpgrades();
        restored.load(tag);
        OreProcessingBatchTerms terms = restored.terms(12_000);
        assertEquals(0, BigNumber.scientific("1", "8").compareTo(terms.parallelCapacity()));
        assertEquals(0, BigNumber.scientific("2", "8").compareTo(terms.outputAmount(BigNumber.valueOf(1L), 2)));
        assertEquals(0, BigNumber.valueOf(1L).compareTo(terms.energyCost(BigNumber.valueOf(1L))));
        assertEquals(0, BigNumber.valueOf(8333).compareTo(terms.maximumInput(BigNumber.valueOf(1L))));
    }

    @Test
    void extremelyHighDiscountUsesLayeredExponentWithoutExpandingTheValue() {
        BigInteger level = BigInteger.TEN.pow(1000);
        OreProcessingBatchTerms terms = new OreProcessingBatchTerms(10, level, BigInteger.ZERO, level);
        BigNumber capacity = terms.parallelCapacity();
        assertEquals(0, BigNumber.valueOf(10L).compareTo(terms.energyCost(capacity)));
        assertEquals(0, capacity.compareTo(terms.maximumInput(BigNumber.valueOf(10L))));
    }
}
