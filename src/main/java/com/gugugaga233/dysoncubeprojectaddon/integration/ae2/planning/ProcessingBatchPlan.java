package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import appeng.api.stacks.AEItemKey;
import java.util.Map;
import java.util.Objects;

public record ProcessingBatchPlan(
        ProcessingPatternSpec pattern,
        AEItemKey requestedOutput,
        CraftingQuantity requestedAmount,
        CraftingQuantity operationCount,
        Map<AEItemKey, CraftingQuantity> availableInputs,
        Map<AEItemKey, CraftingQuantity> inputDebits,
        Map<AEItemKey, CraftingQuantity> outputs,
        Map<AEItemKey, CraftingQuantity> missingInputs,
        CraftingQuantity availableEnergyFe,
        CraftingQuantity energyRequiredFe,
        CraftingQuantity missingEnergyFe) {

    public ProcessingBatchPlan {
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(requestedOutput, "requestedOutput");
        ProcessingPatternSpec.requireWholeCount(requestedAmount, "requestedAmount", false);
        ProcessingPatternSpec.requireWholeCount(operationCount, "operationCount", false);
        availableInputs = Map.copyOf(availableInputs);
        inputDebits = Map.copyOf(inputDebits);
        outputs = Map.copyOf(outputs);
        missingInputs = Map.copyOf(missingInputs);
        Objects.requireNonNull(availableEnergyFe, "availableEnergyFe");
        Objects.requireNonNull(energyRequiredFe, "energyRequiredFe");
        Objects.requireNonNull(missingEnergyFe, "missingEnergyFe");
        availableInputs.forEach((key, amount) -> {
            Objects.requireNonNull(key, "available input key");
            ProcessingPatternSpec.requireWholeCount(amount, "available input", true);
        });
        CraftingQuantity yield = pattern.outputsPerOperation().get(requestedOutput);
        CraftingQuantity plannedOutput = outputs.get(requestedOutput);
        if (yield == null || plannedOutput == null || !operationCount.equals(requestedAmount.ceilDivideByRecipeYield(yield))
                || !inputDebits.equals(ProcessingBatchPlanner.scale(pattern.inputsPerOperation(), operationCount))
                || !outputs.equals(ProcessingBatchPlanner.scale(pattern.outputsPerOperation(), operationCount))
                || plannedOutput.compareTo(requestedAmount) < 0
                || !energyRequiredFe.equals(pattern.energyPerOperationFe().multiply(operationCount))
                || missingEnergyFe.compareTo(energyRequiredFe) > 0) {
            throw new IllegalArgumentException("processing plan does not match the specified operation batch");
        }
        Map<AEItemKey, CraftingQuantity> expectedMissing = ProcessingBatchPlanner.findMissingInputs(
                inputDebits, availableInputs);
        if (!missingInputs.equals(expectedMissing)) {
            throw new IllegalArgumentException("missing inputs do not match the inventory snapshot");
        }
        CraftingQuantity expectedMissingEnergy = availableEnergyFe.compareTo(energyRequiredFe) >= 0
                ? CraftingQuantity.zero() : energyRequiredFe.subtract(availableEnergyFe);
        if (!missingEnergyFe.equals(expectedMissingEnergy)) {
            throw new IllegalArgumentException("missing energy does not match the energy snapshot");
        }
    }

    public boolean isReady() {
        return missingInputs.isEmpty() && missingEnergyFe.isZero();
    }
}
