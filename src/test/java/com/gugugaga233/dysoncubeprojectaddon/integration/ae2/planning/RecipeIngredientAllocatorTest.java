package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RecipeIngredientAllocatorTest {
    @Test
    void assignsScarceChoicesBeforeFlexibleIngredients() {
        Map<String, CraftingQuantity> selected = RecipeIngredientAllocator.allocate(
                List.of(List.of("iron", "gold"), List.of("iron")),
                Map.of("iron", CraftingQuantity.one(), "gold", CraftingQuantity.one()));

        assertEquals(Map.of("iron", CraftingQuantity.one(), "gold", CraftingQuantity.one()), selected);
    }

    @Test
    void retainsFullRecipeDemandWhenStockCannotSatisfyAllSlots() {
        Map<String, CraftingQuantity> selected = RecipeIngredientAllocator.allocate(
                List.of(List.of("iron", "gold"), List.of("iron")),
                Map.of("iron", CraftingQuantity.one()));

        assertEquals(Map.of("iron", CraftingQuantity.of(2)), selected);
    }

    @Test
    void capsHugeStockCapacityAtIngredientCount() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000"));

        Map<String, CraftingQuantity> selected = RecipeIngredientAllocator.allocate(
                List.of(List.of("iron"), List.of("iron")), Map.of("iron", huge));

        assertEquals(CraftingQuantity.of(2), selected.get("iron"));
    }
}
