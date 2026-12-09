package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.AEItemKey;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

class ProcessingBatchPlannerTest {
    private final ProcessingBatchPlanner planner = new ProcessingBatchPlanner();
    private final AEItemKey ore = AEItemKey.of(Items.RAW_IRON);
    private final AEItemKey ingot = AEItemKey.of(Items.IRON_INGOT);
    private final AEItemKey slag = AEItemKey.of(Items.GRAVEL);

    @Test
    void roundsUpOperationsAndScalesEveryOutputInputAndFixedEnergyCost() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(3)), Map.of(ingot, q(2), slag, q(1)), q(2));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(5), Map.of(ore, q(9)), q(5));

        assertSame(pattern, plan.pattern());
        assertEquals(q(3), plan.operationCount());
        assertEquals(Map.of(ore, q(9)), plan.inputDebits());
        assertEquals(Map.of(ingot, q(6), slag, q(3)), plan.outputs());
        assertEquals(q(6), plan.energyRequiredFe());
        assertEquals(q(1), plan.missingEnergyFe());
        assertTrue(plan.missingInputs().isEmpty());
        assertFalse(plan.isReady());
    }

    @Test
    void reportsMissingInputsAndEnergyWithoutUsingOutputsToFundInputs() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(2)), Map.of(ore, q(1), ingot, q(1)), q(3));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(2), Map.of(ore, q(1)), q(2));

        assertEquals(Map.of(ore, q(4)), plan.inputDebits());
        assertEquals(Map.of(ore, q(2), ingot, q(2)), plan.outputs());
        assertEquals(Map.of(ore, q(3)), plan.missingInputs());
        assertEquals(q(4), plan.missingEnergyFe());
        assertFalse(plan.isReady());
    }

    @Test
    void doesNotOffsetNewProductionWithExistingTargetStockOrMutateTheSnapshot() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), q(1));
        Map<AEItemKey, CraftingQuantity> stock = new LinkedHashMap<>(Map.of(ore, q(3), ingot, q(500)));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(3), stock, q(3));

        assertEquals(q(3), plan.operationCount());
        assertEquals(Map.of(ore, q(3)), plan.inputDebits());
        assertEquals(Map.of(ingot, q(3)), plan.outputs());
        assertEquals(Map.of(ore, q(3), ingot, q(500)), stock);
        assertTrue(plan.isReady());
        stock.clear();
        assertEquals(Map.of(ore, q(3)), plan.inputDebits());
        assertTrue(plan.isReady());
    }

    @Test
    void canRequestASecondaryOutputAndStillIncludesEveryOutput() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(1)), Map.of(ingot, q(3), slag, q(2)), q(4));
        ProcessingBatchPlan plan = planner.plan(pattern, slag, q(5), Map.of(ore, q(3)), q(12));

        assertEquals(q(3), plan.operationCount());
        assertEquals(Map.of(ingot, q(9), slag, q(6)), plan.outputs());
        assertTrue(plan.isReady());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e30", "1e80", "1e(1e11)"})
    void scalesLayeredRequestsWithoutEnumeratingOperations(String text) {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(2)), Map.of(ingot, q(2), slag, q(1)), q(3));
        CraftingQuantity requested = BatchQuantityInput.parse(text);
        CraftingQuantity stock = requested.multiply(q(10));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, requested, Map.of(ore, stock), stock);

        assertEquals(requested, plan.outputs().get(ingot));
        assertEquals(plan.operationCount(), plan.outputs().get(slag));
        assertEquals(plan.operationCount().multiply(q(2)), plan.inputDebits().get(ore));
        assertEquals(plan.operationCount().multiply(q(3)), plan.energyRequiredFe());
        assertTrue(plan.isReady());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e19", "1e59", "1e60", "1e100", "1e(1e11)"})
    void nonDivisibleYieldsNeverUnderproduceAtSupportedPrecision(String text) {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(1)), Map.of(ingot, q(3)), q(0));
        CraftingQuantity requested = BatchQuantityInput.parse(text);
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, requested, Map.of(), q(0));

        assertTrue(plan.operationCount().isWholeNumber());
        assertTrue(plan.outputs().get(ingot).compareTo(requested) >= 0);
        assertEquals(Map.of(ore, plan.inputDebits().get(ore)), plan.missingInputs());
        assertTrue(plan.missingEnergyFe().isZero());
    }

    @Test
    void acceptsAbsorbedStockSubtractionAsAPlannedLogicalDebit() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), q(1));
        CraftingQuantity stock = BatchQuantityInput.parse("1e100");
        assertEquals(stock, stock.subtract(q(1)));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(1), Map.of(ore, stock), stock);

        assertTrue(plan.isReady());
        assertEquals(Map.of(ore, q(1)), plan.inputDebits());
        assertEquals(Map.of(ingot, q(1)), plan.outputs());
        assertEquals(q(1), plan.energyRequiredFe());
    }

    @Test
    void tracksMissingInputsAndEnergyIndependentlyIncludingFreeRecipes() {
        ProcessingPatternSpec free = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), q(0));
        ProcessingPatternSpec charged = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), q(3));
        ProcessingBatchPlan missingInput = planner.plan(free, ingot, q(1), Map.of(), q(0));
        assertEquals(Map.of(ore, q(1)), missingInput.missingInputs());
        assertTrue(missingInput.missingEnergyFe().isZero());
        ProcessingBatchPlan missingEnergy = planner.plan(charged, ingot, q(1), Map.of(ore, q(1)), q(2));
        assertTrue(missingEnergy.missingInputs().isEmpty());
        assertEquals(q(1), missingEnergy.missingEnergyFe());
        assertTrue(planner.plan(free, ingot, q(1), Map.of(ore, q(1)), q(0)).isReady());
    }

    @Test
    void preservesFractionalPerOperationEnergyAndLargeEnergyTotals() {
        CraftingQuantity quarter = CraftingQuantity.from(new BigNumber("0.25"));
        ProcessingPatternSpec fractional = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), quarter);
        ProcessingBatchPlan finite = planner.plan(fractional, ingot, q(6), Map.of(ore, q(6)), q(1));
        assertEquals(CraftingQuantity.from(new BigNumber("1.5")), finite.energyRequiredFe());
        assertEquals(CraftingQuantity.from(new BigNumber("0.5")), finite.missingEnergyFe());
        ProcessingBatchPlan fractionalStock = planner.plan(fractional, ingot, q(1), Map.of(ore, q(1)),
                CraftingQuantity.from(new BigNumber("0.125")));
        assertEquals(CraftingQuantity.from(new BigNumber("0.125")), fractionalStock.missingEnergyFe());

        CraftingQuantity enormous = BatchQuantityInput.parse("1e(1e11)");
        ProcessingPatternSpec hugeCost = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), enormous);
        ProcessingBatchPlan large = planner.plan(hugeCost, ingot, enormous, Map.of(ore, enormous), q(0));
        assertEquals(enormous.multiply(enormous), large.energyRequiredFe());
        assertEquals(large.energyRequiredFe(), large.missingEnergyFe());
    }

    @Test
    void retainsExactComponentIdentityForRecipeIngredients() {
        ItemStack renamedStack = new ItemStack(Items.RAW_IRON);
        renamedStack.set(DataComponents.CUSTOM_NAME, Component.literal("different ore"));
        AEItemKey renamed = AEItemKey.of(renamedStack);
        ProcessingPatternSpec pattern = pattern(Map.of(renamed, q(1)), Map.of(ingot, q(1)), q(0));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(1), Map.of(ore, q(100)), q(0));

        assertEquals(Map.of(renamed, q(1)), plan.missingInputs());
        assertFalse(plan.isReady());
    }

    @Test
    void keepsSpecificationAndPlanMapsImmutableAndRetainsAllOutputs() {
        Map<AEItemKey, CraftingQuantity> inputs = new LinkedHashMap<>(Map.of(ore, q(1)));
        Map<AEItemKey, CraftingQuantity> outputs = new LinkedHashMap<>(Map.of(ingot, q(1), slag, q(1)));
        ProcessingPatternSpec pattern = pattern(inputs, outputs, q(1));
        inputs.clear();
        outputs.clear();
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(2), Map.of(ore, q(2)), q(2));

        assertEquals(2, plan.outputs().size());
        assertThrows(UnsupportedOperationException.class, () -> plan.outputs().remove(slag));
        assertThrows(UnsupportedOperationException.class, () -> pattern.inputsPerOperation().clear());
        assertThrows(IllegalArgumentException.class, () -> new ProcessingBatchPlan(pattern,
                ingot, q(2), q(2), plan.availableInputs(), plan.inputDebits(), Map.of(ingot, q(2)),
                plan.missingInputs(), plan.availableEnergyFe(), plan.energyRequiredFe(), plan.missingEnergyFe()));
        assertThrows(IllegalArgumentException.class, () -> new ProcessingBatchPlan(pattern,
                ingot, q(2), q(2), plan.availableInputs(), plan.inputDebits(), plan.outputs(),
                Map.of(slag, q(1)), plan.availableEnergyFe(), plan.energyRequiredFe(), plan.missingEnergyFe()));
    }

    @Test
    void rejectsInvalidCountsEmptyPatternsAndUnsupportedTargets() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), q(1));
        CraftingQuantity fractional = CraftingQuantity.from(new BigNumber("1.5"));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(pattern, ingot, q(0), Map.of(), q(0)));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(pattern, ingot, fractional, Map.of(), q(0)));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(pattern, ingot, q(1), Map.of(ore, fractional), q(0)));
        PlanningFallback unsupported = assertThrows(PlanningFallback.class,
                () -> planner.plan(pattern, slag, q(1), Map.of(), q(1)));
        assertEquals(PlanningFallback.Reason.UNSUPPORTED_RECIPE, unsupported.reason());
        assertThrows(IllegalArgumentException.class, () -> pattern(Map.of(), Map.of(ingot, q(1)), q(0)));
        assertThrows(IllegalArgumentException.class, () -> pattern(Map.of(ore, q(1)), Map.of(), q(0)));
        assertThrows(IllegalArgumentException.class, () -> pattern(Map.of(ore, q(0)), Map.of(ingot, q(1)), q(0)));
        assertThrows(IllegalArgumentException.class, () -> pattern(Map.of(ore, q(1)), Map.of(ingot, fractional), q(0)));
        assertThrows(IllegalArgumentException.class, () -> pattern(Map.of(ore, BatchQuantityInput.parse("1e30")),
                Map.of(ingot, q(1)), q(0)));
    }

    @Test
    void detectsWholeCountsAcrossFiniteAndLayeredExponents() {
        assertTrue(CraftingQuantity.of(Long.MAX_VALUE).isWholeNumber());
        assertTrue(BatchQuantityInput.parse("1e(1e11)").isWholeNumber());
        assertFalse(CraftingQuantity.from(new BigNumber("1.5")).isWholeNumber());
        assertFalse(CraftingQuantity.from(new BigNumber("100.5")).isWholeNumber());
        assertTrue(CraftingQuantity.scientific("1.234", AbsoluteInteger.parse("3")).isWholeNumber());
        assertFalse(CraftingQuantity.scientific("1.234", AbsoluteInteger.parse("2")).isWholeNumber());
    }

    @ParameterizedTest
    @CsvSource({"0,true", "0.5,false", "1.000,true", "10000000000000000000,true", "10000000000000000000.5,false"})
    void detectsWholeCountsBeyondTheFiniteBridgeWithoutChangingTheValue(String text, boolean expected) {
        CraftingQuantity original = CraftingQuantity.from(new BigNumber(text));
        var tag = original.toTag();
        assertEquals(expected, original.isWholeNumber());
        assertEquals(tag, original.toTag());
    }

    @Test
    void finiteRoundUpMatchesIntegerArithmeticAcrossMultipleYieldsAndRequests() {
        for (long yield = 1; yield <= 16; yield++) {
            ProcessingPatternSpec pattern = pattern(Map.of(ore, q(3)), Map.of(ingot, q(yield), slag, q(2)), q(5));
            for (long requested = 1; requested <= 48; requested++) {
                long expectedOperations = (requested + yield - 1) / yield;
                ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(requested), Map.of(), q(0));
                assertEquals(q(expectedOperations), plan.operationCount());
                assertEquals(q(expectedOperations * yield), plan.outputs().get(ingot));
                assertEquals(q(expectedOperations * 2), plan.outputs().get(slag));
                assertEquals(q(expectedOperations * 3), plan.inputDebits().get(ore));
                assertEquals(q(expectedOperations * 5), plan.energyRequiredFe());
            }
        }
    }

    @Test
    void recipeBoundaryIsFiniteButNeitherOperationCountNorBatchTotalIsLongLimited() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(Long.MAX_VALUE)),
                Map.of(ingot, q(Long.MAX_VALUE)), q(1));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(Long.MAX_VALUE).multiply(q(2)), Map.of(), q(0));
        assertEquals(q(2), plan.operationCount());
        assertEquals(q(Long.MAX_VALUE).multiply(q(2)), plan.outputs().get(ingot));
        assertEquals(plan.outputs().get(ingot), plan.inputDebits().get(ore));
    }

    @Test
    void planConstructorCannotSuppressShortagesOrChangeTheBatchCharge() {
        ProcessingPatternSpec pattern = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1), slag, q(2)), q(2));
        ProcessingBatchPlan plan = planner.plan(pattern, ingot, q(2), Map.of(ore, q(1)), q(1));
        assertThrows(IllegalArgumentException.class, () -> new ProcessingBatchPlan(pattern,
                ingot, q(2), q(2), plan.availableInputs(), plan.inputDebits(), plan.outputs(),
                Map.of(), plan.availableEnergyFe(), plan.energyRequiredFe(), plan.missingEnergyFe()));
        assertThrows(IllegalArgumentException.class, () -> new ProcessingBatchPlan(pattern,
                ingot, q(2), q(2), plan.availableInputs(), plan.inputDebits(), plan.outputs(),
                plan.missingInputs(), plan.availableEnergyFe(), plan.energyRequiredFe(), q(0)));
        assertThrows(IllegalArgumentException.class, () -> new ProcessingBatchPlan(pattern,
                ingot, q(2), q(2), plan.availableInputs(), plan.inputDebits(), plan.outputs(),
                plan.missingInputs(), plan.availableEnergyFe(), q(2), q(1)));
        assertThrows(IllegalArgumentException.class, () -> new ProcessingBatchPlan(pattern,
                ingot, q(2), q(1), plan.availableInputs(), plan.inputDebits(), plan.outputs(),
                plan.missingInputs(), plan.availableEnergyFe(), plan.energyRequiredFe(), plan.missingEnergyFe()));
    }

    @Test
    void patternIdentityIncludesTheDefinitionComponentsAndAdapterAndRecipeIds() {
        ProcessingPatternSpec original = pattern(Map.of(ore, q(1)), Map.of(ingot, q(1)), q(0));
        ItemStack definition = new ItemStack(Items.PAPER);
        definition.set(DataComponents.CUSTOM_NAME, Component.literal("second processing pattern"));
        AEItemKey patternKey = AEItemKey.of(definition);
        ProcessingPatternSpec changed = new ProcessingPatternSpec(ResourceLocation.parse("test:other_adapter"),
                ResourceLocation.parse("test:other_recipe"), patternKey,
                original.inputsPerOperation(), original.outputsPerOperation(), original.energyPerOperationFe());
        ProcessingBatchPlan plan = planner.plan(changed, ingot, q(1), Map.of(ore, q(1)), q(0));
        definition.set(DataComponents.CUSTOM_NAME, Component.literal("changed after describing"));
        assertEquals(ResourceLocation.parse("test:other_adapter"), plan.pattern().adapterId());
        assertEquals(ResourceLocation.parse("test:other_recipe"), plan.pattern().recipeId());
        assertEquals(patternKey, plan.pattern().patternKey());
        assertEquals(Component.literal("second processing pattern"),
                plan.pattern().patternKey().toStack().get(DataComponents.CUSTOM_NAME));
    }

    private static ProcessingPatternSpec pattern(Map<AEItemKey, CraftingQuantity> inputs,
                                                 Map<AEItemKey, CraftingQuantity> outputs,
                                                 CraftingQuantity energy) {
        return new ProcessingPatternSpec(ResourceLocation.parse("test:adapter"),
                ResourceLocation.parse("test:recipe"), AEItemKey.of(Items.PAPER), inputs, outputs, energy);
    }

    private static CraftingQuantity q(long value) {
        return CraftingQuantity.of(value);
    }
}
