package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.function.Function;

public final class WorkbenchBatchPlanner<K> {
    private static final int MAX_RECIPE_ATTEMPTS = 256;
    private final Function<? super K, ? extends List<WorkbenchRecipe<K>>> recipeLoader;

    public WorkbenchBatchPlanner(Function<? super K, ? extends List<WorkbenchRecipe<K>>> recipeLoader) {
        this.recipeLoader = Objects.requireNonNull(recipeLoader, "recipeLoader");
    }

    public WorkbenchBatchPlan<K> plan(K target, CraftingQuantity requestedAmount,
                                      Map<K, CraftingQuantity> available,
                                      CraftingPlanSession<K> session) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(requestedAmount, "requestedAmount");
        Objects.requireNonNull(available, "available");
        Objects.requireNonNull(session, "session");
        if (requestedAmount.signum() <= 0) {
            throw new IllegalArgumentException("requestedAmount must be positive");
        }

        Map<K, Integer> choices = new LinkedHashMap<>();
        WorkbenchBatchPlan<K> incomplete = null;
        String rejected = "no expandable workbench recipe";
        for (int attempt = 0; attempt < MAX_RECIPE_ATTEMPTS; attempt++) {
            session.checkBudget();
            Map<K, Integer> alternatives = new LinkedHashMap<>();
            try {
                WorkbenchBatchPlan<K> candidate = planSelected(
                        target, requestedAmount, available, session, choices, alternatives, false);
                if (candidate.isComplete()) return candidate;
                if (incomplete == null) incomplete = candidate;
                if (!alternatives.isEmpty()) {
                    WorkbenchBatchPlan<K> mixed = planSelected(
                            target, requestedAmount, available, session, choices, alternatives, true);
                    if (mixed.isComplete()) return mixed;
                    WorkbenchBatchPlan<K> nested = new WorkbenchMixedAllocator<>(
                            recipeLoader, session, choices, alternatives).plan(
                            target, requestedAmount, positiveCopy(available));
                    if (nested != null) return nested;
                }
            } catch (RejectedRecipe failure) {
                rejected = failure.getMessage();
            }
            if (!advanceChoices(choices, alternatives)) {
                if (incomplete != null) return incomplete;
                throw new PlanningFallback(rejected);
            }
        }
        throw new PlanningFallback("recipe choice budget exceeded");
    }

    private WorkbenchBatchPlan<K> planSelected(
            K target, CraftingQuantity requestedAmount, Map<K, CraftingQuantity> available,
            CraftingPlanSession<K> session, Map<K, Integer> choices, Map<K, Integer> alternatives,
            boolean mixStockedPatterns) {
        Map<K, CraftingQuantity> stock = positiveCopy(available);
        CraftingQuantity targetStock = stock.getOrDefault(target, CraftingQuantity.zero())
                .min(requestedAmount);
        if (targetStock.compareTo(requestedAmount) == 0) {
            return new WorkbenchBatchPlan<>(target, requestedAmount, CraftingQuantity.zero(), Map.of(),
                    Map.of(target, targetStock), Map.of(), Map.of(), 0);
        }

        Map<K, WorkbenchRecipe<K>> selectedRecipes = resolveRequiredRecipes(
                target, requestedAmount, stock, session, choices, alternatives);
        List<K> topologicalOrder = topologicalOrder(selectedRecipes);
        Map<K, CraftingQuantity> demands = new LinkedHashMap<>();
        Map<K, CraftingQuantity> missingInputs = new LinkedHashMap<>();
        Map<K, CraftingQuantity> stockUsed = new LinkedHashMap<>();
        Map<K, CraftingQuantity> surplusOutputs = new LinkedHashMap<>();
        Map<String, CraftingQuantity> operations = new LinkedHashMap<>();
        Set<K> processed = new HashSet<>();
        demands.put(target, requestedAmount);
        CraftingQuantity craftedTarget = CraftingQuantity.zero();

        for (K key : topologicalOrder) {
            session.checkBudget();
            processed.add(key);
            CraftingQuantity demand = demands.getOrDefault(key, CraftingQuantity.zero());
            if (demand.isZero()) continue;

            CraftingQuantity availableAmount = stock.getOrDefault(key, CraftingQuantity.zero());
            CraftingQuantity used = availableAmount.min(demand);
            if (!used.isZero()) {
                merge(stockUsed, key, used);
                stock.put(key, availableAmount.subtract(used));
            }
            CraftingQuantity remaining = demand.subtract(used);
            if (remaining.isZero()) continue;

            WorkbenchRecipe<K> recipe = selectedRecipes.get(key);
            if (recipe == null) {
                if (key.equals(target)) {
                    throw new RejectedRecipe("target has no expandable workbench recipe: " + target);
                }
                merge(missingInputs, key, remaining);
                continue;
            }

            CraftingQuantity stockedProduction = mixStockedPatterns
                    ? consumeStockedPatterns(key, recipe, remaining, stock, demands, processed,
                    selectedRecipes, stockUsed, operations, session) : CraftingQuantity.zero();
            if (!stockedProduction.isZero()) {
                if (key.equals(target)) craftedTarget = stockedProduction;
                if (stockedProduction.compareTo(remaining) >= 0) {
                    CraftingQuantity excess = stockedProduction.subtract(remaining);
                    if (!excess.isZero()) merge(surplusOutputs, key, excess);
                    continue;
                }
                remaining = remaining.subtract(stockedProduction);
            }

            CraftingQuantity batches = remaining.ceilDivideByRecipeYield(recipe.outputAmount());
            merge(operations, recipe.id(), batches);
            CraftingQuantity produced = batches.multiply(recipe.outputAmount());
            if (produced.compareTo(remaining) < 0) {
                throw new PlanningFallback("recipe batch cannot reach requested output at Flux precision");
            }
            if (key.equals(target)) craftedTarget = craftedTarget.add(produced);
            CraftingQuantity excess = produced.subtract(remaining);
            if (!excess.isZero()) merge(surplusOutputs, key, excess);
            for (Map.Entry<K, CraftingQuantity> input : recipe.inputs().entrySet()) {
                merge(demands, input.getKey(), input.getValue().multiply(batches));
            }
        }
        return new WorkbenchBatchPlan<>(target, requestedAmount, craftedTarget, missingInputs,
                stockUsed, surplusOutputs, operations, session.visitedNodes());
    }

    private CraftingQuantity consumeStockedPatterns(
            K output, WorkbenchRecipe<K> preferred, CraftingQuantity demand,
            Map<K, CraftingQuantity> stock, Map<K, CraftingQuantity> demands, Set<K> processed,
            Map<K, WorkbenchRecipe<K>> selected, Map<K, CraftingQuantity> stockUsed,
            Map<String, CraftingQuantity> operations,
            CraftingPlanSession<K> session) {
        List<WorkbenchRecipe<K>> candidates = new ArrayList<>();
        for (WorkbenchRecipe<K> recipe : session.candidates(output, recipeLoader)) {
            session.checkBudget();
            if (recipe.output().equals(output) && recipe.safeToExpand()
                    && recipe.inputs().keySet().stream().noneMatch(input ->
                    input.equals(output) || dependsOn(selected, input, output))) candidates.add(recipe);
        }
        if (candidates.size() < 2) return CraftingQuantity.zero();
        candidates.sort(Comparator.comparing(WorkbenchRecipe::id));
        int start = candidates.indexOf(preferred);
        if (start < 0) throw new PlanningFallback("recipe graph changed during planning");
        CraftingQuantity produced = CraftingQuantity.zero();
        for (int index = 0; index < candidates.size() && produced.compareTo(demand) < 0; index++) {
            session.checkBudget();
            WorkbenchRecipe<K> recipe = candidates.get((start + index) % candidates.size());
            CraftingQuantity batches = demand.subtract(produced).ceilDivideByRecipeYield(recipe.outputAmount());
            for (Map.Entry<K, CraftingQuantity> input : recipe.inputs().entrySet()) {
                session.checkBudget();
                CraftingQuantity available = stock.getOrDefault(input.getKey(), CraftingQuantity.zero());
                CraftingQuantity reserved = processed.contains(input.getKey()) ? CraftingQuantity.zero()
                        : demands.getOrDefault(input.getKey(), CraftingQuantity.zero());
                CraftingQuantity free = available.compareTo(reserved) > 0
                        ? available.subtract(reserved) : CraftingQuantity.zero();
                batches = batches.min(free.floorDivideByRecipeInput(input.getValue()));
                if (batches.isZero()) break;
            }
            if (batches.isZero()) continue;
            for (Map.Entry<K, CraftingQuantity> input : recipe.inputs().entrySet()) {
                session.visitNode(input.getKey());
                CraftingQuantity used = input.getValue().multiply(batches);
                stock.put(input.getKey(), stock.get(input.getKey()).subtract(used));
                merge(stockUsed, input.getKey(), used);
            }
            merge(operations, recipe.id(), batches);
            produced = produced.add(recipe.outputAmount().multiply(batches));
        }
        return produced;
    }

    private Map<K, WorkbenchRecipe<K>> resolveRequiredRecipes(
            K target, CraftingQuantity requestedAmount, Map<K, CraftingQuantity> stock,
            CraftingPlanSession<K> session, Map<K, Integer> choices, Map<K, Integer> alternatives) {
        Map<K, WorkbenchRecipe<K>> selected = new LinkedHashMap<>();
        Set<K> outputsWithoutRecipe = new HashSet<>();
        Map<K, CraftingQuantity> demands = new LinkedHashMap<>();
        Map<K, CraftingQuantity> expandedOutput = new HashMap<>();
        ArrayDeque<K> pending = new ArrayDeque<>();
        Set<K> queued = new HashSet<>();

        addUnresolvedNode(selected, target, session);
        demands.put(target, requestedAmount);
        pending.add(target);
        queued.add(target);

        while (!pending.isEmpty()) {
            session.checkBudget();
            K output = pending.remove();
            queued.remove(output);

            CraftingQuantity demand = demands.getOrDefault(output, CraftingQuantity.zero());
            CraftingQuantity available = stock.getOrDefault(output, CraftingQuantity.zero());
            CraftingQuantity shortage = demand.compareTo(available) > 0
                    ? demand.subtract(available) : CraftingQuantity.zero();
            WorkbenchRecipe<K> recipe = selected.get(output);
            if (shortage.isZero() || outputsWithoutRecipe.contains(output)) continue;

            if (recipe == null) {
                recipe = chooseRecipe(output, session.candidates(output, recipeLoader), choices, alternatives);
                if (recipe == null) {
                    outputsWithoutRecipe.add(output);
                    continue;
                }
                selected.put(output, recipe);
                for (K input : recipe.inputs().keySet()) {
                    if (input.equals(output) || dependsOn(selected, input, output)) {
                        throw new RejectedRecipe("cyclic workbench recipe graph");
                    }
                    addUnresolvedNode(selected, input, session);
                }
            }

            CraftingQuantity alreadyExpanded = expandedOutput.getOrDefault(
                    output, CraftingQuantity.zero());
            if (shortage.compareTo(alreadyExpanded) <= 0) continue;

            CraftingQuantity additionalShortage = shortage.subtract(alreadyExpanded);
            CraftingQuantity batches = additionalShortage.ceilDivideByRecipeYield(
                    recipe.outputAmount());
            CraftingQuantity produced = batches.multiply(recipe.outputAmount());
            if (produced.compareTo(additionalShortage) < 0) {
                throw new PlanningFallback("recipe batch cannot reach requested output at Flux precision");
            }
            expandedOutput.put(output, alreadyExpanded.add(produced));
            for (Map.Entry<K, CraftingQuantity> input : recipe.inputs().entrySet()) {
                merge(demands, input.getKey(), input.getValue().multiply(batches));
                if (queued.add(input.getKey())) pending.add(input.getKey());
            }
        }
        return selected;
    }

    private boolean dependsOn(Map<K, WorkbenchRecipe<K>> recipes, K start, K target) {
        Set<K> visited = new HashSet<>();
        ArrayDeque<K> pending = new ArrayDeque<>();
        pending.add(start);
        while (!pending.isEmpty()) {
            K current = pending.remove();
            if (!visited.add(current)) continue;
            if (current.equals(target)) return true;
            WorkbenchRecipe<K> recipe = recipes.get(current);
            if (recipe != null) pending.addAll(recipe.inputs().keySet());
        }
        return false;
    }

    private void addUnresolvedNode(
            Map<K, WorkbenchRecipe<K>> recipes, K output, CraftingPlanSession<K> session) {
        if (!recipes.containsKey(output)) {
            session.visitNode(output);
            recipes.put(output, null);
        }
    }

    private List<K> topologicalOrder(Map<K, WorkbenchRecipe<K>> recipes) {
        Map<K, Integer> incoming = new LinkedHashMap<>();
        recipes.keySet().forEach(key -> incoming.put(key, 0));
        for (WorkbenchRecipe<K> recipe : recipes.values()) {
            if (recipe != null) {
                recipe.inputs().keySet().forEach(input -> incoming.compute(input, (key, value) -> {
                    if (value == null) throw new PlanningFallback("recipe graph changed during planning");
                    return value + 1;
                }));
            }
        }
        Queue<K> ready = new ArrayDeque<>();
        incoming.forEach((key, count) -> { if (count == 0) ready.add(key); });
        List<K> order = new ArrayList<>(recipes.size());
        while (!ready.isEmpty()) {
            K output = ready.remove();
            order.add(output);
            WorkbenchRecipe<K> recipe = recipes.get(output);
            if (recipe != null) {
                for (K input : recipe.inputs().keySet()) {
                    int remaining = incoming.compute(input, (key, count) -> count - 1);
                    if (remaining == 0) ready.add(input);
                }
            }
        }
        if (order.size() != recipes.size()) throw new RejectedRecipe("cyclic workbench recipe graph");
        return order;
    }

    private WorkbenchRecipe<K> chooseRecipe(K output, List<WorkbenchRecipe<K>> recipes,
                                            Map<K, Integer> choices, Map<K, Integer> alternatives) {
        if (recipes == null || recipes.isEmpty()) return null;
        List<WorkbenchRecipe<K>> matching = new ArrayList<>();
        for (WorkbenchRecipe<K> recipe : recipes) {
            if (recipe != null && recipe.output().equals(output) && recipe.safeToExpand()) matching.add(recipe);
        }
        if (matching.isEmpty()) {
            if (recipes.stream().anyMatch(recipe -> recipe != null && recipe.output().equals(output))) {
                throw new RejectedRecipe("recipe is dynamic or unsafe: " + output);
            }
            return null;
        }
        matching.sort(Comparator.comparing(WorkbenchRecipe::id));
        if (matching.size() > 1) alternatives.put(output, matching.size());
        return matching.get(choices.getOrDefault(output, 0));
    }

    private boolean advanceChoices(Map<K, Integer> choices, Map<K, Integer> alternatives) {
        List<K> outputs = new ArrayList<>(alternatives.keySet());
        for (int index = outputs.size() - 1; index >= 0; index--) {
            K output = outputs.get(index);
            int next = choices.getOrDefault(output, 0) + 1;
            if (next < alternatives.get(output)) {
                choices.put(output, next);
                choices.keySet().retainAll(outputs.subList(0, index + 1));
                return true;
            }
            choices.remove(output);
        }
        return false;
    }

    private static final class RejectedRecipe extends RuntimeException {
        private static final long serialVersionUID = 1L;

        RejectedRecipe(String message) {
            super(message);
        }
    }

    private static <K> Map<K, CraftingQuantity> positiveCopy(Map<K, CraftingQuantity> source) {
        Map<K, CraftingQuantity> result = new HashMap<>();
        source.forEach((key, value) -> {
            if (key == null || value == null || value.signum() < 0) {
                throw new IllegalArgumentException("available amounts must be non-negative");
            }
            if (value.signum() > 0) result.put(key, value);
        });
        return result;
    }

    private static <K> void merge(Map<K, CraftingQuantity> target, K key, CraftingQuantity value) {
        target.merge(key, value, CraftingQuantity::add);
    }
}
