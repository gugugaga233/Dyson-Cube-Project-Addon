package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchExecutionBackend;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchExecutionTransaction;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CompiledWorkbenchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingPlanSession;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.FiniteBatchCursor;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.FluxQuantityLedger;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.PlanningFallback;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlanner;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;

class WorkbenchBatchPlannerTest {
    @Test
    void reportsMissingIngredientsSeparatelyFromAnUnavailableRecipe() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("ore", 9)));
        Map<String, CraftingQuantity> available = Map.of("ore", q(8));
        WorkbenchBatchPlan<String> missing = planner.plan("final", q(1), available, session());

        assertEquals(Map.of("ore", q(1)), missing.missingInputs());
        PlanningFallback missingInputs = assertThrows(PlanningFallback.class, missing::compile);
        assertEquals(PlanningFallback.Reason.MISSING_INPUTS, missingInputs.reason());
        PlanningFallback noRecipe = assertThrows(PlanningFallback.class,
                () -> planner.plan("unknown", q(1), available, session()).compile());
        assertEquals(PlanningFallback.Reason.UNSUPPORTED_RECIPE, noRecipe.reason());
        assertEquals(Map.of("ore", q(8)), available);
    }

    @Test
    void aggregatesSharedSubrecipeDemandBeforeRounding() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 2)),
                recipe("component", "component", 3, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(4), Map.of(), session());

        assertEquals(q(3), plan.missingInputs().get("ore"));
        assertEquals(q(4), plan.recipeOperations().get("final"));
        assertEquals(q(3), plan.recipeOperations().get("component"));
    }

    @Test
    void consumesExistingStockBeforePlanningInputs() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 2)),
                recipe("component", "component", 1, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(2),
                Map.of("component", q(1), "ore", q(1)), session());

        assertEquals(q(2), plan.missingInputs().get("ore"));
        assertEquals(q(2), plan.recipeOperations().get("final"));
        assertEquals(q(3), plan.recipeOperations().get("component"));
    }

    @Test
    void aggregatesSharedSubrecipeDemandAcrossDifferentDepths() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 1, "branch", 1)),
                recipe("branch", "branch", 1, Map.of("component", 1)),
                recipe("component", "component", 1, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(1), Map.of(), session());

        assertEquals(q(2), plan.recipeOperations().get("component"));
        assertEquals(q(2), plan.missingInputs().get("ore"));
    }

    @Test
    void rejectsRecipeCyclesAndUnsafeRecipes() {
        WorkbenchBatchPlanner<String> cycle = planner(
                recipe("a", "a", 1, Map.of("b", 1)), recipe("b", "b", 1, Map.of("a", 1)));
        assertThrows(PlanningFallback.class, () -> cycle.plan("a", q(1), Map.of(), session()));

        WorkbenchRecipe<String> unsafe = new WorkbenchRecipe<>(
                "dynamic", "a", q(1), Map.of("x", q(1)), false);
        assertThrows(PlanningFallback.class,
                () -> planner(unsafe).plan("a", q(1), Map.of(), session()));
    }

    @Test
    void ignoresAmbiguousIntermediateRecipesWhenStockCoversDemand() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 2)),
                recipe("component_from_ore", "component", 1, Map.of("ore", 1)),
                recipe("component_from_ingot", "component", 1, Map.of("ingot", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan(
                "final", q(1), Map.of("component", q(2)), session());

        assertTrue(plan.missingInputs().isEmpty());
        assertEquals(q(1), plan.recipeOperations().get("final"));
        assertTrue(!plan.recipeOperations().containsKey("component_from_ore"));
        assertTrue(!plan.recipeOperations().containsKey("component_from_ingot"));
    }

    @Test
    void choosesStockedRecipeInsteadOfRejectingMultiplePatterns() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("a_from_missing", "ingot", 1, Map.of("unavailable", 1)),
                recipe("b_from_nuggets", "ingot", 1, Map.of("nugget", 9)),
                recipe("block", "block", 1, Map.of("ingot", 9)));

        var plan = planner.plan("block", q(2), Map.of("nugget", q(162)), session()).compile();

        assertEquals(Map.of("nugget", q(162)), plan.inputDebits());
        assertEquals(Map.of("block", q(2)), plan.finalOutputs());
        assertEquals(Map.of("block", q(2), "b_from_nuggets", q(18)), plan.recipeOperations());
    }

    @Test
    void skipsReverseCompressionCycleAndUsesTheLeafMaterials() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("a_unpack_block", "ingot", 9, Map.of("block", 1)),
                recipe("b_pack_nuggets", "ingot", 1, Map.of("nugget", 9)),
                recipe("block", "block", 1, Map.of("ingot", 9)));

        var plan = planner.plan("block", q(2), Map.of("nugget", q(162)), session()).compile();

        assertEquals(Map.of("nugget", q(162)), plan.inputDebits());
        assertEquals(Map.of("block", q(2)), plan.finalOutputs());
    }

    @Test
    void mixesWholeBatchesOfStockedPatternsForOneIntermediate() {
        var available = Map.of("oak", q(2), "birch", q(2));
        var plan = mixedStickPlanner().plan("ladder", q(3), available, session()).compile();

        assertEquals(Map.of("oak", q(2), "birch", q(2)), plan.inputDebits());
        assertEquals(Map.of("ladder", q(3), "stick", q(1)), plan.finalOutputs());
        assertEquals(Map.of("ladder", q(1), "stick_oak", q(1), "stick_birch", q(1)),
                plan.recipeOperations());
        assertEquals(Map.of("oak", q(2), "birch", q(2)), available);
    }

    @Test
    void keepsSingleStockedPatternAndItsRoundingUnchanged() {
        var plan = mixedStickPlanner().plan("ladder", q(3), Map.of("oak", q(4)), session()).compile();

        assertEquals(Map.of("oak", q(4)), plan.inputDebits());
        assertEquals(Map.of("ladder", q(3), "stick", q(1)), plan.finalOutputs());
        assertEquals(Map.of("ladder", q(1), "stick_oak", q(2)), plan.recipeOperations());
    }

    @Test
    void cannotCombineFractionalBatchesOfDifferentPatterns() {
        var available = Map.of("oak", q(1), "birch", q(1));
        var plan = mixedStickPlanner().plan("ladder", q(3), available, session());

        assertTrue(!plan.isComplete());
        var failure = assertThrows(PlanningFallback.class, plan::compile);
        assertEquals(PlanningFallback.Reason.MISSING_INPUTS, failure.reason());
        assertEquals(Map.of("oak", q(1), "birch", q(1)), available);
    }

    @Test
    void mixesDifferentRecipeYieldsWithoutLosingOrDuplicatingOutput() {
        var planner = planner(recipe("a", "target", 4, Map.of("first", 2)),
                recipe("b", "target", 5, Map.of("second", 3)));
        var plan = planner.plan("target", q(9), Map.of("first", q(2), "second", q(3)), session()).compile();

        assertEquals(Map.of("first", q(2), "second", q(3)), plan.inputDebits());
        assertEquals(Map.of("target", q(9)), plan.finalOutputs());
        assertEquals(Map.of("a", q(1), "b", q(1)), plan.recipeOperations());
    }

    @Test
    void mixesMoreThanTwoStockedPatterns() {
        var planner = planner(recipe("a", "target", 4, Map.of("first", 2)),
                recipe("b", "target", 4, Map.of("second", 2)),
                recipe("c", "target", 4, Map.of("third", 2)));
        var available = Map.of("first", q(2), "second", q(2), "third", q(2));
        var plan = planner.plan("target", q(12), available, session()).compile();

        assertEquals(available, plan.inputDebits());
        assertEquals(Map.of("target", q(12)), plan.finalOutputs());
        assertEquals(Map.of("a", q(1), "b", q(1), "c", q(1)), plan.recipeOperations());
    }

    @Test
    void mixesPatternsWhoseInputsMustFirstBeCraftedFromDifferentLeaves() {
        var planner = planner(recipe("ladder", "ladder", 3, Map.of("stick", 7)),
                recipe("stick_oak", "stick", 4, Map.of("oak_plank", 2)),
                recipe("stick_birch", "stick", 4, Map.of("birch_plank", 2)),
                recipe("plank_oak", "oak_plank", 4, Map.of("oak_log", 1)),
                recipe("plank_birch", "birch_plank", 4, Map.of("birch_log", 1)));
        var available = Map.of("oak_log", q(1), "birch_log", q(1));
        var plan = planner.plan("ladder", q(6), available, session()).compile();

        assertEquals(available, plan.inputDebits());
        assertEquals(Map.of("ladder", q(6), "stick", q(2)), plan.finalOutputs());
        assertEquals(Map.of("ladder", q(2), "stick_oak", q(2), "stick_birch", q(2),
                "plank_oak", q(1), "plank_birch", q(1)), plan.recipeOperations());
        assertEquals(Map.of("oak_log", q(1), "birch_log", q(1)), available);
    }

    @Test
    void nestedPatternMixingKeepsLayeredQuantitiesBulk() {
        var planner = planner(recipe("target", "target", 1, Map.of("component", 1)),
                recipe("component_a", "component", 1, Map.of("part_a", 1)),
                recipe("component_b", "component", 1, Map.of("part_b", 1)),
                recipe("part_a", "part_a", 1, Map.of("ore_a", 1)),
                recipe("part_b", "part_b", 1, Map.of("ore_b", 1)));
        for (String exponent : List.of("0", "30", "100000000000")) {
            var scale = CraftingQuantity.scientific("1", AbsoluteInteger.parse(exponent));
            var available = Map.of("ore_a", scale, "ore_b", scale);
            var plan = planner.plan("target", scale.multiply(q(2)), available, session()).compile();

            assertEquals(available, plan.inputDebits());
            assertEquals(Map.of("target", scale.multiply(q(2))), plan.finalOutputs());
            assertEquals(Map.of("target", scale.multiply(q(2)), "component_a", scale,
                    "component_b", scale, "part_a", scale, "part_b", scale), plan.recipeOperations());
        }
    }

    @Test
    void nestedMixedBranchesReuseOnlyUnconsumedVirtualSurplus() {
        var recipes = List.of(recipe("target", "target", 1, Map.of("left", 1, "right", 1)),
                recipe("left", "left", 1, Map.of("component", 3)),
                recipe("right", "right", 1, Map.of("component", 3)),
                recipe("a", "component", 4, Map.of("part_a", 1)),
                recipe("b", "component", 4, Map.of("part_b", 1)),
                recipe("part_a", "part_a", 1, Map.of("ore_a", 1)),
                recipe("part_b", "part_b", 1, Map.of("ore_b", 1)));
        var planner = new WorkbenchBatchPlanner<String>(output -> recipes.stream()
                .filter(recipe -> recipe.output().equals(output)).toList());
        var plan = planner.plan("target", q(1), Map.of("ore_a", q(1), "ore_b", q(1)), session()).compile();

        assertEquals(Map.of("ore_a", q(1), "ore_b", q(1)), plan.inputDebits());
        assertEquals(Map.of("target", q(1), "component", q(2)), plan.finalOutputs());
        assertEquals(q(1), plan.recipeOperations().get("a"));
        assertEquals(q(1), plan.recipeOperations().get("b"));
        assertMaterialBalance(recipes, plan);
    }

    @Test
    void failedNestedCandidateRestoresItsLeavesOperationsAndVirtualSurplus() {
        var recipes = List.of(recipe("target", "target", 1, Map.of("component", 2)),
                recipe("a_rejected", "component", 1, Map.of("part_a", 1, "unavailable", 1)),
                recipe("b", "component", 1, Map.of("part_b", 1)),
                recipe("c", "component", 1, Map.of("part_c", 1)),
                recipe("part_a", "part_a", 3, Map.of("ore", 1)),
                recipe("part_b", "part_b", 1, Map.of("ore", 1)),
                recipe("part_c", "part_c", 1, Map.of("other", 1)));
        var planner = new WorkbenchBatchPlanner<String>(output -> recipes.stream()
                .filter(recipe -> recipe.output().equals(output)).toList());
        var plan = planner.plan("target", q(1), Map.of("ore", q(1), "other", q(1)), session()).compile();

        assertEquals(Map.of("ore", q(1), "other", q(1)), plan.inputDebits());
        assertEquals(Map.of("target", q(1)), plan.finalOutputs());
        assertTrue(!plan.recipeOperations().containsKey("a_rejected"));
        assertTrue(!plan.recipeOperations().containsKey("part_a"));
        assertMaterialBalance(recipes, plan);
    }

    @Test
    void nestedMixedRecipesCannotSpendTheSameSharedIngredientTwice() {
        var planner = planner(recipe("a", "target", 4, Map.of("part_a", 1, "shared", 1)),
                recipe("b", "target", 4, Map.of("part_b", 1, "shared", 1)),
                recipe("part_a", "part_a", 1, Map.of("ore_a", 1)),
                recipe("part_b", "part_b", 1, Map.of("ore_b", 1)));
        var available = Map.of("ore_a", q(1), "ore_b", q(1), "shared", q(1));
        var plan = planner.plan("target", q(8), available, session());

        assertTrue(!plan.isComplete());
        assertThrows(PlanningFallback.class, plan::compile);
        assertEquals(Map.of("ore_a", q(1), "ore_b", q(1), "shared", q(1)), available);
    }

    @Test
    void nestedMixingNeverPublishesAnUnsafeAlternative() {
        var planner = planner(recipe("target", "target", 1, Map.of("component", 2)),
                recipe("a", "component", 1, Map.of("part_a", 1)),
                recipe("b", "component", 1, Map.of("part_b", 1)),
                recipe("part_a", "part_a", 1, Map.of("ore", 1)),
                new WorkbenchRecipe<>("unsafe", "part_b", q(1), Map.of("other", q(1)), false));
        var plan = planner.plan("target", q(1), Map.of("ore", q(1), "other", q(1)), session());

        assertTrue(!plan.isComplete());
        assertThrows(PlanningFallback.class, plan::compile);
        assertTrue(!plan.recipeOperations().containsKey("unsafe"));
    }

    @Test
    void nestedMixingCannotTurnAnUnsupportedCycleIntoFreeOutput() {
        var planner = planner(recipe("target", "target", 1, Map.of("component", 2)),
                recipe("a", "component", 1, Map.of("part_a", 1)),
                recipe("b", "component", 1, Map.of("part_b", 1)),
                recipe("part_a", "part_a", 1, Map.of("ore", 1)),
                recipe("cycle", "part_b", 1, Map.of("component", 1)));
        var plan = planner.plan("target", q(1), Map.of("ore", q(1)), session());

        assertTrue(!plan.isComplete());
        assertThrows(PlanningFallback.class, plan::compile);
    }

    @Test
    void nestedMixingStillEnforcesTheSharedSessionNodeBudget() {
        var planner = planner(recipe("target", "target", 1, Map.of("component", 1)),
                recipe("a", "component", 1, Map.of("part_a", 1)),
                recipe("b", "component", 1, Map.of("part_b", 1)),
                recipe("part_a", "part_a", 1, Map.of("ore_a", 1)),
                recipe("part_b", "part_b", 1, Map.of("ore_b", 1)));
        var failure = assertThrows(PlanningFallback.class, () -> planner.plan("target", q(2),
                Map.of("ore_a", q(1), "ore_b", q(1)), new CraftingPlanSession<>(4, 1_000_000_000L)));

        assertEquals("node budget exceeded", failure.getMessage());
    }

    @Test
    void nestedMixingUsesAnExplicitStackForDeepDependencies() {
        var recipes = new java.util.ArrayList<WorkbenchRecipe<String>>();
        for (int index = 0; index < 192; index++) {
            recipes.add(recipe("chain-" + index, "chain-" + index, 1,
                    Map.of(index == 0 ? "component" : "chain-" + (index - 1), 1)));
        }
        recipes.add(recipe("a", "component", 1, Map.of("part_a", 1)));
        recipes.add(recipe("b", "component", 1, Map.of("part_b", 1)));
        recipes.add(recipe("part_a", "part_a", 1, Map.of("ore_a", 1)));
        recipes.add(recipe("part_b", "part_b", 1, Map.of("ore_b", 1)));
        var planner = new WorkbenchBatchPlanner<String>(output -> recipes.stream()
                .filter(recipe -> recipe.output().equals(output)).toList());
        var plan = planner.plan("chain-191", q(2), Map.of("ore_a", q(1), "ore_b", q(1)),
                new CraftingPlanSession<>(256, 2_000_000_000L)).compile();

        assertEquals(Map.of("chain-191", q(2)), plan.finalOutputs());
        assertEquals(Map.of("ore_a", q(1), "ore_b", q(1)), plan.inputDebits());
        assertMaterialBalance(recipes, plan);
    }

    @Test
    void nestedLogRecipesMatchWholeBatchCapacityForSmallInventories() {
        var recipes = List.of(recipe("ladder", "ladder", 3, Map.of("stick", 7)),
                recipe("stick_oak", "stick", 4, Map.of("oak_plank", 2)),
                recipe("stick_birch", "stick", 4, Map.of("birch_plank", 2)),
                recipe("plank_oak", "oak_plank", 4, Map.of("oak_log", 1)),
                recipe("plank_birch", "birch_plank", 4, Map.of("birch_log", 1)));
        var planner = new WorkbenchBatchPlanner<String>(output -> recipes.stream()
                .filter(recipe -> recipe.output().equals(output)).toList());
        for (int oak = 0; oak <= 2; oak++) {
            for (int birch = 0; birch <= 2; birch++) {
                for (int batches = 1; batches <= 3; batches++) {
                    var available = Map.of("oak_log", q(oak), "birch_log", q(birch));
                    var plan = planner.plan("ladder", q(batches * 3L), available, session());
                    assertEquals((oak + birch) * 8 >= batches * 7, plan.isComplete(),
                            "oak=" + oak + ", birch=" + birch + ", batches=" + batches);
                    if (plan.isComplete()) {
                        var compiled = plan.compile();
                        compiled.inputDebits().forEach((key, amount) ->
                                assertTrue(amount.compareTo(available.get(key)) <= 0));
                        assertMaterialBalance(recipes, compiled);
                    }
                }
            }
        }
    }

    private static void assertMaterialBalance(List<WorkbenchRecipe<String>> recipes,
                                               CompiledWorkbenchPlan<String> plan) {
        var produced = new java.util.HashMap<>(plan.inputDebits());
        var consumed = new java.util.HashMap<>(plan.finalOutputs());
        for (var recipe : recipes) {
            var batches = plan.recipeOperations().getOrDefault(recipe.id(), q(0));
            if (batches.isZero()) continue;
            produced.merge(recipe.output(), recipe.outputAmount().multiply(batches), CraftingQuantity::add);
            recipe.inputs().forEach((key, amount) ->
                    consumed.merge(key, amount.multiply(batches), CraftingQuantity::add));
        }
        assertEquals(produced, consumed);
    }

    @Test
    void mixedPatternsRetainAggregatedDemandAcrossDifferentDepths() {
        var planner = planner(recipe("target", "target", 1, Map.of("stick", 3, "branch", 1)),
                recipe("branch", "branch", 1, Map.of("stick", 4)),
                recipe("a", "stick", 4, Map.of("oak", 2)),
                recipe("b", "stick", 4, Map.of("birch", 2)));
        var plan = planner.plan("target", q(1), Map.of("oak", q(2), "birch", q(2)), session()).compile();

        assertEquals(Map.of("oak", q(2), "birch", q(2)), plan.inputDebits());
        assertEquals(Map.of("target", q(1), "stick", q(1)), plan.finalOutputs());
        assertEquals(Map.of("target", q(1), "branch", q(1), "a", q(1), "b", q(1)),
                plan.recipeOperations());
    }

    @Test
    void mixedPatternsDoNotStealStockReservedForAnotherIngredient() {
        var planner = planner(recipe("target", "target", 1, Map.of("stick", 7, "oak", 2)),
                recipe("a", "stick", 4, Map.of("oak", 2)),
                recipe("b", "stick", 4, Map.of("birch", 2)));
        var plan = planner.plan("target", q(1), Map.of("oak", q(4), "birch", q(2)), session()).compile();

        assertEquals(Map.of("oak", q(4), "birch", q(2)), plan.inputDebits());
        assertEquals(Map.of("target", q(1), "stick", q(1)), plan.finalOutputs());
    }

    @Test
    void mixedPatternsDoNotReuseACommonIngredient() {
        var planner = planner(recipe("a", "target", 4, Map.of("first", 1, "common", 2)),
                recipe("b", "target", 4, Map.of("second", 1, "common", 2)));
        var available = Map.of("first", q(1), "second", q(1), "common", q(2));
        var plan = planner.plan("target", q(8), available, session());

        assertTrue(!plan.isComplete());
        assertThrows(PlanningFallback.class, plan::compile);
        assertEquals(Map.of("first", q(1), "second", q(1), "common", q(2)), available);
    }

    @Test
    void mixedPatternsCannotIncludeAnUnsafeCandidate() {
        var unsafe = new WorkbenchRecipe<>("unsafe", "target", q(4), Map.of("second", q(2)), false);
        var planner = planner(recipe("safe", "target", 4, Map.of("first", 2)), unsafe);
        var plan = planner.plan("target", q(8), Map.of("first", q(2), "second", q(2)), session());

        assertTrue(!plan.isComplete());
        assertThrows(PlanningFallback.class, plan::compile);
        assertTrue(!plan.recipeOperations().containsKey("unsafe"));
    }

    @Test
    void mixedPatternsCannotIntroduceCyclesThroughAnotherSelectedBranch() {
        var planner = planner(recipe("target", "target", 1, Map.of("stick", 7, "branch", 2)),
                recipe("branch", "branch", 1, Map.of("stick", 4)),
                recipe("a_stick", "stick", 4, Map.of("oak", 2)),
                recipe("b_stick_cycle", "stick", 4, Map.of("branch", 1)));
        var plan = planner.plan("target", q(1), Map.of("oak", q(2), "branch", q(1)), session());

        assertTrue(!plan.isComplete());
        assertThrows(PlanningFallback.class, plan::compile);
        assertTrue(!plan.recipeOperations().containsKey("b_stick_cycle"));
    }

    @Test
    void mixedPatternPlanningReusesTheSessionCandidateCache() {
        var loads = new java.util.concurrent.atomic.AtomicInteger();
        var candidates = List.of(recipe("a", "target", 4, Map.of("first", 2)),
                recipe("b", "target", 5, Map.of("second", 3)));
        var planner = new WorkbenchBatchPlanner<String>(output -> {
            if (!output.equals("target")) return List.of();
            loads.incrementAndGet();
            return candidates;
        });
        var plan = planner.plan("target", q(9), Map.of("first", q(2), "second", q(3)), session()).compile();

        assertEquals(Map.of("target", q(9)), plan.finalOutputs());
        assertEquals(1, loads.get());
    }

    @Test
    void mixedPatternAllocationStaysBulkForLayeredQuantities() {
        var planner = planner(recipe("a", "target", 4, Map.of("first", 2)),
                recipe("b", "target", 5, Map.of("second", 3)));
        for (String exponent : List.of("0", "30", "60", "4097", "100000000000")) {
            var scale = CraftingQuantity.scientific("1", AbsoluteInteger.parse(exponent));
            var plan = planner.plan("target", scale.multiply(q(9)),
                    Map.of("first", scale.multiply(q(2)), "second", scale.multiply(q(3))), session()).compile();

            assertEquals(Map.of("first", scale.multiply(q(2)), "second", scale.multiply(q(3))),
                    plan.inputDebits());
            assertEquals(Map.of("target", scale.multiply(q(9))), plan.finalOutputs());
            assertEquals(Map.of("a", scale, "b", scale), plan.recipeOperations());
            assertEquals(3, plan.visitedNodes());
        }
    }

    @Test
    void recipeInputDivisionCannotAllocateFractionalOrExcessBatches() {
        assertEquals(q(0), q(1).floorDivideByRecipeInput(q(2)));
        assertEquals(q(499), q(999).floorDivideByRecipeInput(q(2)));
        assertEquals(q(Long.MAX_VALUE / 9), q(Long.MAX_VALUE).floorDivideByRecipeInput(q(9)));
        for (String exponent : List.of("19", "30", "60", "4096", "4097", "100000000000")) {
            var available = CraftingQuantity.scientific("1.23456789", AbsoluteInteger.parse(exponent));
            for (long divisor : new long[]{2, 3, 9, 64, Long.MAX_VALUE}) {
                var batches = available.floorDivideByRecipeInput(q(divisor));
                assertTrue(batches.isWholeNumber());
                assertTrue(batches.multiply(q(divisor)).compareTo(available) <= 0,
                        () -> "overallocated exponent=" + exponent + ", input=" + divisor);
                assertTrue(batches.multiply(q(divisor)).compareTo(available.floorDivideByRecipeInput(q(2))) >= 0);
            }
        }
    }

    private static WorkbenchBatchPlanner<String> mixedStickPlanner() {
        return planner(recipe("ladder", "ladder", 3, Map.of("stick", 7)),
                recipe("stick_oak", "stick", 4, Map.of("oak", 2)),
                recipe("stick_birch", "stick", 4, Map.of("birch", 2)));
    }

    @Test
    void backtracksRecipeChoicesWhenBranchesCompeteForTheSameStock() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("target", "target", 1, Map.of("left", 1, "right", 1)),
                recipe("left_a", "left", 1, Map.of("iron", 1)),
                recipe("left_b", "left", 1, Map.of("gold", 1)),
                recipe("right_a", "right", 1, Map.of("iron", 1)),
                recipe("right_b", "right", 1, Map.of("gold", 1)));

        var plan = planner.plan("target", q(1), Map.of("iron", q(1), "gold", q(1)), session()).compile();

        assertEquals(Map.of("iron", q(1), "gold", q(1)), plan.inputDebits());
        assertEquals(Map.of("target", q(1)), plan.finalOutputs());
    }

    @Test
    void aggregatesSharedDemandBeforeChoosingAndRoundingAnAlternativeRecipe() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("target", "target", 1, Map.of("component", 1, "branch", 1)),
                recipe("branch", "branch", 1, Map.of("component", 1)),
                recipe("component_a", "component", 3, Map.of("missing", 1)),
                recipe("component_b", "component", 3, Map.of("ore", 1)));

        var plan = planner.plan("target", q(4), Map.of("ore", q(3)), session()).compile();

        assertEquals(Map.of("ore", q(3)), plan.inputDebits());
        assertEquals(q(3), plan.recipeOperations().get("component_b"));
        assertEquals(Map.of("target", q(4), "component", q(1)), plan.finalOutputs());
    }

    @Test
    void alternativeSearchKeepsOneSessionCacheAndDoesNotSwallowNodeBudgetFailure() {
        var loads = new java.util.concurrent.atomic.AtomicInteger();
        var candidates = List.of(recipe("a", "target", 1, Map.of("missing", 1)),
                recipe("b", "target", 1, Map.of("ore", 1)));
        var planner = new WorkbenchBatchPlanner<String>(output -> {
            if (!output.equals("target")) return List.of();
            loads.incrementAndGet();
            return candidates;
        });
        var plan = planner.plan("target", q(1), Map.of("ore", q(1)), session()).compile();

        assertEquals(Map.of("ore", q(1)), plan.inputDebits());
        assertEquals(1, loads.get());
        PlanningFallback failure = assertThrows(PlanningFallback.class, () -> planner.plan(
                "target", q(1), Map.of("ore", q(1)), new CraftingPlanSession<>(1, 1_000_000_000L)));
        assertEquals("node budget exceeded", failure.getMessage());
    }

    @Test
    void enforcesNodeBudget() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 1)));
        assertThrows(PlanningFallback.class,
                () -> planner.plan("final", q(1), Map.of(), new CraftingPlanSession<>(1, 1_000_000_000L)));
    }

    @Test
    void retainsIntermediateCraftingSurplus() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 1)),
                recipe("component", "component", 4, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(5), Map.of(), session());

        assertEquals(q(2), plan.recipeOperations().get("component"));
        assertEquals(q(3), plan.surplusOutputs().get("component"));
        assertEquals(q(2), plan.missingInputs().get("ore"));
    }

    @Test
    void handlesLayeredExponentAndItemAbsorptionWithoutDecimalExpansion() {
        CraftingQuantity request = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", request, Map.of(), session());

        assertEquals(request, plan.recipeOperations().get("final"));
        assertEquals(request, plan.missingInputs().get("ore"));
        assertEquals(request, request.add(q(1)));
        assertEquals(request, request.subtract(q(1)));
        assertTrue(request.ceilDivideByRecipeYield(q(3)).multiply(q(3)).compareTo(request) >= 0);
    }

    @Test
    void unitRecipeYieldReturnsHugeQuantityWithoutRebuildingIt() {
        CraftingQuantity request = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));

        assertSame(request, request.ceilDivideByRecipeYield(CraftingQuantity.one()));
    }

    @Test
    void hugeRequestKeepsPlanningShapeIndependentOfRequestedItemCount() {
        CraftingQuantity request = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("ore", 2)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", request, Map.of(), session());

        assertEquals(2, plan.visitedNodes());
        assertEquals(request, plan.recipeOperations().get("final"));
        assertEquals(request.multiply(q(2)),
                plan.missingInputs().get("ore"));
    }

    @Test
    void roundsHugeRecipeYieldUpWithoutExpandingTheExponent() {
        CraftingQuantity request = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 9, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", request, Map.of(), session());

        assertTrue(plan.craftedAmount().compareTo(request) >= 0);
        assertTrue(plan.recipeOperations().get("final").multiply(q(9))
                .compareTo(request) >= 0);
        assertEquals(2, plan.visitedNodes());
        assertTrue(plan.craftedAmount().compareTo(request.multiply(q(2))) < 0);
    }

    @Test
    void roundsQuantitiesAboveLongUpForDifferentRecipeYields() {
        for (String exponent : List.of("19", "20", "60", "100", "4096", "4097", "100000000000")) {
            CraftingQuantity requested = CraftingQuantity.scientific(
                    "1.23456789", AbsoluteInteger.parse(exponent));
            for (long yield : new long[]{2, 3, 9, 64, Long.MAX_VALUE}) {
                CraftingQuantity batches = requested.ceilDivideByRecipeYield(q(yield));

                assertTrue(batches.multiply(q(yield)).compareTo(requested) >= 0,
                        () -> "undersupplied exponent=" + exponent + ", yield=" + yield);
                assertTrue(batches.multiply(q(yield)).compareTo(requested.multiply(q(2))) < 0);
            }
        }
    }

    @Test
    void mixedRecipeYieldChainKeepsCoefficientPrecisionBounded() {
        CraftingQuantity remaining = CraftingQuantity.scientific(
                "1.23456789", AbsoluteInteger.parse("100000000000"));
        long[] yields = {3, 4, 9, 8, 64, Long.MAX_VALUE};

        for (int index = 0; index < 192; index++) {
            CraftingQuantity yield = q(yields[index % yields.length]);
            CraftingQuantity batches = remaining.ceilDivideByRecipeYield(yield);
            assertTrue(batches.toFluxValue().getCoefficient().precision()
                    <= sonar.fluxnetworks.api.energy.BigNumber.PRECISION_THRESHOLD);
            assertTrue(batches.multiply(yield).compareTo(remaining) >= 0);
            assertEquals(batches, CraftingQuantity.fromTag(batches.toTag()));
            remaining = batches.multiply(q(2));
        }
    }

    @Test
    void upwardRecipeQuotientPreservesMultiDigitExponentAndOperand() {
        var original = sonar.fluxnetworks.api.energy.BigNumber.fromExponentDigit("1.23456789", 0, 1, 2);
        CraftingQuantity requested = CraftingQuantity.from(original);
        CraftingQuantity batches = requested.ceilDivideByRecipeYield(q(Long.MAX_VALUE));

        assertTrue(batches.multiply(q(Long.MAX_VALUE)).compareTo(requested) >= 0);
        assertTrue(batches.multiply(q(Long.MAX_VALUE)).compareTo(requested.multiply(q(2))) < 0);
        assertEquals(1, batches.toFluxValue().getM(1));
        assertEquals(2, original.getM(1));
        assertEquals(requested, CraftingQuantity.from(original));
        assertTrue(batches.toFluxValue().getCoefficient().precision()
                <= sonar.fluxnetworks.api.energy.BigNumber.PRECISION_THRESHOLD);
    }

    @Test
    void compilesHugeGeneralRecipeChainWithDifferentYields() {
        CraftingQuantity requested = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 9, Map.of("circuit", 2, "frame", 1)),
                recipe("circuit", "circuit", 3, Map.of("wire", 4, "ore", 2)),
                recipe("frame", "frame", 4, Map.of("wire", 1, "ore", 3)),
                recipe("wire", "wire", 8, Map.of("ore", 1)));
        WorkbenchBatchPlan<String> shortage = planner.plan("final", requested, Map.of(), session());

        CompiledWorkbenchPlan<String> compiled = planner.plan("final", requested,
                shortage.missingInputs(), session()).compile();

        assertTrue(compiled.finalOutputs().get("final").compareTo(requested) >= 0);
        assertEquals(5, compiled.visitedNodes());
        assertEquals(shortage.missingInputs(), compiled.inputDebits());
        assertEquals(4, compiled.recipeOperations().size());
    }

    @Test
    void cannotCompileAnActuallyInsufficientOutput() {
        assertThrows(IllegalArgumentException.class,
                () -> new CompiledWorkbenchPlan<>("final", q(2), q(0), Map.of(),
                        Map.of("final", q(1)), Map.of(), 0));
        assertThrows(IllegalArgumentException.class,
                () -> new CompiledWorkbenchPlan<>("final", q(1), q(0), Map.of(),
                        Map.of(), Map.of(), 0));
    }

    @Test
    void rejectsHugeRequestWhenFiniteBatchCannotMakeProgress() {
        CraftingQuantity request = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        FiniteBatchCursor cursor = new FiniteBatchCursor(request);

        assertThrows(PlanningFallback.class, () -> cursor.take(Long.MAX_VALUE));
        assertTrue(cursor.hasRemaining());
        assertEquals(request, cursor.remaining());
    }

    @Test
    void finiteBatchNeverUsesLongMaxAsInfinity() {
        FiniteBatchCursor cursor = new FiniteBatchCursor(q(Long.MAX_VALUE).add(q(1)));

        assertEquals(Long.MAX_VALUE, cursor.take(Long.MAX_VALUE));
        assertEquals(q(1), cursor.remaining());
        assertEquals(1L, cursor.take(Long.MAX_VALUE));
        assertTrue(!cursor.hasRemaining());
    }

    @Test
    void roundsSmallRecipeBatchCountsUpExactly() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 3, Map.of("ore", 2)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(7), Map.of(), session());

        assertEquals(q(3), plan.recipeOperations().get("final"));
        assertEquals(q(6), plan.missingInputs().get("ore"));
        assertEquals(q(2), plan.surplusOutputs().get("final"));
    }

    @Test
    void recordsFinalOutputSurplusWhenRecipeYieldExceedsRequest() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 9, Map.of("ore", 1)));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(1), Map.of(), session());

        assertEquals(q(9), plan.craftedAmount());
        assertEquals(q(8), plan.surplusOutputs().get("final"));
    }

    @Test
    void leavesCallerInventorySnapshotUnchanged() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 2)));
        Map<String, CraftingQuantity> available = Map.of("ore", q(1));

        WorkbenchBatchPlan<String> plan = planner.plan("final", q(1), available, session());

        assertEquals(q(1), available.get("ore"));
        assertEquals(q(1), plan.stockUsed().get("ore"));
        assertEquals(q(1), plan.missingInputs().get("ore"));
    }

    @Test
    void cachesCandidatesWithinOnePlanningSession() {
        java.util.concurrent.atomic.AtomicInteger loads = new java.util.concurrent.atomic.AtomicInteger();
        WorkbenchBatchPlanner<String> planner = new WorkbenchBatchPlanner<>(output -> {
            loads.incrementAndGet();
            return output.equals("final")
                    ? List.of(recipe("final", "final", 1, Map.of("ore", 1))) : List.of();
        });
        CraftingPlanSession<String> session = session();

        planner.plan("final", q(2), Map.of(), session);
        planner.plan("final", q(3), Map.of(), session);

        assertEquals(2, loads.get());
    }

    @Test
    void compilesCompletePlanIntoOneFinalOutputTransaction() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 2)),
                recipe("component", "component", 3, Map.of("ore", 1)));

        CompiledWorkbenchPlan<String> compiled = planner.plan(
                "final", q(4), Map.of("ore", q(3)), session()).compile();

        assertEquals(Map.of("ore", q(3)), compiled.inputDebits());
        assertEquals(q(0), compiled.availableTargetAmount());
        assertEquals(Map.of("final", q(4), "component", q(1)), compiled.finalOutputs());
        assertEquals(q(4), compiled.recipeOperations().get("final"));
    }

    @Test
    void keepsCraftingRemaindersAsNetworkOutputs() {
        WorkbenchBatchPlanner<String> planner = planner(
                recipe("final", "final", 1, Map.of("component", 1)),
                recipe("component", "component", 4, Map.of("ore", 1)));

        CompiledWorkbenchPlan<String> compiled = planner.plan(
                "final", q(5), Map.of("ore", q(2)), session()).compile();

        assertEquals(Map.of("final", q(5), "component", q(3)), compiled.finalOutputs());
    }

    @Test
    void keepsExistingTargetStockOutOfBatchDebitAndOutput() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 1)));

        CompiledWorkbenchPlan<String> compiled = planner.plan(
                "final", q(5), Map.of("final", q(2), "ore", q(3)), session()).compile();

        assertEquals(q(2), compiled.availableTargetAmount());
        assertEquals(Map.of("ore", q(3)), compiled.inputDebits());
        assertEquals(Map.of("final", q(3)), compiled.finalOutputs());
    }

    @Test
    void fullyStockedTargetProducesNoBatchTransaction() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 1)));

        CompiledWorkbenchPlan<String> compiled = planner.plan(
                "final", q(5), Map.of("final", q(5)), session()).compile();

        assertEquals(q(5), compiled.availableTargetAmount());
        assertTrue(compiled.inputDebits().isEmpty());
        assertTrue(compiled.finalOutputs().isEmpty());
        assertEquals(false, compiled.requiresExecution());
    }

    @Test
    void rejectedPreparationDoesNotReachCommit() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 1)));
        CompiledWorkbenchPlan<String> compiled = planner.plan("final", q(1), Map.of("ore", q(1)), session())
                .compile();
        BatchExecutionTransaction<String> transaction = new BatchExecutionTransaction<>(
                compiled, (inputs, outputs) -> Optional.empty());

        assertThrows(PlanningFallback.class, transaction::prepare);
        assertEquals(BatchExecutionTransaction.State.NEW, transaction.state());
    }

    @Test
    void commitFailureRollsBackPreparedBatch() {
        WorkbenchBatchPlanner<String> planner = planner(recipe("final", "final", 1, Map.of("ore", 1)));
        CompiledWorkbenchPlan<String> compiled = planner.plan("final", q(1), Map.of("ore", q(1)), session())
                .compile();
        boolean[] rolledBack = {false};
        BatchExecutionBackend<String> backend = (inputs, outputs) -> Optional.of(
                new BatchExecutionBackend.PreparedBatch<>() {
                    @Override
                    public void commit() {
                        throw new IllegalStateException("simulated commit failure");
                    }

                    @Override
                    public void rollback() {
                        rolledBack[0] = true;
                    }
                });
        BatchExecutionTransaction<String> transaction = new BatchExecutionTransaction<>(compiled, backend);

        transaction.prepare();
        assertThrows(IllegalStateException.class, transaction::commit);
        assertEquals(BatchExecutionTransaction.State.ROLLED_BACK, transaction.state());
        assertTrue(rolledBack[0]);
    }

    @Test
    void ownedFluxLedgerCommitsHugeResultWithoutLongConversion() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        FluxQuantityLedger<String> ledger = new FluxQuantityLedger<>();
        ledger.add("ore", huge);

        BatchExecutionBackend.PreparedBatch<String> prepared = ledger.prepare(
                Map.of("ore", huge), Map.of("final", huge)).orElseThrow();
        prepared.commit();

        assertEquals(CraftingQuantity.zero(), ledger.amount("ore"));
        assertEquals(huge, ledger.amount("final"));
    }

    @Test
    void ownedFluxLedgerCommitsAbsorbedDebitAndCredit() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        FluxQuantityLedger<String> debitLedger = new FluxQuantityLedger<>();
        debitLedger.add("ore", huge);
        BatchExecutionBackend.PreparedBatch<String> debit = debitLedger.prepare(
                Map.of("ore", q(1)), Map.of("final", q(1))).orElseThrow();
        debit.commit();
        assertEquals(huge, debitLedger.amount("ore"));
        assertEquals(q(1), debitLedger.amount("final"));

        FluxQuantityLedger<String> creditLedger = new FluxQuantityLedger<>();
        creditLedger.add("ore", q(2));
        creditLedger.add("final", huge);
        BatchExecutionBackend.PreparedBatch<String> credit = creditLedger.prepare(
                Map.of("ore", q(1)), Map.of("final", q(1))).orElseThrow();
        credit.commit();
        assertEquals(q(1), creditLedger.amount("ore"));
        assertEquals(huge, creditLedger.amount("final"));
    }

    @Test
    void ownedFluxLedgerStillRejectsInsufficientStock() {
        FluxQuantityLedger<String> ledger = new FluxQuantityLedger<>();
        ledger.add("ore", q(1));

        assertTrue(ledger.prepare(Map.of("ore", q(2)), Map.of("final", q(1))).isEmpty());
        assertEquals(q(1), ledger.amount("ore"));
        assertEquals(q(0), ledger.amount("final"));
        assertTrue(ledger.pendingTransactionIds().isEmpty());
    }

    @Test
    void ownedFluxLedgerRestoresAndCommitsAnAbsorbedDebitOnlyOnce() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        FluxQuantityLedger<String> original = new FluxQuantityLedger<>();
        original.add("ore", huge);
        original.prepare(Map.of("ore", q(1)), Map.of("final", q(2))).orElseThrow();
        UUID transactionId = original.pendingTransactionIds().iterator().next();
        CompoundTag saved = original.toTag(key -> {
            CompoundTag tag = new CompoundTag();
            tag.putString("key", key);
            return tag;
        });
        FluxQuantityLedger<String> restored = new FluxQuantityLedger<>();
        restored.load(saved, tag -> tag.getString("key"));

        restored.recover(transactionId, FluxQuantityLedger.RecoveryAction.COMMIT);

        assertEquals(huge, restored.amount("ore"));
        assertEquals(q(2), restored.amount("final"));
        assertThrows(IllegalStateException.class,
                () -> restored.recover(transactionId, FluxQuantityLedger.RecoveryAction.COMMIT));
        assertEquals(q(2), restored.amount("final"));
    }

    @Test
    void ownedFluxLedgerReservesAndRollsBackWithoutChangingCommittedAmounts() {
        FluxQuantityLedger<String> ledger = new FluxQuantityLedger<>();
        ledger.add("ore", q(4));

        BatchExecutionBackend.PreparedBatch<String> prepared = ledger.prepare(
                Map.of("ore", q(3)), Map.of("final", q(2))).orElseThrow();
        assertEquals(CraftingQuantity.zero(), ledger.available("ore"));
        prepared.rollback();

        assertEquals(q(4), ledger.amount("ore"));
        assertEquals(q(4), ledger.available("ore"));
        assertEquals(CraftingQuantity.zero(), ledger.amount("final"));
    }

    @Test
    void ownedFluxLedgerRoundTripsHugeAmountsAndPendingReceipt() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        FluxQuantityLedger<String> original = new FluxQuantityLedger<>();
        original.add("ore", huge);
        original.prepare(Map.of("ore", huge), Map.of("final", huge)).orElseThrow();
        UUID transactionId = original.pendingTransactionIds().iterator().next();

        CompoundTag saved = original.toTag(key -> {
            CompoundTag tag = new CompoundTag();
            tag.putString("key", key);
            return tag;
        });
        FluxQuantityLedger<String> restored = new FluxQuantityLedger<>();
        restored.load(saved, tag -> tag.getString("key"));

        assertTrue(restored.pendingTransactionIds().contains(transactionId));
        assertEquals(CraftingQuantity.zero(), restored.available("ore"));
        restored.recover(transactionId, FluxQuantityLedger.RecoveryAction.ROLLBACK);
        assertEquals(huge, restored.amount("ore"));
        assertTrue(restored.receipt(transactionId).orElseThrow().state()
                == FluxQuantityLedger.ReceiptState.ROLLED_BACK);
    }

    @Test
    void ownedFluxLedgerCommitsRestoredPendingReceiptOnce() {
        FluxQuantityLedger<String> original = new FluxQuantityLedger<>();
        original.add("ore", q(8));
        original.prepare(Map.of("ore", q(5)), Map.of("final", q(2))).orElseThrow();
        UUID transactionId = original.pendingTransactionIds().iterator().next();
        CompoundTag saved = original.toTag(key -> {
            CompoundTag tag = new CompoundTag();
            tag.putString("key", key);
            return tag;
        });
        FluxQuantityLedger<String> restored = new FluxQuantityLedger<>();
        restored.load(saved, tag -> tag.getString("key"));

        restored.recover(transactionId, FluxQuantityLedger.RecoveryAction.COMMIT);
        assertEquals(q(3), restored.amount("ore"));
        assertEquals(q(2), restored.amount("final"));
        assertThrows(IllegalStateException.class,
                () -> restored.recover(transactionId, FluxQuantityLedger.RecoveryAction.COMMIT));
    }

    private static CraftingQuantity q(long value) {
        return CraftingQuantity.of(value);
    }

    private static CraftingPlanSession<String> session() {
        return new CraftingPlanSession<>(64, 1_000_000_000L);
    }

    @SafeVarargs
    private static WorkbenchBatchPlanner<String> planner(WorkbenchRecipe<String>... recipes) {
        List<WorkbenchRecipe<String>> list = List.of(recipes);
        return new WorkbenchBatchPlanner<>(output -> list.stream()
                .filter(recipe -> recipe.output().equals(output))
                .toList());
    }

    private static WorkbenchRecipe<String> recipe(String id, String output, long outputAmount,
                                                   Map<String, Integer> inputs) {
        return new WorkbenchRecipe<>(id, output, q(outputAmount), inputs.entrySet().stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,
                        entry -> q(entry.getValue()))), true);
    }
}
