package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

public final class AE2ExactAmountOverlay {
    private AE2ExactAmountOverlay() {
    }

    public static void render(GuiGraphics graphics, Font font, float slotX, float slotY,
                              String text, boolean largeFont) {
        List<String> lines = labelLines(text, font::width, 32);
        if (lines.isEmpty() || lines.size() > 3) return;

        float baseline = slotY + 16.0F;
        for (int index = lines.size() - 1; index >= 0; index--) {
            String line = lines.get(index);
            float scale = labelScale(font.width(line), largeFont);
            if (lines.size() == 3) scale = Math.min(scale, 0.666F);

            graphics.pose().pushPose();
            graphics.pose().translate(slotX + 17.0F, baseline, 200.0F);
            graphics.pose().scale(scale, scale, 1.0F);
            graphics.drawString(font, line, -font.width(line), -font.lineHeight, 0xFFFFFF, true);
            graphics.pose().popPose();
            baseline -= font.lineHeight * scale;
        }
    }

    static float labelScale(int width, boolean largeFont) {
        return Math.min(largeFont ? 0.85F : 0.666F, 17.0F / Math.max(1, width));
    }

    static List<String> labelLines(String text, ToIntFunction<String> width, int maxWidth) {
        if (text == null || text.isBlank() || maxWidth <= 0
                || text.contains("...") || text.contains("…")
                || text.equals("Long.MAX_VALUE") || text.equalsIgnoreCase("infinity")
                || text.equalsIgnoreCase("nan") || text.endsWith("P") || text.endsWith("E")) {
            return List.of();
        }

        int exponentMarker = text.indexOf('E');
        if (exponentMarker > 0 && exponentMarker == text.length() - 1) return List.of();

        List<String> lines = new ArrayList<>();
        if (exponentMarker > 0) {
            appendWrapped(lines, text.substring(0, exponentMarker), width, maxWidth);
            appendWrapped(lines, text.substring(exponentMarker), width, maxWidth);
        } else {
            appendWrapped(lines, text, width, maxWidth);
        }
        return String.join("", lines).equals(text) ? List.copyOf(lines) : List.of();
    }

    private static void appendWrapped(List<String> lines, String text,
                                      ToIntFunction<String> width, int maxWidth) {
        StringBuilder line = new StringBuilder();
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            String candidate = line.toString() + character;
            if (!line.isEmpty() && width.applyAsInt(candidate) > maxWidth) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(character);
        }
        if (!line.isEmpty()) lines.add(line.toString());
    }
}
