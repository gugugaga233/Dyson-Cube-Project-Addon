/*
 * Decompiled with CFR 0.152.
 */
package com.gugugaga233.dysoncubeprojectaddon.util;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

public class NumberUtils {
    public static final int DISPLAY_SIGNIFICANT_DIGITS = 5;
    private static final int MAX_PLAIN_DISPLAY_LENGTH = 18;
    private static final int MAX_LITERAL_EXPONENT_LENGTH = 9;
    private static final int MAX_NESTED_EXPONENT_DEPTH = 3;
    private static final double LOG10_TWO = 0.3010299956639812D;
    private static final Pattern ABSOLUTE_CALCULATION =
            Pattern.compile("^(\\d+) x 2\\^([0-9]+)");
    private static final Pattern DECIMAL_AMOUNT =
            Pattern.compile("^([+-]?)(\\d+)(?:\\.(\\d+))?(?:[eE]([+-]?\\d+))?$");
    private static final MathContext COMPACT_BIG_NUMBER_CONTEXT =
            new MathContext(DISPLAY_SIGNIFICANT_DIGITS, RoundingMode.HALF_UP);
    private static final MathContext PLAIN_DECIMAL_CONTEXT =
            new MathContext(9, RoundingMode.HALF_UP);
    private static final String[] suffixes = new String[]{"", "K", "M", "B", "T", "Q", "Qi", "Sx", "Sp", "O"};
    private static final String[] AE_POSTFIXES = new String[]{"", "K", "M", "G", "T", "P", "E"};
    private static final String[] FLUX_POSTFIXES = new String[]{
            "", "K", "M", "B", "T", "Qa", "Qi", "Sx", "Sp", "Oc", "No",
            "Dc", "Ud", "Dd", "Td", "Qad", "Qid", "Sxd", "Spd", "Ocdd", "Nod",
            "Vg", "Uvg", "Dvg", "Tvg", "Qavg", "Qivg", "Sxvg", "Spvg", "Ocvg", "Novg",
            "Tg", "Utg", "Dtg", "Ttg", "Qatg", "Qitg", "Sxtg", "Sptg", "Octg", "Notg",
            "Qag", "Uqag", "Dqag", "Tqag", "Qaqag", "Qiqag", "Sxqag", "Spqag", "Ocqag", "Noqag",
            "Qig", "UQig", "DQig", "TQig", "QaQig", "QiQig", "SxQig", "SpQig", "OcQig", "NoQig",
            "Sxg", "USxg", "DSxg", "TSxg", "QaSxg", "QiSxg", "SxSxg", "SpSxg", "OcSxg", "NoSxg",
            "Spg", "USpg", "DSpg", "TSpg", "QaSpg", "QiSpg", "SxSpg", "SpSpg", "OcSpg", "NoSpg",
            "Ocg", "UOcg", "DOcg", "TOcg", "QaOcg", "QiOcg", "SxOcg", "SpOcg", "OcOcg", "NoOcg",
            "Nog", "UNog", "DNog", "TNog", "QaNog", "QiNog", "SxNog", "SpNog", "OcNog", "NoNog",
            "C", "Uc"
    };
    private static DecimalFormat formatterWithUnits = new DecimalFormat("####0.#");
    private static volatile boolean scientificDisplay;

    public static boolean isScientificDisplay() {
        return scientificDisplay;
    }

    public static void toggleDisplayMode() {
        scientificDisplay = !scientificDisplay;
    }

    public static Component getDisplayModeLabel() {
        return Component.translatable(scientificDisplay
                ? "gui.dysoncubeproject.display.scientific"
                : "gui.dysoncubeproject.display.units");
    }

    /** Formats an exact Flux integer according to the current UI display mode. */
    public static String getDisplayAbsoluteInteger(AbsoluteInteger value) {
        if (value == null || value.isZero()) return "0";
        return getCompactAbsoluteCalculation(value.toCalculationString());
    }

