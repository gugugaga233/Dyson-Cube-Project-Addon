package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalCoreTest {
    @Test
    void upgradeMathKeepsBiologicalAscensionSeparate() {
        BigNumber baseParallel = BiologicalUpgradeMath.parallel(BigInteger.ONE, false);
        BigNumber ascendedParallel = BiologicalUpgradeMath.parallel(BigInteger.ONE, true);
        BigNumber baseOutput = BiologicalUpgradeMath.output(BigInteger.ONE, false);
        BigNumber ascendedOutput = BiologicalUpgradeMath.output(BigInteger.ONE, true);

        assertEquals(0, ascendedParallel.compareTo(baseParallel.deepCopy().multiplySmallInteger(2L)));
        assertEquals(0, ascendedOutput.compareTo(baseOutput.deepCopy().multiplySmallInteger(2L)));
        assertEquals(0, BiologicalUpgradeMath.energy(BigNumber.valueOf(100), BigInteger.ONE, true)
                .compareTo(BiologicalUpgradeMath.energy(BigNumber.valueOf(100), BigInteger.ONE, false)
                        .multiply(new BigNumber("0.5"))));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(999_999), BigNumber.ZERO));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(1_000_000), BigNumber.ZERO));
        assertTrue(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(1_000_000), BigNumber.valueOf(1_000_000)));
    }

    @Test
    void lootInventoryRetainsLargeCountsAndComponents() {
        ItemStack stack = new ItemStack(Items.ROTTEN_FLESH);
        BiologicalLootInventory inventory = new BiologicalLootInventory();
        inventory.add(stack, BigNumber.scientific("1", "10000"));
        inventory.add(stack, BigNumber.valueOf(7));

        assertEquals(1, inventory.entries().size());
        assertEquals(0, inventory.entries().getFirst().amount().compareTo(BigNumber.scientific("1", "10000")));
        assertEquals(Integer.MAX_VALUE, inventory.getStackInSlot(0).getCount());
        assertEquals(64, inventory.extract(0, 64, true).getCount());
        assertEquals(Integer.MAX_VALUE, inventory.getStackInSlot(0).getCount());
    }

    @Test
    void fixedDropCopiesTheConfiguredIdentityAndWholeYield() {
        ItemStack stack = new ItemStack(Items.ROTTEN_FLESH, 2);
        BigNumber count = BigNumber.valueOf(3);

        var drop = new BiologicalLootSimulator.PredictedDrop(stack, count);
        stack.shrink(2);
        count.add(BigNumber.valueOf(7));

        assertTrue(drop.stack().is(Items.ROTTEN_FLESH));
        assertEquals(1, drop.stack().getCount());
        assertEquals(0, BigNumber.valueOf(3).compareTo(drop.amountPerInput()));
    }

    @Test
    void playerCanChooseExactlyOnePredictedOutput() {
        List<BiologicalLootSimulator.PredictedDrop> drops = List.of(
                new BiologicalLootSimulator.PredictedDrop(new ItemStack(Items.ROTTEN_FLESH),
                        BigNumber.valueOf(2)),
                new BiologicalLootSimulator.PredictedDrop(new ItemStack(Items.BONE),
                        BigNumber.valueOf(1)));

        BiologicalLootSimulator.PredictedDrop selected = BiologicalLootSimulator.selectDrop(drops, 1);

        assertTrue(selected.stack().is(Items.BONE));
        assertEquals(0, selected.amountPerInput().compareTo(new BigNumber(1)));
        assertEquals(null, BiologicalLootSimulator.selectDrop(drops, -1));
        assertEquals(null, BiologicalLootSimulator.selectDrop(drops, 2));
    }
}
