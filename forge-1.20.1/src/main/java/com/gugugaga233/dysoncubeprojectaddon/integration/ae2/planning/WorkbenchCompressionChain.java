package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class WorkbenchCompressionChain {
    private static final CraftingQuantity NINE = CraftingQuantity.of(9);
    private static final int MAX_STEPS = 128;

    private WorkbenchCompressionChain() {}

    public static <K> WorkbenchMaterialPlan<K> plan(K target, CraftingQuantity requested,
            Map<K, CraftingQuantity> available, Function<K, List<WorkbenchRecipe<K>>> load) {
        K leaf = target;
        int steps = 0;
        var visited = new HashSet<K>();
        for (; steps <= MAX_STEPS; steps++) {
            if (!visited.add(leaf)) return null;
            var recipes = load.apply(leaf);
            if (recipes.isEmpty()) break;
            if (steps > 0 && available.getOrDefault(leaf, CraftingQuantity.zero()).signum() > 0) return null;
            if (recipes.size() != 1) return null;
            var recipe = recipes.get(0);
            if (!recipe.compression() || !recipe.safeToExpand() || !recipe.output().equals(leaf)
                    || !recipe.outputAmount().equals(CraftingQuantity.one()) || recipe.inputs().size() != 1) return null;
            var input = recipe.inputs().entrySet().iterator().next();
            if (!input.getValue().equals(NINE)) return null;
            leaf = input.getKey();
        }
        if (steps < 2 || steps > MAX_STEPS) return null;
        return planVerified(target, leaf, steps, requested, available);
    }

    public static <K> WorkbenchMaterialPlan<K> planVerified(K target, K leaf, int steps,
            CraftingQuantity requested, Map<K, CraftingQuantity> available) {
        var factor = CraftingQuantity.compressionFactor(steps);
        var needed = requested.multiply(factor);
        String id = "dyson-compression-chain/" + steps;
        var material = new WorkbenchRecipe<>(id, target, CraftingQuantity.one(), Map.of(leaf, factor), true);
        var leafStock = available.getOrDefault(leaf, CraftingQuantity.zero()).min(needed);
        var missing = leafStock.compareTo(needed) < 0 ? Map.of(leaf, needed.subtract(leafStock))
                : Map.<K, CraftingQuantity>of();
        var used = leafStock.isZero() ? Map.<K, CraftingQuantity>of() : Map.of(leaf, leafStock);
        var plan = new WorkbenchBatchPlan<>(target, requested, requested, missing, used, Map.of(),
                Map.of(id, requested), steps + 1);
        return WorkbenchMaterialPlan.from(plan, available, Map.of(id, material));
    }
}
