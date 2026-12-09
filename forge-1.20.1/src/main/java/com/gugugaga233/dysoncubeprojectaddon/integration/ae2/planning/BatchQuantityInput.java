package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;

public final class BatchQuantityInput {
    private static final Pattern INPUT = Pattern.compile(
            "^\\+?(\\d+(?:\\.\\d+)?)(?:[eE](\\d+|\\((?:\\d+)(?:[eE]\\d+)?\\)))?$");
    private static final Pattern EXPONENT = Pattern.compile("^(\\d+)[eE](\\d+)$");
    private static final int MAX_EXPONENT_DIGITS = 4096;
    public static final int MAX_LENGTH = 192;

    private BatchQuantityInput() {
    }

    public static CraftingQuantity parse(String input) {
        if (input == null || input.length() > MAX_LENGTH) throw invalid();
        Matcher matcher = INPUT.matcher(input.strip());
        if (!matcher.matches()) throw invalid();
        BigDecimal coefficient = new BigDecimal(matcher.group(1));
        if (coefficient.signum() <= 0) throw invalid();
        String exponentText = matcher.group(2);
        if (exponentText == null) {
            if (coefficient.stripTrailingZeros().scale() > 0) throw invalid();
            return CraftingQuantity.scientific(coefficient.toPlainString(), new AbsoluteInteger());
        }
        if (exponentText.startsWith("(")) {
            exponentText = exponentText.substring(1, exponentText.length() - 1);
        }
        Matcher layered = EXPONENT.matcher(exponentText);
        AbsoluteInteger exponent;
        if (layered.matches()) {
            int zeros;
            try {
                zeros = Integer.parseInt(layered.group(2));
            } catch (NumberFormatException failure) {
                throw invalid();
            }
            if (zeros > MAX_EXPONENT_DIGITS - layered.group(1).length()) throw invalid();
            exponentText = layered.group(1) + "0".repeat(zeros);
        }
        exponent = AbsoluteInteger.parse(exponentText);
        int fractionalPlaces = Math.max(0, coefficient.stripTrailingZeros().scale());
        if (exponent.compareTo(AbsoluteInteger.parse(Integer.toString(fractionalPlaces))) < 0) {
            throw invalid();
        }
        CraftingQuantity quantity = CraftingQuantity.scientific(coefficient.toPlainString(), exponent);
        if (quantity.compareTo(CraftingQuantity.one()) < 0) throw invalid();
        return quantity;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("batch quantity must be a positive whole count, such as 64, 1e10000 or 1e(1e11)");
    }
}
