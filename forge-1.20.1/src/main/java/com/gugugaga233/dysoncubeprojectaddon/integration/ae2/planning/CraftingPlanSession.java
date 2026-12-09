package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

public final class CraftingPlanSession<K> {
    private final int maxNodes;
    private final long startedAtNanos = System.nanoTime();
    private final long budgetNanos;
    private final Map<K, List<WorkbenchRecipe<K>>> candidates = new HashMap<>();
    private final Set<K> visited = new HashSet<>();
    private int visitedNodes;

    public CraftingPlanSession(int maxNodes, long budgetNanos) {
        if (maxNodes < 1) {
            throw new IllegalArgumentException("maxNodes must be positive");
        }
        if (budgetNanos < 1) {
            throw new IllegalArgumentException("budgetNanos must be positive");
        }
        this.maxNodes = maxNodes;
        this.budgetNanos = budgetNanos;
    }

    public List<WorkbenchRecipe<K>> candidates(K output,
                                                Function<? super K, ? extends List<WorkbenchRecipe<K>>> loader) {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(loader, "loader");
        checkBudget();
        return candidates.computeIfAbsent(output, key -> {
            List<WorkbenchRecipe<K>> loaded = loader.apply(key);
            return loaded == null ? List.of() : List.copyOf(loaded);
        });
    }

    public void visitNode(K key) {
        if (visited.add(Objects.requireNonNull(key, "key"))) {
            if (++visitedNodes > maxNodes) {
                throw new PlanningFallback("node budget exceeded");
            }
        }
        checkBudget();
    }

    public int visitedNodes() {
        return visitedNodes;
    }

    public void checkBudget() {
        if (System.nanoTime() - startedAtNanos > budgetNanos) {
            throw new PlanningFallback("planning time budget exceeded");
        }
    }
}
