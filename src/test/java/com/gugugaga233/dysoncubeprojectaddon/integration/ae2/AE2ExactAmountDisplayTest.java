package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class AE2ExactAmountDisplayTest {
    @Test
    void nativePetaAndExaWindowsAreExplicitScientificNumbers() {
        assertEquals("2.3E15", AE2ExactAmountDisplay.format(BigNumber.scientific("2.3", "15"), 1, 3));
        assertEquals("2.3E18", AE2ExactAmountDisplay.format(BigNumber.scientific("2.3", "18"), 1, 3));
        assertEquals("4.6E18", AE2ExactAmountDisplay.format(BigNumber.scientific("4.6", "18"), 1, 3));
    }

    @Test
    void realAmountAboveLongIsNotReplacedWithTheOperationalWindow() {
        BigNumber amount = BigNumber.scientific("1.23456789123456789", "100");
        String before = amount.toCalculationString();
        assertEquals("≈1.23E100", AE2ExactAmountDisplay.format(amount, 1, 3));
        assertEquals("1.23456789123456789E100", AE2ExactAmountDisplay.format(amount, 1, 5));
        assertEquals(before, amount.toCalculationString());
    }

    @Test
    void fluidUsesBucketsAndDoesNotMutateTheStoredMillibuckets() {
        BigNumber amount = BigNumber.scientific("2.5", "100");
        assertEquals("2.5E97", AE2ExactAmountDisplay.format(amount, 1000, 3));
        assertEquals(0, BigNumber.scientific("2.5", "100").compareTo(amount));
        assertEquals("1.25", AE2ExactAmountDisplay.format(BigNumber.valueOf(1250), 1000, 3));
        assertEquals("123", AE2ExactAmountDisplay.format(BigNumber.valueOf(123), 1, 3));
    }

    @Test
    void nonTerminatingUnitConversionIsMarkedApproximate() {
        String display = AE2ExactAmountDisplay.format(
                BigNumber.scientific("1.23456789", "18"), 3, 5);

        assertTrue(AE2ExactAmountDisplay.isApproximate(display), display);
        assertTrue(AE2ExactAmountDisplay.withoutApproximatePrefix(display).startsWith("4.115226"), display);
    }

    @Test
    void scientificSlotFormatDoesNotFollowTheGeneralMetricPreference() {
        boolean previous = NumberUtils.isScientificDisplay();
        try {
            if (previous) NumberUtils.toggleDisplayMode();
            assertEquals("≈1.23E100", AE2ExactAmountDisplay.format(
                    BigNumber.scientific("1.234567", "100"), 1, 3));
        } finally {
            if (NumberUtils.isScientificDisplay() != previous) NumberUtils.toggleDisplayMode();
        }
    }

    @Test
    void hugeExponentStaysBoundedWithoutLosingItsCoefficient() {
        BigNumber amount = BigNumber.scientific("2.34567", "100000000000");
        String display = AE2ExactAmountDisplay.format(amount, 1, 3);
        assertEquals("≈2.34E(1E11)", display);
        assertTrue(display.length() < 32);
        assertFalse(display.contains("Infinity"));
        assertFalse(display.contains("NaN"));
        assertEquals("2.34567E100000000000", AE2ExactAmountDisplay.format(amount, 1, 5));
    }

    @Test
    void saturatedAe2WindowIsIdentifiedAsALowerBoundRatherThanAnExactOrInfiniteValue() {
        assertTrue(AE2ExactAmountDisplay.isAe2AmountSaturated(Long.MAX_VALUE));
        assertFalse(AE2ExactAmountDisplay.isAe2AmountSaturated(Long.MAX_VALUE - 1));
        assertEquals("≥9.22E18", AE2ExactAmountDisplay.AE2_SATURATED_AMOUNT_LABEL);
        assertEquals("9.22E18", AE2ExactAmountDisplay.AE2_SATURATED_AMOUNT_LOWER_BOUND);
    }

    @Test
    void nativeLongLimitFormatsAsScientificNotationWithoutMetricSuffixes() {
        String display = AE2ExactAmountDisplay.format(BigNumber.valueOf(Long.MAX_VALUE), 1, 3);
        assertEquals("≈9.22E18", display);
        assertFalse(display.contains("P"));
        assertFalse(display.contains("Infinity"));
        assertFalse(display.contains("Long.MAX_VALUE"));
    }

    @Test
    void compactPrecisionLossIsExplicitAndExactModeUsesAvailableCoefficientDigits() {
        BigNumber amount = BigNumber.scientific("3.141592653589793238", "42");

        assertEquals("≈3.14E42", AE2ExactAmountDisplay.format(amount, 1, 3));
        assertEquals("3.141592653589793238E42", AE2ExactAmountDisplay.format(amount, 1, 5));
    }

    @Test
    void longExponentTruncationIsMarkedApproximateWithoutExpansion() {
        String display = AE2ExactAmountDisplay.format(
                BigNumber.scientific("2.34567", "12345678901"), 1, 3);

        assertEquals("≈2.34E(1.2345E10)", display);
    }

    @Test
    void defaultTooltipUsesSixDecimalPlacesWhileLegacyFiveStillMeansFullPrecision() {
        BigNumber amount = BigNumber.scientific("1.23456789123456789", "100");
        String before = amount.toCalculationString();

        assertEquals("≈1.234567E100", AE2ExactAmountDisplay.formatDefault(amount, 1));
        assertEquals("1.23456789123456789E100", AE2ExactAmountDisplay.formatExpanded(amount, 1));
        assertEquals("1.23456789123456789E100", AE2ExactAmountDisplay.format(amount, 1, 5));
        assertEquals(before, amount.toCalculationString());
    }

    @Test
    void zeroNegativeValuesAndTinyFractionsRetainTheirMeaning() {
        assertEquals("0", AE2ExactAmountDisplay.formatDefault(BigNumber.ZERO, 1));
        assertEquals("0", AE2ExactAmountDisplay.formatExpanded(BigNumber.ZERO, 1));
        assertEquals("≈-1.234567", AE2ExactAmountDisplay.formatDefault("-1.23456789123456789"));
        assertEquals("-1.23456789123456789", AE2ExactAmountDisplay.formatExpanded("-1.23456789123456789"));
        assertEquals("≈1.234567E-100", AE2ExactAmountDisplay.formatDefault("1.23456789123456789E-100"));
        assertEquals("1.234567E-7", AE2ExactAmountDisplay.formatDefault("0.0000001234567"));
        assertEquals("1.234567", AE2ExactAmountDisplay.formatDefault("1.234567000000"));
        assertEquals("-1.25", AE2ExactAmountDisplay.formatExpanded(BigNumber.valueOf(-1250), 1000));
    }

    @Test
    void expandedTooltipKeepsEveryAvailableExponentDigit() {
        String exponent = "12345678901234567890123456789012345678901234567890123456789012345";
        String value = "2.3456789123456789E" + exponent;

        assertEquals("≈2.345678E(1.234567E64)", AE2ExactAmountDisplay.formatDefault(value));
        assertEquals(value, AE2ExactAmountDisplay.formatExpanded(value));
        assertEquals("2.5E100000000000", AE2ExactAmountDisplay.formatExpanded(
                BigNumber.scientific("2.5", "100000000000"), 1));
    }

    @Test
    void nestedScientificNumbersAndUnitSuffixesUseTheSameSixPlaceLimit() {
        String value = "-2.345678912345E(4.4123456789E987) B";

        assertEquals("≈-2.345678E(4.412345E987) B", AE2ExactAmountDisplay.formatDefault(value));
        assertEquals(value, AE2ExactAmountDisplay.formatExpanded(value));
        assertEquals("≈1.234567E(1.234567E(1.234567E19))", AE2ExactAmountDisplay.formatDefault(
                "1.23456789E(1.23456789E12345678901234567890)"));
    }

    @Test
    void expandedNonDecimalUnitsAreExplicitlyApproximateWithoutChangingStorage() {
        BigNumber amount = BigNumber.valueOf(1);
        String before = amount.toCalculationString();
        String expanded = AE2ExactAmountDisplay.formatExpanded(amount, 3);

        assertEquals("≈0.333333", AE2ExactAmountDisplay.formatDefault(amount, 3));
        assertTrue(expanded.startsWith("≈0.333333333333333333"), expanded);
        assertEquals("0.125", AE2ExactAmountDisplay.formatExpanded(amount, 8));
        assertEquals(before, amount.toCalculationString());
    }
}
