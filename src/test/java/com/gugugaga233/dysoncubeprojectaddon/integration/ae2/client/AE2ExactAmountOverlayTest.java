package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class AE2ExactAmountOverlayTest {
    @Test
    void scientificAmountIsSplitIntoReadableCoefficientAndExponentLines() {
        List<String> lines = AE2ExactAmountOverlay.labelLines("2.3E100", String::length, 5);

        assertEquals(List.of("2.3", "E100"), lines);
        assertEquals("2.3E100", String.join("", lines));
    }

    @Test
    void nestedScientificExponentWrapsWithoutDroppingCharacters() {
        String value = "2.3E(1E11)";
        List<String> lines = AE2ExactAmountOverlay.labelLines(value, String::length, 5);

        assertEquals(List.of("2.3", "E(1E1", "1)"), lines);
        assertEquals(value, String.join("", lines));
    }

    @Test
    void approximateLongExponentFitsThreeSlotLinesWithoutLosingItsMarker() {
        String value = "≈2.34E(1E11)";
        List<String> lines = AE2ExactAmountOverlay.labelLines(value, String::length, 5);

        assertEquals(List.of("≈2.34", "E(1E1", "1)"), lines);
        assertEquals(value, String.join("", lines));
        assertTrue(lines.stream().allMatch(line -> AE2ExactAmountOverlay.labelScale(line.length(), false)
                * line.length() <= 17.0F));
    }

    @Test
    void ordinaryAmountsRemainAWholeSingleLabel() {
        assertEquals(List.of("123"), AE2ExactAmountOverlay.labelLines("123", String::length, 5));
    }

    @Test
    void misleadingOrIncompleteLabelsAreNeverRendered() {
        assertTrue(AE2ExactAmountOverlay.labelLines("2.3E", String::length, 5).isEmpty());
        assertTrue(AE2ExactAmountOverlay.labelLines("2.3P", String::length, 5).isEmpty());
        assertTrue(AE2ExactAmountOverlay.labelLines("2.3...", String::length, 5).isEmpty());
        assertTrue(AE2ExactAmountOverlay.labelLines("Long.MAX_VALUE", String::length, 5).isEmpty());
    }

    @Test
    void shiftChangesActualTooltipRowsAndRestoresDefaultRowsOnRelease() {
        String full = "1.23456789123456789E100";
        var amount = new AE2ExactAmountClientCache.ExactAmount(full, "≈1.23E100", "123456789 x 2^987654321");
        List<Component> ordinary = new ArrayList<>();
        AE2ExactAmountTooltip.appendExactAmount(ordinary, amount, false);

        assertEquals("1.234567E100", argument(ordinary.getFirst()));
        assertTrue(hasKey(ordinary, "gui.dysoncubeproject.ae2.approximate_amount"));
        assertTrue(hasKey(ordinary, "gui.dysoncubeproject.ae2.hold_shift"));
        assertFalse(hasKey(ordinary, "gui.dysoncubeproject.tooltip.flux_storage_value"));
        assertTrue(argument(ordinary.get(1)).contains("1.234567 x 10^100"));

        List<Component> expanded = new ArrayList<>();
        AE2ExactAmountTooltip.appendExactAmount(expanded, amount, true);

        assertEquals(full, argument(expanded.getFirst()));
        assertTrue(hasKey(expanded, "gui.dysoncubeproject.ae2.exact_amount"));
        assertTrue(hasKey(expanded, "gui.dysoncubeproject.tooltip.flux_storage_value"));
        assertFalse(hasKey(expanded, "gui.dysoncubeproject.ae2.hold_shift"));
        assertEquals(amount.storage(), argument(expanded.getLast()));
        assertTrue(argument(expanded.get(1)).contains("1.23456789123456789 x 10^100"));

        List<Component> released = new ArrayList<>();
        AE2ExactAmountTooltip.appendExactAmount(released, amount, false);
        assertEquals(ordinary, released);
        assertEquals(full, amount.exact());
    }

    @Test
    void shiftPreservesNegativeZeroAndFluidUnitValuesInTooltipRows() {
        for (String value : List.of("0", "-1.23456789123456789", "1.23456789123456789E97 B")) {
            var amount = new AE2ExactAmountClientCache.ExactAmount(value, "unused", "");
            List<Component> expanded = new ArrayList<>();
            AE2ExactAmountTooltip.appendExactAmount(expanded, amount, true);
            assertEquals(value, argument(expanded.getFirst()));
            assertFalse(hasKey(expanded, "gui.dysoncubeproject.ae2.hold_shift"));
        }
    }

    @Test
    void unbrokenExpandedDigitsWrapToScreenWidthWithoutLosingCharactersOrColor() {
        String value = "-1.23456789123456789E" + "12345678901234567890".repeat(5);
        var source = Component.literal("精确数值：" + value).withStyle(net.minecraft.ChatFormatting.AQUA);
        var splitter = new StringSplitter((codePoint, style) -> codePoint > 127 ? 2.0F : 1.0F);
        List<Component> wrapped = AE2ExactAmountTooltip.wrapLines(List.of(source), splitter, 49);

        assertTrue(wrapped.size() > 3);
        assertEquals(source.getString(), wrapped.stream().map(Component::getString).reduce("", String::concat));
        assertTrue(wrapped.stream().allMatch(line -> splitter.stringWidth(line) <= 25.0F));
        for (Component line : wrapped) {
            line.visit((style, text) -> {
                assertEquals(source.getStyle().getColor(), style.getColor());
                return java.util.Optional.empty();
            }, net.minecraft.network.chat.Style.EMPTY);
        }
    }

    private static String argument(Component component) {
        return ((TranslatableContents) component.getContents()).getArgs()[0].toString();
    }

    private static boolean hasKey(List<Component> tooltip, String key) {
        return tooltip.stream().anyMatch(component -> component.getContents() instanceof TranslatableContents contents
                && contents.getKey().equals(key));
    }
}
