package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class OreProcessingUpgradeAllocator {
    private OreProcessingUpgradeAllocator() {
    }

    public static BigInteger[] evenly(BigInteger parallel, BigInteger output, BigInteger energy,
                                      BigInteger points) {
        BigInteger[] levels = {validLevel(parallel), validLevel(output), validLevel(energy)};
        BigInteger remaining = nonNegative(points);
        while (remaining.signum() > 0) {
            BigInteger minimum = levels[0].min(levels[1]).min(levels[2]);
            int count = 0;
            BigInteger next = null;
            for (BigInteger level : levels) {
                if (level.equals(minimum)) count++;
                else if (next == null || level.compareTo(next) < 0) next = level;
            }
            if (next == null) {
                BigInteger[] divided = remaining.divideAndRemainder(BigInteger.valueOf(count));
                for (int index = 0; index < levels.length; index++) {
                    if (levels[index].equals(minimum)) {
                        levels[index] = levels[index].add(divided[0]);
                        if (divided[1].signum() > 0) {
                            levels[index] = levels[index].add(BigInteger.ONE);
                            divided[1] = divided[1].subtract(BigInteger.ONE);
                        }
                    }
                }
                break;
            }
            BigInteger cost = next.subtract(minimum).multiply(BigInteger.valueOf(count));
            if (remaining.compareTo(cost) < 0) {
                BigInteger[] divided = remaining.divideAndRemainder(BigInteger.valueOf(count));
                for (int index = 0; index < levels.length; index++) {
                    if (levels[index].equals(minimum)) {
                        levels[index] = levels[index].add(divided[0]);
                        if (divided[1].signum() > 0) {
                            levels[index] = levels[index].add(BigInteger.ONE);
                            divided[1] = divided[1].subtract(BigInteger.ONE);
                        }
                    }
                }
                break;
            }
            for (int index = 0; index < levels.length; index++) {
                if (levels[index].equals(minimum)) levels[index] = next;
            }
            remaining = remaining.subtract(cost);
        }
        return levels;
    }

    public static BigInteger[] maximizeOne(BigInteger parallel, BigInteger output, BigInteger energy,
                                           BigInteger points, String target) {
        BigInteger[] levels = {validLevel(parallel), validLevel(output), validLevel(energy)};
        int index = switch (target) {
            case "parallel" -> 0;
            case "output" -> 1;
            case "energy" -> 2;
            default -> -1;
        };
        if (index >= 0) levels[index] = levels[index].add(nonNegative(points));
        return levels;
    }

    public static BigInteger[] smart(BigInteger parallel, BigInteger output, BigInteger energy,
                                     BigInteger points, BigNumber pendingInput,
                                     BigNumber availableEnergy, long costPerOre) {
        BigInteger[] current = {validLevel(parallel), validLevel(output), validLevel(energy)};
        if (pendingInput == null || pendingInput.signum() <= 0
                || (costPerOre > 0 && (availableEnergy == null
                    || availableEnergy.compareTo(BigNumber.valueOf(1)) < 0))) {
            return evenly(parallel, output, energy, points);
        }

        BigInteger availablePoints = nonNegative(points);
        if (availablePoints.signum() == 0) return current;
        BigInteger requiredParallel = OreProcessingMath.minimumParallelLevel(pendingInput);
        BigInteger parallelNeeded = requiredParallel.subtract(current[0]).max(BigInteger.ZERO);
        BigInteger energyNeeded = costPerOre > 0
                ? OreProcessingMath.minimumEnergyLevel(pendingInput, availableEnergy, costPerOre)
                    .subtract(current[2]).max(BigInteger.ZERO)
                : BigInteger.ZERO;
        BigInteger processingNeeded = parallelNeeded.add(energyNeeded);
        BigInteger processBudget = availablePoints.min(processingNeeded);
        BigInteger outputBudget = availablePoints.subtract(processBudget);

        if (costPerOre > 0) {
            SmartSplit split = bestSplit(processBudget, current, pendingInput,
                    availableEnergy, costPerOre);
            current[0] = current[0].add(split.parallelAdd());
            current[2] = current[2].add(split.energyAdd());
        } else {
            current[0] = current[0].add(processBudget.min(parallelNeeded));
        }
        current[1] = current[1].add(outputBudget);
        return current;
    }

    private static SmartSplit bestSplit(BigInteger budget, BigInteger[] current, BigNumber input,
                                        BigNumber availableEnergy, long costPerOre) {
        BigInteger low = BigInteger.ZERO;
        BigInteger high = budget;
        while (low.compareTo(high) < 0) {
            BigInteger middle = low.add(high).shiftRight(1);
            BigNumber parallelCapacity = OreProcessingMath.parallelCapacity(current[0].add(middle));
            BigNumber energyCapacity = OreProcessingMath.maxBatchByEnergy(availableEnergy,
                    costPerOre, current[2].add(budget.subtract(middle)));
            if (parallelCapacity.compareTo(energyCapacity) >= 0) high = middle;
            else low = middle.add(BigInteger.ONE);
        }

        BigInteger bestParallel = low;
        BigNumber bestBatch = batchAt(bestParallel, budget, current, input,
                availableEnergy, costPerOre);
        if (low.signum() > 0) {
            BigNumber previousBatch = batchAt(low.subtract(BigInteger.ONE), budget, current, input,
                    availableEnergy, costPerOre);
            if (previousBatch.compareTo(bestBatch) > 0) {
                bestParallel = low.subtract(BigInteger.ONE);
                bestBatch = previousBatch;
            }
        }
        return new SmartSplit(bestParallel, budget.subtract(bestParallel), bestBatch);
    }

    private static BigNumber batchAt(BigInteger parallelAdd, BigInteger budget, BigInteger[] current,
                                     BigNumber input, BigNumber availableEnergy,
                                     long costPerOre) {
        BigNumber parallelCapacity = OreProcessingMath.parallelCapacity(current[0].add(parallelAdd));
        BigNumber energyCapacity = OreProcessingMath.maxBatchByEnergy(availableEnergy,
                costPerOre, current[2].add(budget.subtract(parallelAdd)));
        return minimum(input, minimum(parallelCapacity, energyCapacity));
    }

    private static BigNumber minimum(BigNumber first, BigNumber second) {
        return first.compareTo(second) <= 0 ? first : second;
    }

    private static BigInteger nonNegative(BigInteger value) {
        return value == null ? BigInteger.ZERO : value.max(BigInteger.ZERO);
    }

    private static BigInteger validLevel(BigInteger level) {
        return level == null ? BigInteger.ZERO : level.max(BigInteger.ZERO);
    }

    private record SmartSplit(BigInteger parallelAdd, BigInteger energyAdd, BigNumber batch) {
    }
}
