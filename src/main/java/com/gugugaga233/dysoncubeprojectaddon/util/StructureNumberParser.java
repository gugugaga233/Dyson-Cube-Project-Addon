package com.gugugaga233.dysoncubeprojectaddon.util;

import java.math.BigDecimal;
import java.math.BigInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class StructureNumberParser {
    private StructureNumberParser() {
    }

    public static BigInteger parseCompressionLevel(String input) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("level is required");
        }
        String value = input.strip();
        if (value.startsWith("+")) {
            value = value.substring(1);
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException("level must be a positive decimal integer");
        }
        if (value.length() > 10_000) {
            throw new IllegalArgumentException("level may contain at most 10000 digits");
        }
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("level must be a positive decimal integer");
            }
        }
        BigInteger level = new BigInteger(value);
        if (level.signum() < 1) {
            throw new IllegalArgumentException("level must be at least 1");
        }
        return level;
    }

    public static ParsedBigNumber parseStructureNumber(String input, boolean allowNegative) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("value is required");
        }

        String value = input.strip();
        boolean negative = value.startsWith("-");
        if (negative || value.startsWith("+")) value = value.substring(1);
        if (negative && !allowNegative) {
            throw new IllegalArgumentException("negative values are not allowed here");
        }
        if (value.isEmpty()) throw new IllegalArgumentException("value is required");

        int lowerExponentMarker = value.indexOf('e');
        int upperExponentMarker = value.indexOf('E');
        if (lowerExponentMarker != value.lastIndexOf('e')
                || upperExponentMarker != value.lastIndexOf('E')
                || lowerExponentMarker != -1 && upperExponentMarker != -1) {
            throw new IllegalArgumentException("use one scientific-notation exponent");
        }
        int exponentMarker = Math.max(lowerExponentMarker, upperExponentMarker);

        String coefficientText = exponentMarker < 0 ? value : value.substring(0, exponentMarker);
        String exponentText = exponentMarker < 0 ? "0" : value.substring(exponentMarker + 1);
        if (exponentText.startsWith("+")) exponentText = exponentText.substring(1);
        if (exponentText.isEmpty() || exponentText.startsWith("-")) {
            throw new IllegalArgumentException("the exponent must be a non-negative integer");
        }
        for (int index = 0; index < exponentText.length(); index++) {
            if (!Character.isDigit(exponentText.charAt(index))) {
                throw new IllegalArgumentException("the exponent must be a non-negative integer");
            }
        }

        BigDecimal coefficient;
        try {
            coefficient = new BigDecimal(coefficientText).stripTrailingZeros();
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("expected an integer or scientific notation such as 1e1000");
        }
        if (coefficient.signum() < 0) {
            throw new IllegalArgumentException("put the sign before the complete value");
        }
        if (coefficient.scale() > 0 && decimalIntegerLessThan(exponentText, coefficient.scale())) {
            throw new IllegalArgumentException("structure amounts must resolve to whole items");
        }

        BigNumber parsed = new BigNumber(coefficient);
        parsed.addExponent(exponentText);
        parsed.normalize();
        return new ParsedBigNumber(parsed, negative && !parsed.isZero());
    }

    private static boolean decimalIntegerLessThan(String value, int comparison) {
        int firstNonZero = 0;
        while (firstNonZero < value.length() && value.charAt(firstNonZero) == '0') firstNonZero++;
        String significant = firstNonZero == value.length() ? "0" : value.substring(firstNonZero);
        String target = Integer.toString(comparison);
        return significant.length() < target.length()
                || significant.length() == target.length() && significant.compareTo(target) < 0;
    }

    public record ParsedBigNumber(BigNumber value, boolean negative) {
    }
}