    /** Formats a server-provided decimal/scientific display without changing the stored value. */
    public static String getDisplayAmount(String value) {
        if (value == null || value.isBlank()) return "0";
        String display = stripFe(value.strip());
        if (display.contains(" / ")) return getDisplayProgressPair(display);
        if (display.contains(" x 2^")) return getCompactAbsoluteCalculation(display);
        if (display.matches("[+-]?\\d+")) return getCompactAbsoluteCalculation(display);
        if (DECIMAL_AMOUNT.matcher(display).matches()) {
            return scientificDisplay ? compactBigNumberDisplay(display) : compactDecimalToFlux(display);
        }
        return display;
    }

    /** Formats both sides of a progress value such as {@code 1E9 / 2E9}. */
    public static String getDisplayProgressPair(String value) {
        if (value == null || value.isBlank()) return "0 / 0";
        int separator = value.indexOf(" / ");
        if (separator < 0) return getDisplayAmount(value);
        return getDisplayAmount(value.substring(0, separator)) + " / "
                + getDisplayAmount(value.substring(separator + 3));
    }

    public static String getFormatedBigNumber(double value) {
        if (value < 1000.0) {
            return String.valueOf((int)Math.ceil(value));
        }
        int exp = (int)(Math.log(value) / Math.log(1000.0));
        if (exp >= suffixes.length) {
            return "Err";
        }
        DecimalFormat decimalFormat = new DecimalFormat("#.#");
        return decimalFormat.format(value / Math.pow(1000.0, exp)) + suffixes[exp];
    }

    /** Formats Flux values without reducing their exponent to double or long. */
    public static String getFormatedBigNumber(BigNumber value) {
        return getCompactBigNumber(value);
    }

