package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import appeng.api.stacks.AEItemKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class ProcessingBatchPlanner {
    public ProcessingBatchPlan plan(
            ProcessingPatternSpec pattern,
            AEItemKey requestedOutput,
            CraftingQuantity requested,
            Map<AEItemKey, CraftingQuantity> availableInputs,
            CraftingQuantity availableEnergyFe) {
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(requestedOutput, "requestedOutput");
        Objects.requireNonNull(availableInputs, "availableInputs");
        Objects.requireNonNull(availableEnergyFe, "availableEnergyFe");
        ProcessingPatternSpec.requireWholeCount(requested, "requested", false);
        availableInputs.forEach((key, amount) -> {
            Objects.requireNonNull(key, "available input key");
            ProcessingPatternSpec.requireWholeCount(amount, "available input", true);
        });

        CraftingQuantity outputPerOperation = pattern.outputsPerOperation().get(requestedOutput);
        if (outputPerOperation == null) {
            throw new PlanningFallback(PlanningFallback.Reason.UNSUPPORTED_RECIPE,
                    "requested output is not produced by the processing pattern");
        }

        CraftingQuantity operations = requested.ceilDivideByRecipeYield(outputPerOperation);
        Map<AEItemKey, CraftingQuantity> debits = scale(pattern.inputsPerOperation(), operations);
        Map<AEItemKey, CraftingQuantity> outputs = scale(pattern.outputsPerOperation(), operations);
        Map<AEItemKey, CraftingQuantity> stock = Map.copyOf(availableInputs);
        Map<AEItemKey, CraftingQuantity> missing = findMissingInputs(debits, stock);

        CraftingQuantity energyRequired = pattern.energyPerOperationFe().multiply(operations);
        CraftingQuantity missingEnergy = availableEnergyFe.compareTo(energyRequired) >= 0
                ? CraftingQuantity.zero() : energyRequired.subtract(availableEnergyFe);
        return new ProcessingBatchPlan(pattern, requestedOutput, requested, operations,
                stock, debits, outputs, missing, availableEnergyFe, energyRequired, missingEnergy);
    }

    static Map<AEItemKey, CraftingQuantity> scale(
            Map<AEItemKey, CraftingQuantity> perOperation, CraftingQuantity operations) {
        Map<AEItemKey, CraftingQuantity> result = new LinkedHashMap<>();
        perOperation.forEach((key, amount) -> result.put(key, amount.multiply(operations)));
        return Map.copyOf(result);
    }

    static Map<AEItemKey, CraftingQuantity> findMissingInputs(
            Map<AEItemKey, CraftingQuantity> debits,
            Map<AEItemKey, CraftingQuantity> availableInputs) {
        Map<AEItemKey, CraftingQuantity> missing = new LinkedHashMap<>();
        debits.forEach((key, amount) -> {
            CraftingQuantity available = availableInputs.getOrDefault(key, CraftingQuantity.zero());
            ProcessingPatternSpec.requireWholeCount(available, "available input", true);
            if (available.compareTo(amount) < 0) missing.put(key, amount.subtract(available));
        });
        return Map.copyOf(missing);
    }
}
