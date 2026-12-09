package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingPlanSession;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlanner;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;

class WorkbenchBatchPlannerPerformanceTest {
    private static final int WARMUP_ITERATIONS = 8;
    private static final int MEASURED_ITERATIONS = 40;
    private static final long PLANNING_BUDGET_NANOS = 1_000_000_000L;
    private static final CraftingQuantity HUGE_REQUEST = CraftingQuantity.scientific(
            "1", AbsoluteInteger.parse("100000000000"));

    @Test
    void recordsPlannerCostForLargeQuantityRecipeGraphs(TestReporter reporter) throws IOException {
        WorkbenchBatchPlanner<String> deepChain = createDeepChain(96);
        WorkbenchBatchPlanner<String> sharedSubrecipes = createSharedSubrecipes(64);
        WorkbenchBatchPlanner<String> mixedYields = createMixedYieldChain(96);

        String chainResult = measure("deep-chain", deepChain, "node-95", 97);
        String sharedResult = measure("shared-subrecipes", sharedSubrecipes, "target", 67);
        String mixedResult = measure("mixed-yield-chain", mixedYields, "node-95", 97);
        String report = chainResult + System.lineSeparator() + sharedResult + System.lineSeparator()
                + mixedResult + System.lineSeparator()
                + measureStockMix("0") + System.lineSeparator()
                + measureStockMix("30") + System.lineSeparator()
                + measureStockMix("100000000000") + System.lineSeparator()
                + measureNestedMix("0") + System.lineSeparator()
                + measureNestedMix("30") + System.lineSeparator()
                + measureNestedMix("100000000000") + System.lineSeparator();
        reporter.publishEntry("planner-performance", report);
        Files.writeString(Path.of(System.getProperty("java.io.tmpdir"),
                "dyson-batch-planner-performance.txt"), report, StandardCharsets.UTF_8);
    }