    public static String getFluxCompactAmount(BigNumber value) {
        if (value == null || value.isZero()) return "0";
       String exponentText = value.toExponentCalculationString();
        if (!exponentText.matches("[+-]?\\d+")) return getCompactBigNumberScientific(value);

        try {
            long exponent = Long.parseLong(exponentText);
            long unitIndex = exponent >= 3L ? exponent / 3L : 0L;
            if (unitIndex >= FLUX_POSTFIXES.length || exponent - unitIndex * 3L > Integer.MAX_VALUE
                    || exponent - unitIndex * 3L < Integer.MIN_VALUE) {
                return getCompactBigNumberScientific(value);
            }

            BigDecimal coefficient = value.getCoefficient()
                    .round(new MathContext(DISPLAY_SIGNIFICANT_DIGITS, RoundingMode.HALF_UP));
            if (value.signum() < 0 && coefficient.signum() > 0) coefficient = coefficient.negate();
            BigDecimal mantissa = coefficient.scaleByPowerOfTen(
                    (int) (exponent - unitIndex * 3L));
            if (mantissa.abs().compareTo(BigDecimal.valueOf(1000L)) >= 0
                    && unitIndex + 1L < FLUX_POSTFIXES.length) {
                mantissa = mantissa.movePointLeft(3);
                unitIndex++;
            }
            return mantissa.setScale(4, RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
                    + FLUX_POSTFIXES[(int) unitIndex];
        } catch (NumberFormatException | ArithmeticException ignored) {
            return getCompactBigNumberScientific(value);
        }
    }

    /** Formats an exact amount like AE2's item-slot renderer: K, M, G, T, P and E. */
    public static String getAeCompactAmount(AbsoluteInteger value) {
        if (value == null || value.isZero()) return "0";
        return getAeCompactAmount(value.toCalculationString());
    }

    /**
     * Formats a decimal or Flux calculation string for a small AE2 slot. Values beyond
     * AE2's postfix range keep bounded scientific notation; the exact value remains in
     * the tooltip.
     */
    public static String getAeCompactAmount(String value) {
        if (value == null || value.isBlank()) return "0";
        String display = stripFe(value.strip());
        if (display.contains("E(")) return display;
        if (display.contains(" x 2^")) {
            String decimal = getCompactAbsoluteCalculation(display);
            return decimal.equals(display) ? display : getAeCompactAmount(decimal);
        }

        Matcher matcher = DECIMAL_AMOUNT.matcher(display);
        if (!matcher.matches()) return getCompactDecimal(display);

        String integerPart = matcher.group(2);
        String fractionPart = matcher.group(3) == null ? "" : matcher.group(3);
        String digits = integerPart + fractionPart;
        int firstNonZero = 0;
        while (firstNonZero < digits.length() && digits.charAt(firstNonZero) == '0') firstNonZero++;
        if (firstNonZero == digits.length()) return "0";
        digits = digits.substring(firstNonZero);

        long explicitExponent;
        try {
            explicitExponent = matcher.group(4) == null ? 0L : Long.parseLong(matcher.group(4));
        } catch (NumberFormatException ignored) {
            return compactBigNumberDisplay(display);
        }

        long decimalExponent = explicitExponent + integerPart.length() - firstNonZero - 1L;
        if (decimalExponent < 3L) {
            return display;
        }

        int unitIndex = (int) (decimalExponent / 3L);
        if (unitIndex >= AE_POSTFIXES.length) {
            return compactBigNumberDisplay(display);
        }

        int significantLength = Math.min(16, digits.length());
        BigDecimal leading = new BigDecimal((matcher.group(1).equals("-") ? "-" : "")
                + digits.substring(0, significantLength));
        long scaledPower = decimalExponent - (significantLength - 1L) - unitIndex * 3L;
        if (scaledPower > Integer.MAX_VALUE || scaledPower < Integer.MIN_VALUE) {
            return compactBigNumberDisplay(display);
        }
        BigDecimal scaled = leading.movePointRight((int) scaledPower);
        int integerDigits = Math.max(1, scaled.precision() - scaled.scale());
        int fractionDigits = integerDigits < 2 ? 1 : 0;
        String result = scaled.setScale(fractionDigits, RoundingMode.DOWN)
                .stripTrailingZeros().toPlainString();
        return result + AE_POSTFIXES[unitIndex];
    }

    /** Keeps very large Flux values on one GUI line without losing their exponent. */
    public static String getCompactBigNumber(BigNumber value) {
        return scientificDisplay ? getCompactBigNumberScientific(value) : getFluxCompactAmount(value);
    }

    private static String getCompactBigNumberScientific(BigNumber value) {
        if (value == null || value.isZero()) return "0";
        String display = value.toDisplayString();
        if (display.contains("E[")) {
            String exponent = getCompactAbsoluteCalculation(value.toExponentCalculationString());
            return (value.signum() < 0 ? "-1E(" : "1E(") + exponent + ")";
        }
        return compactBigNumberDisplay(display);
    }

    /** Bounded Flux calculation form for detailed number tooltips. */
    public static String getCompactBigNumberStorageCalculation(BigNumber value) {
        if (value == null || value.isZero()) return "0";
        BigDecimal coefficient = value.getCoefficient()
                .round(COMPACT_BIG_NUMBER_CONTEXT)
                .stripTrailingZeros();
        String exponent = value.toExponentCalculationString();
        if (exponent.matches("[+-]?\\d{1,9}")) {
            return coefficient.toPlainString() + " x 10^" + exponent;
        }
        return coefficient.toPlainString() + " x 10^("
                + getCompactAbsoluteStorageCalculation(exponent) + ")";
    }

    /** Returns the expanded meaning of nested scientific notation, or null for ordinary values. */
    public static String getScientificNotationExplanation(String display) {
        if (display == null) return null;
        int marker = display.indexOf("E(");
        if (marker > 0 && display.endsWith(")")) {
            String mantissa = display.substring(0, marker);
            String exponent = display.substring(marker + 2, display.length() - 1);
            return mantissa + " x 10^(" + exponent + ")";
        }

        marker = Math.max(display.indexOf('E'), display.indexOf('e'));
        if (marker <= 0 || marker >= display.length() - 1) return null;
        String exponent = display.substring(marker + 1);
        if (!exponent.matches("[+-]?\\d+")) return null;
        return display.substring(0, marker) + " x 10^" + exponent;
    }

    /**
     * Converts Flux's internal AbsoluteInteger calculation text into a short
     * GUI value without expanding it into a decimal BigInteger.
     */
    public static String getCompactAbsoluteCalculation(String calculation) {
        if (calculation == null || calculation.isBlank()) return "0";
        String value = calculation.strip();
        if (value.matches("[0-9]+")) {
            return scientificDisplay ? getScientificInteger(value) : compactIntegerToFlux(value);
        }
        String compact = scientificDisplay
                ? compactAbsoluteCalculation(value) : compactAbsoluteCalculationFlux(value);
        return compact.equals(value) && value.length() > 24
                ? compactCalculationFallback(value) : compact;
    }

    /** Keeps Flux's exact binary representation bounded for hover text. */
    public static String getCompactAbsoluteStorageCalculation(String calculation) {
        if (calculation == null || calculation.isBlank()) return "0";
        String value = calculation.strip();
        if (value.matches("[0-9]+")) return getScientificInteger(value);

        Matcher matcher = ABSOLUTE_CALCULATION.matcher(value);
        if (matcher.find()) {
            if (value.length() <= 64 && matcher.start() == 0 && matcher.end() == value.length()) {
                return value;
            }
            return getScientificInteger(matcher.group(1))
                    + " x 2^" + compactExponent(matcher.group(2));
        }
        return value.length() <= 64 ? value : compactCalculationFallback(value);
    }

    private static String compactCalculationFallback(String value) {
        Matcher matcher = ABSOLUTE_CALCULATION.matcher(value);
        if (matcher.find()) return compactBinaryCalculation(matcher);
        Matcher decimal = DECIMAL_AMOUNT.matcher(value);
        if (decimal.matches()) return compactBigNumberDisplay(value);
        return value.length() <= 64 ? value : "1E(" + compactScientificDigits(
                Integer.toString(value.length() - 1), 0, 4) + ")";
    }

    static String compactBigNumberDisplay(String rawDisplay) {
        String display = stripFe(rawDisplay);
        int exponentMarker = Math.max(display.indexOf('E'), display.indexOf('e'));
        if (exponentMarker <= 0) return compactPlainDecimal(display);

        try {
            BigDecimal mantissa = new BigDecimal(display.substring(0, exponentMarker))
                    .round(COMPACT_BIG_NUMBER_CONTEXT)
                    .stripTrailingZeros();
            String exponent = display.substring(exponentMarker + 1);
            if (exponent.matches("[+-]?\\d+")) {
                if (mantissa.abs().compareTo(BigDecimal.TEN) >= 0) {
                    mantissa = mantissa.movePointLeft(1).stripTrailingZeros();
                    exponent = incrementDecimalExponent(exponent);
                }
            }
            String compactedExponent = compactExponent(exponent);
            if (compactedExponent.startsWith("(")) {
                return (mantissa.signum() < 0 ? "-1E" : "1E") + compactedExponent;
            }
            return mantissa.toPlainString() + "E" + compactedExponent;
        } catch (NumberFormatException ignored) {
            return display;
        }
    }

    private static String incrementDecimalExponent(String exponent) {
        boolean negative = exponent.startsWith("-");
        String digits = exponent.startsWith("+") || negative
                ? exponent.substring(1) : exponent;
        digits = stripLeadingZeros(digits);
        if (negative) {
            if (digits.equals("0")) return "0";
            return digits.equals("1") ? "0" : "-" + decrementDecimalDigits(digits);
        }
        return incrementDecimalDigits(digits);
    }

    private static String incrementDecimalDigits(String digits) {
        char[] characters = digits.toCharArray();
        for (int index = characters.length - 1; index >= 0; index--) {
            if (characters[index] != '9') {
                characters[index]++;
                return new String(characters);
            }
            characters[index] = '0';
        }
        return "1" + new String(characters);
    }

    private static String decrementDecimalDigits(String digits) {
        char[] characters = digits.toCharArray();
        for (int index = characters.length - 1; index >= 0; index--) {
            if (characters[index] != '0') {
                characters[index]--;
                return stripLeadingZeros(new String(characters));
            }
            characters[index] = '9';
        }
        return "0";
    }

    private static String stripLeadingZeros(String digits) {
        int first = 0;
        while (first < digits.length() - 1 && digits.charAt(first) == '0') first++;
        return digits.substring(first);
    }

    /** Uses nested scientific notation when the exponent itself is too wide for a GUI line. */
    private static String compactExponent(String exponent) {
        return compactExponent(exponent, 0);
    }

    private static String compactExponent(String exponent, int depth) {
        String sign = "";
        String digits = exponent;
        if (digits.startsWith("+") || digits.startsWith("-")) {
            sign = digits.substring(0, 1);
            digits = digits.substring(1);
        }
        digits = stripLeadingZeros(digits);
        if (digits.length() <= MAX_LITERAL_EXPONENT_LENGTH) {
            return sign + digits;
        }
        if (depth == 0 && digits.length() == 25 && digits.charAt(0) == '1'
                && isAllDigits(digits.substring(1), '0')) {
            return "(" + sign + "1E27)";
        }
        if (depth >= MAX_NESTED_EXPONENT_DEPTH) {
            return "(" + sign + digits.substring(0, Math.min(3, digits.length()))
                    + "...E" + digits.length() + ")";
        }
        return "(" + sign + compactScientificDigits(digits, depth + 1, 3) + ")";
    }

    private static String compactPlainDecimal(String display) {
        try {
            BigDecimal number = new BigDecimal(display);
            String plain = number.stripTrailingZeros().toPlainString();
            if (plain.length() <= MAX_PLAIN_DISPLAY_LENGTH) return plain;
            return formatScientific(number, PLAIN_DECIMAL_CONTEXT, false);
        } catch (NumberFormatException ignored) {
            return display;
        }
    }

    /** Compacts decimal text for a GUI without changing the stored number. */
    public static String getCompactDecimal(String value) {
        if (value == null || value.isBlank()) return "0";
        try {
            return getCompactDecimal(new BigDecimal(value));
        } catch (NumberFormatException ignored) {
            return value.length() <= 18 ? value : value.substring(0, 15) + "...";
        }
    }

    /** Compacts a decimal directly, avoiding creation of a potentially enormous plain string. */
    public static String getCompactDecimal(BigDecimal value) {
        if (value == null || value.signum() == 0) return "0";
        int integerDigits = value.precision() - value.scale();
        if (value.precision() <= 18 && integerDigits <= 18 && value.scale() <= 18) {
            return value.stripTrailingZeros().toPlainString();
        }
        return formatScientific(value, COMPACT_BIG_NUMBER_CONTEXT, true);
    }

    /** Formats an exact Flux integer for compact GUI display without changing the stored value. */
    public static String getScientificInteger(AbsoluteInteger value) {
        if (value == null || value.isZero()) return "0";
        String calculation = value.toCalculationString();
        String display = getScientificIntegerExact(calculation);
        if (display.matches("-?1E\\d{4,}")) {
            int exponentMarker = display.indexOf('E');
            return display.substring(0, exponentMarker) + ".0" + display.substring(exponentMarker);
        }
        return display;
    }

    private static String getScientificIntegerExact(String calculation) {
        for (int index = 0; index < calculation.length(); index++) {
            if (!Character.isDigit(calculation.charAt(index))) {
                return compactAbsoluteCalculation(calculation);
            }
        }
        return getScientificInteger(calculation);
    }

    /** Converts Flux's layered binary calculation text into a readable decimal estimate. */
    private static String compactAbsoluteCalculation(String calculation) {
        Matcher matcher = ABSOLUTE_CALCULATION.matcher(calculation);
        if (!matcher.find()) return compactUnknownAbsoluteCalculation(calculation);

        try {
            double binaryExponent = Double.parseDouble(matcher.group(2));
            double logarithm = decimalLog10(matcher.group(1)) + binaryExponent * LOG10_TWO;
            if (!Double.isFinite(logarithm)) return compactBinaryCalculation(matcher);

            long decimalExponent = (long) Math.floor(logarithm);
            BigDecimal mantissa = BigDecimal.valueOf(Math.pow(10.0, logarithm - decimalExponent))
                    .round(COMPACT_BIG_NUMBER_CONTEXT)
                    .stripTrailingZeros();
            if (mantissa.compareTo(BigDecimal.TEN) >= 0) {
                mantissa = mantissa.movePointLeft(1).stripTrailingZeros();
                decimalExponent++;
            }

            // The display-only value still uses Flux's AbsoluteInteger exponent path.
            String compactedExponent = compactExponent(Long.toString(decimalExponent));
            if (compactedExponent.startsWith("(")) {
                return (mantissa.signum() < 0 ? "-1E" : "1E") + compactedExponent;
            }
            BigNumber scientific = BigNumber.scientific(
                    mantissa.toPlainString(), Long.toString(decimalExponent));
            return compactBigNumberDisplay(scientific.toDisplayString());
        } catch (NumberFormatException | ArithmeticException ignored) {
            return compactBinaryCalculation(matcher);
        }
    }

    private static String compactAbsoluteCalculationFlux(String calculation) {
        Matcher matcher = ABSOLUTE_CALCULATION.matcher(calculation);
        if (!matcher.find()) return compactUnknownAbsoluteCalculation(calculation);

        try {
            double binaryExponent = Double.parseDouble(matcher.group(2));
            double logarithm = decimalLog10(matcher.group(1)) + binaryExponent * LOG10_TWO;
            if (!Double.isFinite(logarithm)) return compactBinaryCalculation(matcher);

            long decimalExponent = (long) Math.floor(logarithm);
            BigDecimal mantissa = BigDecimal.valueOf(Math.pow(10.0, logarithm - decimalExponent))
                    .round(COMPACT_BIG_NUMBER_CONTEXT).stripTrailingZeros();
            if (mantissa.compareTo(BigDecimal.TEN) >= 0) {
                mantissa = mantissa.movePointLeft(1).stripTrailingZeros();
                decimalExponent++;
            }
            return compactScientificToFlux(mantissa.toPlainString(), decimalExponent);
        } catch (NumberFormatException | ArithmeticException ignored) {
            return compactBinaryCalculation(matcher);
        }
    }

    private static String compactIntegerToFlux(String digits) {
        return compactDecimalToFlux(digits);
    }

    private static String compactUnknownAbsoluteCalculation(String calculation) {
        Matcher decimal = DECIMAL_AMOUNT.matcher(calculation);
        if (decimal.matches() && decimal.group(3) != null && decimal.group(4) == null
                && decimal.group(2).length() > MAX_PLAIN_DISPLAY_LENGTH
                && isAllDigits(decimal.group(2), '9')
                && isAllDigits(decimal.group(3), '0')) {
            return "10E+" + decimal.group(2).length();
        }
        return getCompactDecimal(calculation);
    }

    private static String compactDecimalToFlux(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) return "0";
        String display = stripFe(rawValue.strip());
        Matcher matcher = DECIMAL_AMOUNT.matcher(display);
        if (!matcher.matches()) return compactBigNumberDisplay(display);

        String integerPart = matcher.group(2);
        String fractionPart = matcher.group(3) == null ? "" : matcher.group(3);
        String digits = integerPart + fractionPart;
        int firstNonZero = 0;
        while (firstNonZero < digits.length() && digits.charAt(firstNonZero) == '0') firstNonZero++;
        if (firstNonZero == digits.length()) return "0";
        digits = digits.substring(firstNonZero);

        long explicitExponent;
        try {
            explicitExponent = matcher.group(4) == null ? 0L : Long.parseLong(matcher.group(4));
        } catch (NumberFormatException ignored) {
            return compactBigNumberDisplay(display);
        }
        long decimalExponent;
        try {
            decimalExponent = Math.addExact(explicitExponent,
                    Math.subtractExact(integerPart.length(), firstNonZero + 1L));
        } catch (ArithmeticException ignored) {
            return compactBigNumberDisplay(display);
        }

        if (decimalExponent < 3L) return compactBigNumberDisplay(display);
        return compactScientificToFlux(matcher.group(1).equals("-") ? "-" : "",
                digits, decimalExponent);
    }

