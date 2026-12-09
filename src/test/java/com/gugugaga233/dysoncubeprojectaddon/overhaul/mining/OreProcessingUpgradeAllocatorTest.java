package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingUpgradeAllocatorTest {
    @Test
    void unfundedFractionalEnergyUsesTheExistingNoEnergyFallbackWithoutSearchingForever() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertArrayEquals(
                OreProcessingUpgradeAllocator.evenly(BigInteger.ZERO, BigInteger.ZERO,
                        BigInteger.ZERO, BigInteger.valueOf(5)),
                OreProcessingUpgradeAllocator.smart(BigInteger.ZERO, BigInteger.ZERO,
                        BigInteger.ZERO, BigInteger.valueOf(5), BigNumber.valueOf(10_000),
                        BigNumber.fromBigDecimal(new BigDecimal("0.5")), 12_000)));
    }

    @Test
    void evenlyDistributesSmallPointPoolsWithoutLosingPoints() {
        assertArrayEquals(new BigInteger[]{BigInteger.TWO, BigInteger.ONE, BigInteger.ONE},
                OreProcessingUpgradeAllocator.evenly(BigInteger.ZERO, BigInteger.ZERO,
                        BigInteger.ZERO, BigInteger.valueOf(4)));
    }

    @Test
    void maxUsesAllRemainingPointsForTheSelectedUpgrade() {
        assertArrayEquals(new BigInteger[]{BigInteger.ZERO, BigInteger.valueOf(7), BigInteger.ZERO},
                OreProcessingUpgradeAllocator.maximizeOne(BigInteger.ZERO, BigInteger.ZERO,
                        BigInteger.ZERO, BigInteger.valueOf(7), "output"));
    }

    @Test
    void smartAllocationNeverExceedsAvailablePoints() {
        BigInteger[] result = OreProcessingUpgradeAllocator.smart(BigInteger.ZERO, BigInteger.ZERO,
                BigInteger.ZERO, BigInteger.valueOf(3),
                BigNumber.valueOf(100), BigNumber.valueOf(12_000), 12_000);
        BigInteger allocated = result[0].add(result[1]).add(result[2]);
        assertTrue(allocated.compareTo(BigInteger.valueOf(3)) <= 0);
        assertTrue(result[0].signum() > 0 || result[2].signum() > 0);
    }

    @Test
    void maxAllocationCanExceedTheOldIntLimit() {
        BigInteger points = BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.valueOf(100));
        BigInteger[] result = OreProcessingUpgradeAllocator.maximizeOne(BigInteger.ZERO,
                BigInteger.ZERO, BigInteger.ZERO, points, "parallel");
        assertArrayEquals(new BigInteger[]{points, BigInteger.ZERO, BigInteger.ZERO}, result);
    }

    @Test
    void smartAllocationUsesLargePointCountsWithoutNarrowingToInt() {
        BigInteger points = BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.valueOf(500));
        BigInteger[] result = OreProcessingUpgradeAllocator.smart(BigInteger.ZERO, BigInteger.ZERO,
                BigInteger.ZERO, points, BigNumber.scientific("1", "100"),
                BigNumber.valueOf(12_000), 12_000);
        assertTrue(result[0].add(result[1]).add(result[2]).compareTo(points) <= 0);
    }
}
