package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class WorkbenchMixedAllocator<K> {
    private static final int MAX_STEPS = 8192;
    private static final int MAX_REFINEMENTS = 64;

    private final Function<? super K, ? extends List<WorkbenchRecipe<K>>> recipeLoader;
    private final CraftingPlanSession<K> session;
    private final Map<K, Integer> choices;
    private final Map<K, Integer> alternatives;
    private final Map<K, List<WorkbenchRecipe<K>>> candidates = new HashMap<>();
    private final Set<K> active = new HashSet<>();
    private final ArrayDeque<Frame> pending = new ArrayDeque<>();
    private final AllocationState state = new AllocationState();

    WorkbenchMixedAllocator(Function<? super K, ? extends List<WorkbenchRecipe<K>>> recipeLoader,
                            CraftingPlanSession<K> session, Map<K, Integer> choices,
                            Map<K, Integer> alternatives) {
        this.recipeLoader = recipeLoader;
        this.session = session;
        this.choices = choices;
        this.alternatives = alternatives;
    }

    WorkbenchBatchPlan<K> plan(K target, CraftingQuantity requested, Map<K, CraftingQuantity> available) {
        state.stock.putAll(available);
        Frame root = new Frame(target, requested);
        pending.push(root);
        int steps = 0;
        while (!pending.isEmpty()) {
            session.checkBudget();
            if (++steps > MAX_STEPS) throw new PlanningFallback("mixed recipe allocation budget exceeded");
            Frame frame = pending.peek();
            if (!frame.initialized) initialize(frame);
            if (frame.remaining.isZero() || frame.nextCandidate >= frame.recipes.size()) {
                pending.pop();
                if (frame.expanding) active.remove(frame.output);
                if (!pending.isEmpty()) finishInput(pending.peek(), frame.fulfilled);
                continue;
            }
            if (frame.attempt == null) {
                WorkbenchRecipe<K> recipe = frame.recipes.get(
                        (choices.getOrDefault(frame.output, 0) + frame.nextCandidate) % frame.recipes.size());
                if (recipe.inputs().keySet().stream().anyMatch(active::contains)) {
                    frame.nextCandidate++;
                    continue;
                }
                frame.attempt = new RecipeAttempt(recipe,
                        frame.remaining.ceilDivideByRecipeYield(recipe.outputAmount()), state.changes.size());
            }
            RecipeAttempt attempt = frame.attempt;
            if (attempt.nextInput < attempt.inputs.size()) {
                var input = attempt.inputs.get(attempt.nextInput);
                pending.push(new Frame(input.getKey(), input.getValue().multiply(attempt.batches)));
                continue;
            }
            CraftingQuantity produced = attempt.recipe.outputAmount().multiply(attempt.batches);
            CraftingQuantity used = produced.min(frame.remaining);
            state.merge(state.operations, attempt.recipe.id(), attempt.batches);
            state.merge(state.produced, frame.output, produced.subtract(used));
            frame.fulfilled = frame.fulfilled.add(used);
            frame.remaining = frame.remaining.subtract(used);
            frame.attempt = null;
            frame.nextCandidate++;
        }
        if (root.fulfilled.compareTo(requested) < 0) return null;
        CraftingQuantity stockedTarget = state.stockUsed.getOrDefault(target, CraftingQuantity.zero());
        CraftingQuantity crafted = root.fulfilled.subtract(stockedTarget).add(
                state.produced.getOrDefault(target, CraftingQuantity.zero()));
        return new WorkbenchBatchPlan<>(target, requested, crafted, Map.of(), state.stockUsed,
                state.produced, state.operations, session.visitedNodes());
    }

    private void initialize(Frame frame) {
        frame.initialized = true;
        session.visitNode(frame.output);
        CraftingQuantity virtual = state.take(state.produced, frame.output, frame.remaining);
        frame.remaining = frame.remaining.subtract(virtual);
        CraftingQuantity stocked = state.take(state.stock, frame.output, frame.remaining);
        state.merge(state.stockUsed, frame.output, stocked);
        frame.fulfilled = virtual.add(stocked);
        frame.remaining = frame.remaining.subtract(stocked);
        if (frame.remaining.isZero() || active.contains(frame.output)) return;
        frame.recipes = candidates.computeIfAbsent(frame.output, output -> {
            List<WorkbenchRecipe<K>> matching = new ArrayList<>();
            for (WorkbenchRecipe<K> recipe : session.candidates(output, recipeLoader)) {
                session.checkBudget();
                if (recipe.output().equals(output) && recipe.safeToExpand()
                        && !recipe.inputs().containsKey(output)) matching.add(recipe);
            }
            matching.sort(Comparator.comparing(WorkbenchRecipe::id));
            return matching;
        });
        if (frame.recipes.size() > 1) alternatives.put(frame.output, frame.recipes.size());
        if (!frame.recipes.isEmpty()) {
            active.add(frame.output);
            frame.expanding = true;
        }
    }

    private void finishInput(Frame frame, CraftingQuantity fulfilled) {
        RecipeAttempt attempt = frame.attempt;
        CraftingQuantity inputAmount = attempt.inputs.get(attempt.nextInput).getValue();
        if (fulfilled.compareTo(inputAmount.multiply(attempt.batches)) >= 0) {
            attempt.nextInput++;
            return;
        }
        CraftingQuantity reduced = fulfilled.floorDivideByRecipeInput(inputAmount);
        state.rollback(attempt.checkpoint);
        if (reduced.isZero()) {
            frame.attempt = null;
            frame.nextCandidate++;
            return;
        }
        if (reduced.compareTo(attempt.batches) >= 0) {
            throw new PlanningFallback("mixed recipe batch cannot shrink at Flux precision");
        }
        if (++attempt.refinements > MAX_REFINEMENTS) {
            throw new PlanningFallback("mixed recipe refinement budget exceeded");
        }
        attempt.batches = reduced;
        attempt.nextInput = 0;
    }

    private final class Frame {
        private final K output;
        private CraftingQuantity remaining;
        private CraftingQuantity fulfilled = CraftingQuantity.zero();
        private boolean initialized;
        private boolean expanding;
        private List<WorkbenchRecipe<K>> recipes = List.of();
        private int nextCandidate;
        private RecipeAttempt attempt;

        private Frame(K output, CraftingQuantity requested) {
            this.output = output;
            this.remaining = requested;
        }
    }

    private final class RecipeAttempt {
        private final WorkbenchRecipe<K> recipe;
        private final List<Map.Entry<K, CraftingQuantity>> inputs;
        private final int checkpoint;
        private CraftingQuantity batches;
        private int nextInput;
        private int refinements;

        private RecipeAttempt(WorkbenchRecipe<K> recipe, CraftingQuantity batches, int checkpoint) {
            this.recipe = recipe;
            this.inputs = new ArrayList<>(recipe.inputs().entrySet());
            this.batches = batches;
            this.checkpoint = checkpoint;
        }
    }

    private final class AllocationState {
        private final Map<K, CraftingQuantity> stock = new LinkedHashMap<>();
        private final Map<K, CraftingQuantity> produced = new LinkedHashMap<>();
        private final Map<K, CraftingQuantity> stockUsed = new LinkedHashMap<>();
        private final Map<String, CraftingQuantity> operations = new LinkedHashMap<>();
        private final List<Runnable> changes = new ArrayList<>();

        private CraftingQuantity take(Map<K, CraftingQuantity> amounts, K key, CraftingQuantity requested) {
            CraftingQuantity current = amounts.getOrDefault(key, CraftingQuantity.zero());
            CraftingQuantity used = current.min(requested);
            if (!used.isZero()) set(amounts, key, current.subtract(used));
            return used;
        }

        private <KeyType> void merge(Map<KeyType, CraftingQuantity> amounts, KeyType key,
                                     CraftingQuantity amount) {
            if (!amount.isZero()) set(amounts, key, amounts.getOrDefault(key, CraftingQuantity.zero()).add(amount));
        }

        private <KeyType> void set(Map<KeyType, CraftingQuantity> amounts, KeyType key,
                                   CraftingQuantity amount) {
            CraftingQuantity previous = amounts.get(key);
            changes.add(() -> {
                if (previous == null) amounts.remove(key);
                else amounts.put(key, previous);
            });
            if (amount.isZero()) amounts.remove(key);
            else amounts.put(key, amount);
        }

        private void rollback(int checkpoint) {
            while (changes.size() > checkpoint) changes.remove(changes.size() - 1).run();
        }
    }
}