    private static String compactScientificToFlux(String mantissa, long exponent) {
        boolean negative = mantissa.startsWith("-");
        String digits = negative || mantissa.startsWith("+")
                ? mantissa.substring(1) : mantissa;
        return compactScientificToFlux(negative ? "-" : "", digits, exponent);
    }

    private static String compactScientificToFlux(String sign, String digits, long exponent) {
        long unitIndex = exponent / 3L;
        if (unitIndex < 0L || unitIndex >= FLUX_POSTFIXES.length) {
            return compactScientificMantissa(sign, digits, exponent);
        }

        String normalized = digits;
        if (normalized.contains(".")) {
            try {
                BigDecimal decimal = new BigDecimal((sign.equals("-") ? "-" : "") + normalized)
                        .round(COMPACT_BIG_NUMBER_CONTEXT);
                return formatFluxMantissa(decimal, unitIndex, exponent);
            } catch (NumberFormatException ignored) {
                return compactScientificMantissa(sign, normalized, exponent);
            }
        }

        int significantLength = Math.min(16, normalized.length());
        BigDecimal leading;
        try {
            leading = new BigDecimal((sign.equals("-") ? "-" : "")
                    + normalized.substring(0, significantLength));
        } catch (NumberFormatException ignored) {
            return compactScientificMantissa(sign, normalized, exponent);
        }
        long scaledPower;
        try {
            scaledPower = Math.subtractExact(exponent,
                    (significantLength - 1L) + unitIndex * 3L);
        } catch (ArithmeticException ignored) {
            return compactScientificMantissa(sign, normalized, exponent);
        }
        if (scaledPower > Integer.MAX_VALUE || scaledPower < Integer.MIN_VALUE) {
            return compactScientificMantissa(sign, normalized, exponent);
        }
        BigDecimal value = leading.scaleByPowerOfTen((int) scaledPower)
                .round(COMPACT_BIG_NUMBER_CONTEXT);
        return formatFluxMantissa(value, unitIndex, exponent);
    }