    private static String measureStockMix(String exponent) {
        var scale = CraftingQuantity.scientific("1", AbsoluteInteger.parse(exponent));
        var requested = scale.multiply(CraftingQuantity.of(9));
        var available = Map.of("first", scale.multiply(CraftingQuantity.of(2)),
                "second", scale.multiply(CraftingQuantity.of(3)));
        var recipes = List.of(new WorkbenchRecipe<>("a", "target", CraftingQuantity.of(4),
                        Map.of("first", CraftingQuantity.of(2)), true),
                new WorkbenchRecipe<>("b", "target", CraftingQuantity.of(5),
                        Map.of("second", CraftingQuantity.of(3)), true));
        var planner = new WorkbenchBatchPlanner<String>(output -> output.equals("target") ? recipes : List.of());
        long[] elapsedNanos = new long[MEASURED_ITERATIONS];
        for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
            long startedAt = System.nanoTime();
            var plan = planner.plan("target", requested, available,
                    new CraftingPlanSession<>(256, PLANNING_BUDGET_NANOS)).compile();
            assertEquals(available, plan.inputDebits());
            assertEquals(Map.of("target", requested), plan.finalOutputs());
            assertEquals(Map.of("a", scale, "b", scale), plan.recipeOperations());
            assertEquals(3, plan.visitedNodes());
            if (iteration >= 0) elapsedNanos[iteration] = System.nanoTime() - startedAt;
        }
        Arrays.sort(elapsedNanos);
        return String.format(Locale.ROOT,
                "mixed-stock-patterns: scale=1e%s, nodes=3, iterations=%d, p50=%.3fms, p95=%.3fms",
                exponent, MEASURED_ITERATIONS, elapsedNanos[MEASURED_ITERATIONS / 2] / 1_000_000.0,
                elapsedNanos[(int) Math.ceil(MEASURED_ITERATIONS * 0.95) - 1] / 1_000_000.0);
    }

    private static String measureNestedMix(String exponent) {
        var scale = CraftingQuantity.scientific("1", AbsoluteInteger.parse(exponent));
        var requested = scale.multiply(CraftingQuantity.of(2));
        var available = Map.of("ore_a", scale, "ore_b", scale);
        var recipes = List.of(recipe("target", "target", Map.of("component", 1L)),
                recipe("a", "component", Map.of("part_a", 1L)),
                recipe("b", "component", Map.of("part_b", 1L)),
                recipe("part_a", "part_a", Map.of("ore_a", 1L)),
                recipe("part_b", "part_b", Map.of("ore_b", 1L)));
        var planner = new WorkbenchBatchPlanner<String>(output -> recipes.stream()
                .filter(recipe -> recipe.output().equals(output)).toList());
        long[] elapsedNanos = new long[MEASURED_ITERATIONS];
        for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
            long startedAt = System.nanoTime();
            var plan = planner.plan("target", requested, available,
                    new CraftingPlanSession<>(256, PLANNING_BUDGET_NANOS)).compile();
            assertEquals(available, plan.inputDebits());
            assertEquals(Map.of("target", requested), plan.finalOutputs());
            assertEquals(Map.of("target", requested, "a", scale, "b", scale, "part_a", scale, "part_b", scale),
                    plan.recipeOperations());
            assertEquals(6, plan.visitedNodes());
            if (iteration >= 0) elapsedNanos[iteration] = System.nanoTime() - startedAt;
        }
        Arrays.sort(elapsedNanos);
        return String.format(Locale.ROOT,
                "nested-mixed-patterns: scale=1e%s, nodes=6, iterations=%d, p50=%.3fms, p95=%.3fms",
                exponent, MEASURED_ITERATIONS, elapsedNanos[MEASURED_ITERATIONS / 2] / 1_000_000.0,
                elapsedNanos[(int) Math.ceil(MEASURED_ITERATIONS * 0.95) - 1] / 1_000_000.0);
    }

    private static String measure(String scenario, WorkbenchBatchPlanner<String> planner,
                                  String target, int expectedNodes) {
        for (int iteration = 0; iteration < WARMUP_ITERATIONS; iteration++) {
            verifyPlan(planner, target, expectedNodes);
        }

        long[] elapsedNanos = new long[MEASURED_ITERATIONS];
        for (int iteration = 0; iteration < MEASURED_ITERATIONS; iteration++) {
            long startedAt = System.nanoTime();
            verifyPlan(planner, target, expectedNodes);
            elapsedNanos[iteration] = System.nanoTime() - startedAt;
        }
        Arrays.sort(elapsedNanos);
        double medianMillis = elapsedNanos[elapsedNanos.length / 2] / 1_000_000.0;
        double p95Millis = elapsedNanos[(int) Math.ceil(elapsedNanos.length * 0.95) - 1] / 1_000_000.0;
        return String.format(Locale.ROOT,
                "%s: request=1e(1e11), nodes=%d, iterations=%d, p50=%.3fms, p95=%.3fms",
                scenario, expectedNodes, MEASURED_ITERATIONS, medianMillis, p95Millis);
    }

    private static void verifyPlan(WorkbenchBatchPlanner<String> planner,
                                   String target, int expectedNodes) {
        WorkbenchBatchPlan<String> plan = planner.plan(target, HUGE_REQUEST, Map.of(),
                new CraftingPlanSession<>(256, PLANNING_BUDGET_NANOS));
        assertEquals(expectedNodes, plan.visitedNodes());
        assertTrue(plan.craftedAmount().compareTo(HUGE_REQUEST) >= 0);
        assertTrue(plan.craftedAmount().compareTo(HUGE_REQUEST.multiply(CraftingQuantity.of(2))) < 0);
        assertTrue(plan.missingInputs().containsKey("ore"));
    }

    private static WorkbenchBatchPlanner<String> createDeepChain(int length) {
        Map<String, List<WorkbenchRecipe<String>>> recipes = new HashMap<>();
        for (int index = 1; index < length; index++) {
            String output = "node-" + index;
            String input = "node-" + (index - 1);
            recipes.put(output, List.of(recipe("chain-" + index, output, Map.of(input, 1L))));
        }
        recipes.put("node-0", List.of(recipe("ore", "node-0", Map.of("ore", 1L))));
        return planner(recipes);
    }

    private static WorkbenchBatchPlanner<String> createSharedSubrecipes(int branchCount) {
        Map<String, WorkbenchRecipe<String>> byOutput = new HashMap<>();
        Map<String, CraftingQuantity> targetInputs = new HashMap<>();
        for (int index = 0; index < branchCount; index++) {
            String branch = "branch-" + index;
            targetInputs.put(branch, CraftingQuantity.one());
            byOutput.put(branch, recipe("recipe-" + branch, branch, Map.of("shared", 1L)));
        }
        byOutput.put("target", new WorkbenchRecipe<>("target-recipe", "target", CraftingQuantity.one(),
                targetInputs, true));
        byOutput.put("shared", recipe("shared-recipe", "shared", Map.of("ore", 1L)));

        Map<String, List<WorkbenchRecipe<String>>> recipes = new HashMap<>();
        byOutput.forEach((output, recipe) -> recipes.put(output, List.of(recipe)));
        return planner(recipes);
    }

    private static WorkbenchBatchPlanner<String> createMixedYieldChain(int length) {
        Map<String, List<WorkbenchRecipe<String>>> recipes = new HashMap<>();
        long[] yields = {3, 4, 9, 8, 64};
        for (int index = 0; index < length; index++) {
            String output = "node-" + index;
            String input = index == 0 ? "ore" : "node-" + (index - 1);
            WorkbenchRecipe<String> recipe = new WorkbenchRecipe<>("mixed-" + index, output,
                    CraftingQuantity.of(yields[index % yields.length]),
                    Map.of(input, CraftingQuantity.of(2)), true);
            recipes.put(output, List.of(recipe));
        }
        return planner(recipes);
    }

    private static WorkbenchBatchPlanner<String> planner(
            Map<String, List<WorkbenchRecipe<String>>> recipes) {
        return new WorkbenchBatchPlanner<>(output -> recipes.getOrDefault(output, List.of()));
    }

    private static WorkbenchRecipe<String> recipe(String id, String output,
                                                   Map<String, Long> inputs) {
        Map<String, CraftingQuantity> quantities = new HashMap<>();
        inputs.forEach((key, amount) -> quantities.put(key, CraftingQuantity.of(amount)));
        return new WorkbenchRecipe<>(id, output, CraftingQuantity.one(), quantities, true);
    }
}
