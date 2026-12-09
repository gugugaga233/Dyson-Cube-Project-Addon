package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import sonar.fluxnetworks.api.energy.BigNumber;

/**
 * Owns the extract, charge and rollback boundary for one processing batch.
 * The block entity only applies outputs after this transaction commits.
 */
final class OreProcessingBatchExecutor {
    private OreProcessingBatchExecutor() {
    }

    static Result execute(OreProcessingInputInventory inventory,
                          List<OreProcessingHubBlockEntity.PlanEntry> requested,
                          Function<BigNumber, BigNumber> energyCost,
                          EnergyConsumer energyConsumer) {
        Map<ResourceLocation, BigNumber> originalAmounts = new LinkedHashMap<>();
        Throwable pendingFailure = null;
        inventory.beginBatch();
        try {
            for (OreProcessingHubBlockEntity.PlanEntry entry : requested) {
                originalAmounts.putIfAbsent(entry.inputId(), inventory.getItemAmount(entry.inputId()));
            }
            return executeBatch(inventory, requested, energyCost, energyConsumer, originalAmounts);
        } catch (RuntimeException | Error failure) {
            pendingFailure = failure;
            try {
                restore(inventory, originalAmounts);
            } catch (RuntimeException | Error rollbackFailure) {
                if (rollbackFailure != failure) failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        } finally {
            try {
                inventory.endBatch();
            } catch (RuntimeException | Error saveFailure) {
                if (pendingFailure == null) {
                    try {
                        restore(inventory, originalAmounts);
                    } catch (RuntimeException | Error rollbackFailure) {
                        if (rollbackFailure != saveFailure) saveFailure.addSuppressed(rollbackFailure);
                    }
                    throw saveFailure;
                }
                if (saveFailure != pendingFailure) pendingFailure.addSuppressed(saveFailure);
            }
        }
    }

    private static Result executeBatch(OreProcessingInputInventory inventory,
                                       List<OreProcessingHubBlockEntity.PlanEntry> requested,
                                       Function<BigNumber, BigNumber> energyCost,
                                       EnergyConsumer energyConsumer,
                                       Map<ResourceLocation, BigNumber> originalAmounts) {
        List<OreProcessingHubBlockEntity.PlanEntry> extracted = new ArrayList<>();
        BigNumber total = new BigNumber(0);
        for (OreProcessingHubBlockEntity.PlanEntry entry : requested) {
            BigNumber amount = inventory.extractItemExact(entry.inputId(),
                    entry.inputAmount(), false);
            if (amount.compareTo(entry.inputAmount()) != 0) {
                if (amount.signum() > 0) {
                    extracted.add(new OreProcessingHubBlockEntity.PlanEntry(
                            entry.inputId(), amount, entry.output()));
                }
                restore(inventory, originalAmounts);
                return new Result(false, true, true, new BigNumber(0), List.of());
            }
            extracted.add(new OreProcessingHubBlockEntity.PlanEntry(
                    entry.inputId(), amount, entry.output()));
            total.add(amount.deepCopy());
        }
        if (total.signum() <= 0) {
            return new Result(false, false, false, new BigNumber(0), List.of());
        }

        BigNumber cost = energyCost.apply(total.deepCopy());
        if (!energyConsumer.consume(cost.deepCopy())) {
            restore(inventory, originalAmounts);
            return new Result(false, true, false, cost, List.of());
        }
        return new Result(true, false, false, cost, List.copyOf(extracted));
    }

    private static void restore(OreProcessingInputInventory inventory,
                                Map<ResourceLocation, BigNumber> originalAmounts) {
        if (!inventory.restoreItems(originalAmounts)) {
            throw new IllegalStateException("Unable to restore ore processing inputs");
        }
    }

    @FunctionalInterface
    interface EnergyConsumer {
        boolean consume(BigNumber amount);
    }

    record Result(boolean committed, boolean rolledBack, boolean inputUnavailable,
                  BigNumber energyCost, List<OreProcessingHubBlockEntity.PlanEntry> entries) {
    }
}
