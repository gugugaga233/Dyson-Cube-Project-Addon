package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.Map;
import java.util.Objects;

public record WorkbenchRecipe<K>(String id, K output, CraftingQuantity outputAmount,
                                Map<K, CraftingQuantity> inputs, boolean safeToExpand, boolean compression) {
    public WorkbenchRecipe(String id, K output, CraftingQuantity outputAmount, Map<K, CraftingQuantity> inputs,
                           boolean safeToExpand) {
        this(id, output, outputAmount, inputs, safeToExpand, false);
    }

    public WorkbenchRecipe {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(output, "output");
        if (id.isBlank()) throw new IllegalArgumentException("recipe id must be valid");
        outputAmount = requirePositive(outputAmount, "outputAmount");
        Objects.requireNonNull(inputs, "inputs");
        inputs.forEach((key, amount) -> {
            Objects.requireNonNull(key, "recipe input key");
            requirePositive(amount, "recipe input");
        });
        inputs = Map.copyOf(inputs);
        if (inputs.isEmpty()) throw new IllegalArgumentException("recipe must have at least one input");
    }

    private static CraftingQuantity requirePositive(CraftingQuantity value, String name) {
        Objects.requireNonNull(value, name);
        if (value.signum() <= 0) throw new IllegalArgumentException(name + " must be positive");
        return value;
    }
}
