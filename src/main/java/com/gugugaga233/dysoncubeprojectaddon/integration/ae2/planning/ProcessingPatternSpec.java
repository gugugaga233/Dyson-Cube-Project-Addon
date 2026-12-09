package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import appeng.api.stacks.AEItemKey;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

public record ProcessingPatternSpec(
        ResourceLocation adapterId,
        ResourceLocation recipeId,
        AEItemKey patternKey,
        Map<AEItemKey, CraftingQuantity> inputsPerOperation,
        Map<AEItemKey, CraftingQuantity> outputsPerOperation,
        CraftingQuantity energyPerOperationFe) {

    public ProcessingPatternSpec {
        Objects.requireNonNull(adapterId, "adapterId");
        Objects.requireNonNull(recipeId, "recipeId");
        Objects.requireNonNull(patternKey, "patternKey");
        inputsPerOperation = positiveFiniteCounts(inputsPerOperation, "input");
        outputsPerOperation = positiveFiniteCounts(outputsPerOperation, "output");
        if (inputsPerOperation.isEmpty() || outputsPerOperation.isEmpty()) {
            throw new IllegalArgumentException("processing pattern needs inputs and outputs");
        }
        energyPerOperationFe = Objects.requireNonNull(energyPerOperationFe, "energyPerOperationFe");
        if (energyPerOperationFe.signum() < 0) {
            throw new IllegalArgumentException("energy per operation must not be negative");
        }
    }

    private static Map<AEItemKey, CraftingQuantity> positiveFiniteCounts(
            Map<AEItemKey, CraftingQuantity> counts, String name) {
        Objects.requireNonNull(counts, name + "sPerOperation");
        counts.forEach((key, amount) -> {
            Objects.requireNonNull(key, name + " key");
            requireWholeCount(amount, name + " amount", false);
            if (amount.compareTo(CraftingQuantity.of(Long.MAX_VALUE)) > 0) {
                throw new IllegalArgumentException(name + " per operation exceeds the finite recipe boundary");
            }
        });
        return Map.copyOf(counts);
    }

    static void requireWholeCount(CraftingQuantity value, String name, boolean allowZero) {
        Objects.requireNonNull(value, name);
        if ((!allowZero && value.isZero()) || !value.isWholeNumber()) {
            throw new IllegalArgumentException(name + " must be a "
                    + (allowZero ? "nonnegative" : "positive") + " whole count");
        }
    }
}
