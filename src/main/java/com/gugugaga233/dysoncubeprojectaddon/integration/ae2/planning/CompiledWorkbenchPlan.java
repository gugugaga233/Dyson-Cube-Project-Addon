package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Immutable, execution-ready view of one workbench planning request. */
public record CompiledWorkbenchPlan<K>(
        K target,
        CraftingQuantity requestedAmount,
        CraftingQuantity availableTargetAmount,
        Map<K, CraftingQuantity> inputDebits,
        Map<K, CraftingQuantity> finalOutputs,
        Map<String, CraftingQuantity> recipeOperations,
        int visitedNodes) {

    public CompiledWorkbenchPlan {
        target = Objects.requireNonNull(target, "target");
        Objects.requireNonNull(requestedAmount, "requestedAmount");
        Objects.requireNonNull(availableTargetAmount, "availableTargetAmount");
        inputDebits = Map.copyOf(inputDebits);
        finalOutputs = Map.copyOf(finalOutputs);
        recipeOperations = Map.copyOf(recipeOperations);
        K finalTarget = target;
        CraftingQuantity plannedTarget = availableTargetAmount.add(
                finalOutputs.getOrDefault(target, CraftingQuantity.zero()));
        if (visitedNodes < 0 || plannedTarget.compareTo(requestedAmount) < 0) {
            throw new IllegalArgumentException("compiled plan does not satisfy the request");
        }
    }

    public static <K> CompiledWorkbenchPlan<K> from(WorkbenchBatchPlan<K> plan) {
        Objects.requireNonNull(plan, "plan");
        if (!plan.missingInputs().isEmpty()) {
            throw new PlanningFallback(PlanningFallback.Reason.MISSING_INPUTS,
                    "workbench plan is missing inputs: " + plan.missingInputs());
        }
        if (!plan.isComplete()) throw new PlanningFallback("workbench plan is incomplete");
        Map<K, CraftingQuantity> inputs = new LinkedHashMap<>(plan.stockUsed());
        CraftingQuantity alreadyAvailable = inputs.remove(plan.target());
        Map<K, CraftingQuantity> outputs = new LinkedHashMap<>(plan.surplusOutputs());
        outputs.remove(plan.target());
        if (!plan.craftedAmount().isZero()) outputs.put(plan.target(), plan.craftedAmount());
        return new CompiledWorkbenchPlan<>(plan.target(), plan.requestedAmount(),
                alreadyAvailable == null ? CraftingQuantity.zero() : alreadyAvailable,
                inputs, outputs, plan.recipeOperations(), plan.visitedNodes());
    }

    public boolean requiresExecution() {
        return !finalOutputs.isEmpty();
    }
}
