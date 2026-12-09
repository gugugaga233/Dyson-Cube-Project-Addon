package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;

class BatchQuantityInputTest {
    @Test
    void acceptsWholeAndScientificCounts() {
        assertEquals(CraftingQuantity.of(64), BatchQuantityInput.parse("64"));
        assertEquals(CraftingQuantity.of(1250), BatchQuantityInput.parse("1.25e3"));
        assertEquals(CraftingQuantity.of(1), BatchQuantityInput.parse("1.000"));
    }

    @Test
    void acceptsLayeredExponentWithoutExpandingTheQuantity() {
        assertEquals(CraftingQuantity.scientific("1", AbsoluteInteger.parse("100000000000")),
                BatchQuantityInput.parse("1e(1e11)"));
        assertEquals(CraftingQuantity.scientific("3", AbsoluteInteger.parse("10000")),
                BatchQuantityInput.parse("3e10000"));
    }

    @Test
    void rejectsFractionsAndUnboundedInputWork() {
        for (String input : new String[]{"0", "-1", "NaN", "Infinity", "1.5", "1.25e1",
                "1e-2", "1e(1e1000000000)", "1e(1e4096)", "1e(99e4095)", "1".repeat(193)}) {
            assertThrows(IllegalArgumentException.class, () -> BatchQuantityInput.parse(input));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, 4095})
    void acceptsThousandDigitExponentWithoutExpandingTheRequestedItemCount(int decimalZeros) {
        CraftingQuantity quantity = BatchQuantityInput.parse("1e(1e" + decimalZeros + ")");

        assertEquals(CraftingQuantity.scientific("1", AbsoluteInteger.parse("1" + "0".repeat(decimalZeros))), quantity);
        assertEquals(quantity, CraftingQuantity.fromTag(quantity.toTag()));
        assertTrue(quantity.toFluxValue().getCoefficient().precision() <= 60);
    }

    @Test
    void compressionArithmeticKeepsSixtySignificantDigitsAndAbsorbsTinyChanges() {
        CraftingQuantity quantity = CraftingQuantity.one();
        for (int index = 0; index < 100; index++) {
            quantity = quantity.multiply(CraftingQuantity.of(9));
            assertTrue(quantity.toFluxValue().getCoefficient().precision() <= 60,
                    "compression arithmetic must not accumulate the full integer coefficient");
        }
        assertEquals(quantity, CraftingQuantity.fromTag(quantity.toTag()));
        CraftingQuantity enormous = BatchQuantityInput.parse("1e(1e11)");
        assertEquals(enormous, enormous.add(CraftingQuantity.one()));
        assertEquals(enormous, enormous.subtract(CraftingQuantity.one()));
    }

    @Test
    void quantityBoundaryRoundsOnlyTheCoefficientAndPreservesTheLayeredExponent() {
        var original = sonar.fluxnetworks.api.energy.BigNumber.fromExponentDigit(
                "1." + "2345678901".repeat(9), 0, 1, 2);
        assertTrue(original.getCoefficient().precision() > 60);
        CraftingQuantity quantity = CraftingQuantity.from(original);
        assertEquals(original.getCoefficient().round(new java.math.MathContext(60, java.math.RoundingMode.DOWN))
                        .stripTrailingZeros(),
                quantity.toFluxValue().getCoefficient());
        assertEquals(0, original.compareExponentLevel(quantity.toFluxValue()));
        assertEquals(2, quantity.toFluxValue().getM(1));
        assertEquals(quantity, CraftingQuantity.fromTag(original.toTag()));
        assertEquals(quantity, CraftingQuantity.fromTag(quantity.toTag()));
        assertTrue(original.getCoefficient().precision() > 60);
    }
}
