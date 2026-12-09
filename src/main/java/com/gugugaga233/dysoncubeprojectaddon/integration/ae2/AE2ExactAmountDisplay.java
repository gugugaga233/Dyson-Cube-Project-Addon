package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class AE2ExactAmountDisplay {
    public static final String AE2_SATURATED_AMOUNT_LOWER_BOUND = "9.22E18";
    public static final String AE2_SATURATED_AMOUNT_LABEL = "≥" + AE2_SATURATED_AMOUNT_LOWER_BOUND;
    public static final String APPROXIMATE_PREFIX = "≈";
    private static final int FULL_PRECISION_REQUEST = 5;
    private static final int MAX_EXACT_EXPONENT_DIGITS = 32;
    private static final int TOOLTIP_DECIMAL_PLACES = 6;
    private static final Pattern TOOLTIP_AMOUNT = Pattern.compile(
            "^([+-]?\\d+(?:\\.\\d+)?)(?:[Ee](\\(.+\\)|[+-]?\\d+))?(.*)$");
    private static final Pattern EXPONENT_NUMBER = Pattern.compile("[+-]?\\d+(?:\\.\\d+)?");

    private AE2ExactAmountDisplay() {
    }

    public static boolean isAe2AmountSaturated(long amount) {
        return amount == Long.MAX_VALUE;
    }

    public static boolean isApproximate(String display) {
        return display != null && display.startsWith(APPROXIMATE_PREFIX);
    }

    public static String withoutApproximatePrefix(String display) {
        return isApproximate(display) ? display.substring(APPROXIMATE_PREFIX.length()) : display;
    }

    public static String formatDefault(BigNumber amount, int amountPerUnit) {
        return formatDefault(formatExpanded(amount, amountPerUnit));
    }

    public static String formatExpanded(BigNumber amount, int amountPerUnit) {
        if (amountPerUnit <= 0) {
            throw new IllegalArgumentException("Display units must be positive");
        }
        if (amount == null || amount.signum() == 0) return "0";
        String scientific = amount.deepCopy().toScientificString().replace(" FE", "").strip();
        int marker = scientific.indexOf('E');
        BigDecimal coefficient = new BigDecimal(marker < 0 ? scientific : scientific.substring(0, marker));
        String exponent = marker < 0 ? "0" : scientific.substring(marker + 1);
        boolean approximate = false;
        try {
            coefficient = coefficient.divide(BigDecimal.valueOf(amountPerUnit));
        } catch (ArithmeticException ignored) {
            coefficient = coefficient.divide(BigDecimal.valueOf(amountPerUnit), MathContext.DECIMAL128);
            approximate = true;
        }
        int adjustment = coefficient.precision() - coefficient.scale() - 1;
        coefficient = coefficient.scaleByPowerOfTen(-adjustment).stripTrailingZeros();
        if (exponent.matches("[+-]?\\d+")) {
            BigInteger power = new BigInteger(exponent).add(BigInteger.valueOf(adjustment));
            if (power.compareTo(BigInteger.valueOf(-3)) >= 0
                    && power.compareTo(BigInteger.valueOf(3)) < 0) {
                return markApproximate(coefficient.scaleByPowerOfTen(power.intValue())
                        .stripTrailingZeros().toPlainString(), approximate);
            }
            exponent = power.toString();
        } else if (adjustment != 0) {
            exponent = "(" + exponent + (adjustment > 0 ? "+" : "") + adjustment + ")";
        }
        return markApproximate(coefficient.toPlainString() + "E" + exponent, approximate);
    }

    public static String formatExpanded(String display) {
        return display == null || display.isBlank() ? "0" : display.strip();
    }

    public static String formatDefault(String display) {
        String expanded = formatExpanded(display);
        boolean approximate = isApproximate(expanded);
        Matcher matcher = TOOLTIP_AMOUNT.matcher(withoutApproximatePrefix(expanded));
        if (!matcher.matches()) return expanded;

        BigDecimal coefficient = new BigDecimal(matcher.group(1)).stripTrailingZeros();
        if (coefficient.signum() == 0) return markApproximate("0" + matcher.group(3), approximate);
        String exponent = matcher.group(2);
        if (exponent == null || exponent.matches("[+-]?\\d+")) {
            int adjustment = coefficient.precision() - coefficient.scale() - 1;
            BigInteger power = (exponent == null ? BigInteger.ZERO : new BigInteger(exponent))
                    .add(BigInteger.valueOf(adjustment));
            coefficient = coefficient.scaleByPowerOfTen(-adjustment);
            if (power.compareTo(BigInteger.valueOf(-3)) >= 0
                    && power.compareTo(BigInteger.valueOf(3)) < 0) {
                coefficient = coefficient.scaleByPowerOfTen(power.intValue());
                exponent = null;
            } else {
                String fullExponent = power.toString();
                String shortExponent = compactTooltipNumber(fullExponent);
                approximate |= tooltipNumberLosesPrecision(fullExponent, shortExponent);
                exponent = shortExponent.indexOf('E') < 0 ? shortExponent : "(" + shortExponent + ")";
            }
        } else {
            Matcher numbers = EXPONENT_NUMBER.matcher(exponent);
            StringBuilder shortened = new StringBuilder();
            while (numbers.find()) {
                String original = numbers.group();
                String replacement = compactTooltipNumber(original);
                approximate |= tooltipNumberLosesPrecision(original, replacement);
                if (replacement.indexOf('E') >= 0) replacement = "(" + replacement + ")";
                numbers.appendReplacement(shortened, Matcher.quoteReplacement(replacement));
            }
            numbers.appendTail(shortened);
            exponent = shortened.toString();
        }
        BigDecimal rounded = coefficient.setScale(Math.min(TOOLTIP_DECIMAL_PLACES,
                Math.max(0, coefficient.scale())), RoundingMode.DOWN).stripTrailingZeros();
        approximate |= rounded.compareTo(coefficient) != 0;
        return markApproximate(rounded.toPlainString() + (exponent == null ? "" : "E" + exponent)
                + matcher.group(3), approximate);
    }

    private static String compactTooltipNumber(String number) {
        BigDecimal value = new BigDecimal(number).stripTrailingZeros();
        int power = value.precision() - value.scale() - 1;
        if (power >= 9) {
            return value.scaleByPowerOfTen(-power).setScale(TOOLTIP_DECIMAL_PLACES, RoundingMode.DOWN)
                    .stripTrailingZeros().toPlainString() + "E" + power;
        }
        return value.setScale(Math.min(TOOLTIP_DECIMAL_PLACES, Math.max(0, value.scale())), RoundingMode.DOWN)
                .stripTrailingZeros().toPlainString();
    }

    private static boolean tooltipNumberLosesPrecision(String original, String shortened) {
        return new BigDecimal(original).compareTo(new BigDecimal(shortened)) != 0;
    }

    public static String format(BigNumber amount, int amountPerUnit, int significantDigits) {
        if (amount == null || amount.signum() <= 0) return "0";
        if (amountPerUnit <= 0 || significantDigits <= 0) {
            throw new IllegalArgumentException("Display units and precision must be positive");
        }
        BigDecimal divisor = BigDecimal.valueOf(amountPerUnit);
        BigDecimal inverseUnit;
        boolean approximate = false;
        try {
            inverseUnit = BigDecimal.ONE.divide(divisor);
        } catch (ArithmeticException ignored) {
            inverseUnit = BigDecimal.ONE.divide(divisor, MathContext.DECIMAL128);
            approximate = true;
        }
        BigNumber scaled = amount.deepCopy();
        if (inverseUnit.compareTo(BigDecimal.ONE) != 0) {
            scaled.multiply(new BigNumber(inverseUnit));
        }
        String scientific = scaled.toScientificString().replace(" FE", "").strip();
        int marker = scientific.indexOf('E');
        if (marker < 0) return markApproximate(scientific, approximate);

        boolean fullPrecision = significantDigits >= FULL_PRECISION_REQUEST;
        BigDecimal coefficient = new BigDecimal(scientific.substring(0, marker))
                .stripTrailingZeros();
        int availableDigits = coefficient.precision();
        int displayDigits = fullPrecision ? availableDigits : Math.min(significantDigits, availableDigits);
        if (displayDigits < availableDigits) {
            coefficient = coefficient.round(new MathContext(displayDigits, RoundingMode.DOWN))
                    .stripTrailingZeros();
            approximate = true;
        }
        String exponent = scientific.substring(marker + 1);
        if (exponent.length() <= 9
                && exponent.chars().allMatch(character -> Character.isDigit(character)
                        || character == '-' || character == '+')) {
            int power = Integer.parseInt(exponent);
            if (power >= -3 && power < 3) {
                return markApproximate(
                        coefficient.scaleByPowerOfTen(power).stripTrailingZeros().toPlainString(), approximate);
            }
            return markApproximate(coefficient.toPlainString() + "E" + power, approximate);
        }

        if (exponent.matches("[+-]?\\d+")
                && fullPrecision && exponent.replaceFirst("^[+-]", "").length() <= MAX_EXACT_EXPONENT_DIGITS) {
            return markApproximate(coefficient.toPlainString() + "E" + exponent, approximate);
        }

        String exponentDisplay = compactExponent(exponent, scaled);
        boolean compactedExponent = compactExponentLosesPrecision(exponent);
        return markApproximate(coefficient.toPlainString() + "E(" + exponentDisplay + ")",
                approximate || compactedExponent);
    }

    private static String compactExponent(String exponent, BigNumber scaled) {
        if (exponent.matches("[+-]?\\d+")) {
            boolean negative = exponent.startsWith("-");
            String digits = exponent.replaceFirst("^[+-]", "");
            int firstNonZero = 0;
            while (firstNonZero < digits.length() && digits.charAt(firstNonZero) == '0') firstNonZero++;
            if (firstNonZero == digits.length()) return "0";
            digits = digits.substring(firstNonZero);
            if (digits.length() <= 5) return negative ? "-" + digits : digits;
            String leading = digits.substring(0, Math.min(5, digits.length()));
            String fraction = leading.substring(1).replaceFirst("0+$", "");
            String compact = leading.charAt(0) + (fraction.isEmpty() ? "" : "." + fraction)
                    + "E" + (digits.length() - 1);
            return negative ? "-" + compact : compact;
        }
        return NumberUtils.getCompactAbsoluteStorageCalculation(scaled.toExponentCalculationString());
    }

    private static boolean compactExponentLosesPrecision(String exponent) {
        if (!exponent.matches("[+-]?\\d+")) return true;
        String digits = exponent.replaceFirst("^[+-]", "");
        int firstNonZero = 0;
        while (firstNonZero < digits.length() && digits.charAt(firstNonZero) == '0') firstNonZero++;
        if (firstNonZero == digits.length()) return false;
        digits = digits.substring(firstNonZero);
        if (digits.length() <= 5) return false;
        for (int index = 5; index < digits.length(); index++) {
            if (digits.charAt(index) != '0') return true;
        }
        return false;
    }

    private static String markApproximate(String display, boolean approximate) {
        return approximate ? APPROXIMATE_PREFIX + display : display;
    }
}