    private static String formatFluxMantissa(BigDecimal value, long unitIndex, long exponent) {
        BigDecimal mantissa = value;
        if (mantissa.abs().compareTo(BigDecimal.valueOf(1000L)) >= 0) {
            if (unitIndex + 1L >= FLUX_POSTFIXES.length) {
                return compactScientificMantissa(mantissa.signum() < 0 ? "-" : "",
                        mantissa.abs().movePointLeft(3).toPlainString(), exponent + 3L);
            }
            mantissa = mantissa.movePointLeft(3);
            unitIndex++;
        }
        return mantissa.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros()
                .toPlainString() + FLUX_POSTFIXES[(int) unitIndex];
    }

    private static String compactScientificMantissa(String sign, String digits, long exponent) {
        String compactedExponent = compactExponent(Long.toString(exponent));
        if (compactedExponent.startsWith("(")) {
            return sign + "1E" + compactedExponent;
        }
        String normalized = digits;
        if (normalized.startsWith("+") || normalized.startsWith("-")) {
            if (normalized.startsWith("-")) sign = "-";
            normalized = normalized.substring(1);
        }
        if (normalized.contains(".")) {
            try {
                BigDecimal value = new BigDecimal((sign.equals("-") ? "-" : "") + normalized)
                        .round(COMPACT_BIG_NUMBER_CONTEXT).stripTrailingZeros();
                return value.toPlainString() + "E" + compactedExponent;
            } catch (NumberFormatException ignored) {
                return sign + normalized + "E" + compactedExponent;
            }
        }
        String leading = normalized.substring(0, Math.min(DISPLAY_SIGNIFICANT_DIGITS, normalized.length()));
        String mantissa = leading.charAt(0) + (leading.length() > 1
                ? "." + leading.substring(1).replaceFirst("0+$", "") : "");
        return sign + mantissa + "E" + compactedExponent;
    }

