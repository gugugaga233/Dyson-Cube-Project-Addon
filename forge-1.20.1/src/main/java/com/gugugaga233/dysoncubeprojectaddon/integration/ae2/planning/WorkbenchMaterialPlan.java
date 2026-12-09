package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record WorkbenchMaterialPlan<K>(WorkbenchBatchPlan<K> plan, List<Material<K>> materials) {
    public WorkbenchMaterialPlan {
        materials = List.copyOf(materials);
    }

    public static <K> WorkbenchMaterialPlan<K> from(WorkbenchBatchPlan<K> plan,
                                                   Map<K, CraftingQuantity> available,
                                                   Map<String, WorkbenchRecipe<K>> recipes) {
        Map<K, CraftingQuantity> needed = new LinkedHashMap<>();
        needed.put(plan.target(), plan.requestedAmount());
        Map<K, CraftingQuantity> crafted = new LinkedHashMap<>();
        plan.recipeOperations().forEach((id, count) -> {
            WorkbenchRecipe<K> recipe = recipes.get(id);
            if (recipe == null) throw new PlanningFallback("preview recipe identity changed");
            crafted.merge(recipe.output(), recipe.outputAmount().multiply(count), CraftingQuantity::add);
            recipe.inputs().forEach((key, amount) -> needed.merge(
                    key, amount.multiply(count), CraftingQuantity::add));
        });
        List<Material<K>> materials = new ArrayList<>();
        needed.forEach((key, amount) -> {
            CraftingQuantity availableAmount = available.getOrDefault(key, CraftingQuantity.zero());
            CraftingQuantity craftableAmount = crafted.getOrDefault(key, CraftingQuantity.zero());
            CraftingQuantity missing = plan.missingInputs().getOrDefault(key, CraftingQuantity.zero());
            materials.add(new Material<>(key, amount, availableAmount, missing, craftableAmount));
        });
        return new WorkbenchMaterialPlan<>(plan, materials);
    }

    public record Material<K>(K key, CraftingQuantity needed, CraftingQuantity available,
                               CraftingQuantity missing, CraftingQuantity craftable) {
    }
}
