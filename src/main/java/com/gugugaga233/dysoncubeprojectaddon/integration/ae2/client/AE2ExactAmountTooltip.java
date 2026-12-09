package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2ExactAmountDisplay;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

public final class AE2ExactAmountTooltip {
    private AE2ExactAmountTooltip() {
    }

    public static void appendExactAmount(List<Component> tooltip, AE2ExactAmountClientCache.ExactAmount amount) {
        appendExactAmount(tooltip, amount, Screen.hasShiftDown());
    }

    public static void appendExactAmount(List<Component> tooltip,
                                         AE2ExactAmountClientCache.ExactAmount amount, boolean expanded) {
        if (amount == null) return;
        tooltip.add(amountLine(amount, expanded));
        appendDetails(tooltip, amount, expanded);
    }

    public static Component amountLine(AE2ExactAmountClientCache.ExactAmount amount, boolean expanded) {
        String display = display(amount, expanded);
        String key = AE2ExactAmountDisplay.isApproximate(display)
                ? "gui.dysoncubeproject.ae2.approximate_amount" : "gui.dysoncubeproject.ae2.exact_amount";
        return Component.translatable(key, AE2ExactAmountDisplay.withoutApproximatePrefix(display))
                .withStyle(ChatFormatting.AQUA);
    }

    public static List<Component> prepareTooltip(List<Component> tooltip,
                                                 AE2ExactAmountClientCache.ExactAmount amount,
                                                 boolean expanded, Font font, int screenWidth) {
        if (amount == null) return tooltip;
        List<Component> result = new ArrayList<>(tooltip);
        appendDetails(result, amount, expanded);
        return wrapLines(result, font, screenWidth);
    }

    public static List<Component> wrapLines(List<Component> tooltip, Font font, int screenWidth) {
        return wrapLines(tooltip, font.getSplitter(), screenWidth);
    }

    static List<Component> wrapLines(List<Component> tooltip, StringSplitter splitter, int screenWidth) {
        int maxWidth = Math.max(1, screenWidth - 24);
        List<Component> result = new ArrayList<>();
        for (Component component : tooltip) {
            if (component.getString().isEmpty()) {
                result.add(component);
                continue;
            }
            for (var line : splitter.splitLines(component, maxWidth, Style.EMPTY)) {
                MutableComponent wrapped = Component.empty();
                line.visit((style, text) -> {
                    wrapped.append(Component.literal(text).setStyle(style));
                    return Optional.empty();
                }, Style.EMPTY);
                result.add(wrapped);
            }
        }
        return List.copyOf(result);
    }

    private static void appendDetails(List<Component> tooltip,
                                       AE2ExactAmountClientCache.ExactAmount amount, boolean expanded) {
        String selected = AE2ExactAmountDisplay.withoutApproximatePrefix(display(amount, expanded));
        String explanation = NumberUtils.getScientificNotationExplanation(selected);
        if (explanation != null) {
            tooltip.add(Component.translatable("gui.dysoncubeproject.ae2.scientific_explanation", explanation)
                    .withStyle(ChatFormatting.GRAY));
        }
        boolean hasStorage = amount.storage() != null && !amount.storage().isBlank();
        if (expanded && hasStorage) {
            tooltip.add(Component.translatable("gui.dysoncubeproject.tooltip.flux_storage_value", amount.storage())
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else if (!expanded && (hasStorage || !display(amount, true).equals(display(amount, false)))) {
            tooltip.add(Component.translatable("gui.dysoncubeproject.ae2.hold_shift")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static String display(AE2ExactAmountClientCache.ExactAmount amount, boolean expanded) {
        String value = amount.exact() == null || amount.exact().isBlank() ? amount.compact() : amount.exact();
        return expanded ? AE2ExactAmountDisplay.formatExpanded(value) : AE2ExactAmountDisplay.formatDefault(value);
    }
}
