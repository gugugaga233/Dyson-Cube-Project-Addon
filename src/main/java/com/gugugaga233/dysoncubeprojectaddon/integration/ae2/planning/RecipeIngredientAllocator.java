package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class RecipeIngredientAllocator {
    private RecipeIngredientAllocator() {
    }

    public static <K> Map<K, CraftingQuantity> allocate(
            List<? extends List<K>> ingredientChoices,
            Map<K, CraftingQuantity> available) {
        Objects.requireNonNull(ingredientChoices, "ingredientChoices");
        Objects.requireNonNull(available, "available");
        if (ingredientChoices.isEmpty()) return Map.of();

        List<List<K>> choices = new ArrayList<>(ingredientChoices.size());
        Set<K> allKeys = new HashSet<>();
        for (List<K> ingredient : ingredientChoices) {
            if (ingredient == null || ingredient.isEmpty()) {
                throw new IllegalArgumentException("each ingredient needs at least one choice");
            }
            List<K> distinct = ingredient.stream().map(key -> Objects.requireNonNull(key, "ingredient key"))
                    .distinct().toList();
            choices.add(distinct);
            allKeys.addAll(distinct);
        }

        Map<K, Integer> capacities = new HashMap<>();
        for (K key : allKeys) {
            CraftingQuantity amount = available.getOrDefault(key, CraftingQuantity.zero());
            if (amount == null || amount.signum() <= 0) {
                capacities.put(key, 0);
            } else if (amount.compareTo(CraftingQuantity.of(choices.size())) >= 0) {
                capacities.put(key, choices.size());
            } else {
                capacities.put(key, (int) amount.exactPositiveLong("ingredient stock"));
            }
        }

        Map<K, List<Integer>> capacitySlots = new HashMap<>();
        int nextSlot = 0;
        for (K key : allKeys) {
            int capacity = capacities.get(key);
            List<Integer> slots = new ArrayList<>(capacity);
            for (int index = 0; index < capacity; index++) slots.add(nextSlot++);
            capacitySlots.put(key, slots);
        }

        int[] assignedSlots = new int[choices.size()];
        java.util.Arrays.fill(assignedSlots, -1);
        int[] slotOwners = new int[nextSlot];
        java.util.Arrays.fill(slotOwners, -1);
        List<Integer> ingredientOrder = new ArrayList<>(choices.size());
        for (int index = 0; index < choices.size(); index++) ingredientOrder.add(index);
        ingredientOrder.sort(Comparator.comparingInt((Integer index) -> choices.get(index).size())
                .thenComparingInt(Integer::intValue));

        for (int ingredient : ingredientOrder) {
            augment(ingredient, choices, capacitySlots, assignedSlots, slotOwners,
                    new boolean[nextSlot]);
        }

        Map<K, CraftingQuantity> selected = new LinkedHashMap<>();
        for (int ingredient = 0; ingredient < choices.size(); ingredient++) {
            int slot = assignedSlots[ingredient];
            K key = slot < 0 ? choices.get(ingredient).getFirst() : keyForSlot(slot, capacitySlots);
            selected.merge(key, CraftingQuantity.one(), CraftingQuantity::add);
        }
        return Map.copyOf(selected);
    }

    private static <K> boolean augment(int ingredient, List<List<K>> choices,
                                       Map<K, List<Integer>> capacitySlots,
                                       int[] assignedSlots, int[] slotOwners,
                                       boolean[] visitedSlots) {
        for (K key : choices.get(ingredient)) {
            for (int slot : capacitySlots.get(key)) {
                if (visitedSlots[slot]) continue;
                visitedSlots[slot] = true;
                int owner = slotOwners[slot];
                if (owner < 0 || augment(owner, choices, capacitySlots, assignedSlots,
                        slotOwners, visitedSlots)) {
                    slotOwners[slot] = ingredient;
                    assignedSlots[ingredient] = slot;
                    return true;
                }
            }
        }
        return false;
    }

    private static <K> K keyForSlot(int slot, Map<K, List<Integer>> capacitySlots) {
        for (Map.Entry<K, List<Integer>> entry : capacitySlots.entrySet()) {
            if (entry.getValue().contains(slot)) return entry.getKey();
        }
        throw new IllegalStateException("ingredient assignment references an unknown stock slot");
    }
}