    private static String formatScientific(BigDecimal value, MathContext context,
                                           boolean includePositiveExponentSign) {
        if (value == null || value.signum() == 0) return "0";
        BigDecimal rounded = value.round(context);
        int exponent = rounded.precision() - rounded.scale() - 1;
        BigDecimal mantissa = rounded.movePointLeft(exponent).stripTrailingZeros();
        if (mantissa.abs().compareTo(BigDecimal.TEN) >= 0) {
            mantissa = mantissa.movePointLeft(1).stripTrailingZeros();
            exponent++;
        } else if (mantissa.abs().compareTo(BigDecimal.ONE) < 0) {
            mantissa = mantissa.movePointRight(1).stripTrailingZeros();
            exponent--;
        }
        String exponentText = Integer.toString(exponent);
        if (includePositiveExponentSign && exponent >= 0) exponentText = "+" + exponentText;
        return mantissa.toPlainString() + "E" + exponentText;
    }

    private static boolean isAllDigits(String value, char expected) {
        if (value == null || value.isEmpty()) return false;
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) != expected) return false;
        }
        return true;
    }

    private static double decimalLog10(String digits) {
        int firstNonZero = 0;
        while (firstNonZero < digits.length() && digits.charAt(firstNonZero) == '0') firstNonZero++;
        if (firstNonZero == digits.length()) return Double.NEGATIVE_INFINITY;
        String significant = digits.substring(firstNonZero);
        int sampleLength = Math.min(16, significant.length());
        double sample = Double.parseDouble(significant.substring(0, sampleLength));
        return significant.length() - 1.0D
                + Math.log10(sample) - (sampleLength - 1.0D);
    }

    private static String compactBinaryCalculation(Matcher matcher) {
        String coefficient = getScientificInteger(matcher.group(1));
            return coefficient + " x 2^" + compactExponent(matcher.group(2));
    }

    /** Formats an integer string in scientific notation without expanding it to a primitive type. */
    public static String getScientificInteger(String value) {
        if (value == null || value.isBlank()) return "0";
        return compactScientificDigits(value.strip(), 0);
    }

    private static String compactScientificDigits(String digits, int depth) {
        return compactScientificDigits(digits, depth, DISPLAY_SIGNIFICANT_DIGITS);
    }

    private static String compactScientificDigits(String digits, int depth, int significantDigits) {
        int firstNonZero = 0;
        while (firstNonZero < digits.length() && digits.charAt(firstNonZero) == '0') firstNonZero++;
        if (firstNonZero == digits.length()) return "0";
        digits = digits.substring(firstNonZero);
        if (digits.length() <= significantDigits) return digits;

        int exponent = digits.length() - 1;
        BigInteger coefficient = new BigInteger(digits.substring(0, significantDigits));
        if (digits.charAt(significantDigits) >= '5') coefficient = coefficient.add(BigInteger.ONE);
        String rounded = coefficient.toString();
        if (rounded.length() > significantDigits) {
            exponent++;
            rounded = rounded.substring(0, significantDigits);
        }

        String mantissa = rounded.charAt(0) + "." + rounded.substring(1);
        mantissa = mantissa.replaceFirst("0+$", "").replaceFirst("\\.$", "");
        String exponentText = Integer.toString(exponent);
        return mantissa + "E" + (exponentText.length() > MAX_LITERAL_EXPONENT_LENGTH
                ? compactExponent(exponentText, depth + 1) : exponentText);
    }

    private static String stripFe(String display) {
        return display.endsWith(" FE") ? display.substring(0, display.length() - 3) : display;
    }

    public static double customCeil(double value) {
        if (value == (double)((long)value)) {
            return value;
        }
        return value > 0.0 ? (double)((long)value + 1L) : (double)((long)value);
    }
}

