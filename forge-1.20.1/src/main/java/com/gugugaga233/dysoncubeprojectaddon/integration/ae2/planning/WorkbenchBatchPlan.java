package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.Map;

public record WorkbenchBatchPlan<K>(K target, CraftingQuantity requestedAmount,
                                    CraftingQuantity craftedAmount,
                                    Map<K, CraftingQuantity> missingInputs,
                                    Map<K, CraftingQuantity> stockUsed,
                                    Map<K, CraftingQuantity> surplusOutputs,
                                    Map<String, CraftingQuantity> recipeOperations,
                                    int visitedNodes) {
    public WorkbenchBatchPlan {
        missingInputs = Map.copyOf(missingInputs);
        stockUsed = Map.copyOf(stockUsed);
        surplusOutputs = Map.copyOf(surplusOutputs);
        recipeOperations = Map.copyOf(recipeOperations);
    }

    public CraftingQuantity stockedTargetAmount() {
        return stockUsed.getOrDefault(target, CraftingQuantity.zero());
    }

    public CraftingQuantity totalTargetOutput() {
        return stockedTargetAmount().add(craftedAmount);
    }

    public boolean isComplete() {
        return missingInputs.isEmpty() && totalTargetOutput().compareTo(requestedAmount) >= 0;
    }

    public CompiledWorkbenchPlan<K> compile() {
        return CompiledWorkbenchPlan.from(this);
    }
}
