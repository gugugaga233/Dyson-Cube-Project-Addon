package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import java.lang.reflect.Field;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.joml.Vector3f;

public final class DCPUiTheme {
    public static final int BACKDROP = 0xD9080D13;
    public static final int SURFACE = 0xFF121820;
    public static final int SURFACE_RAISED = 0xFF1A2630;
    public static final int SURFACE_SELECTED = 0xFF263B4A;
    public static final int BORDER = 0xFF344B5A;
    public static final int BORDER_ACTIVE = 0xFF52B9D7;
    public static final int TEXT = 0xFFE8F0F3;
    public static final int TEXT_MUTED = 0xFF9AAAB4;
    public static final int CYAN = 0xFF64D5E8;
    public static final int BLUE = 0xFF84A7FF;
    public static final int GREEN = 0xFF8FDC9A;
    public static final int GOLD = 0xFFFFC96B;
    public static final int PURPLE = 0xFFB6A2FF;

    private DCPUiTheme() {
    }

    public static Boolean disableModernUiSdf() {
        if (!ModList.get().isLoaded("modernui")) return null;
        try {
            Field field = modernUiSdfField();
            if (field == null || field.getType() != boolean.class) return null;
            boolean previous = field.getBoolean(null);
            field.setBoolean(null, false);
            return previous;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    public static void restoreModernUiSdf(Boolean previous) {
        if (previous == null || !ModList.get().isLoaded("modernui")) return;
        try {
            Field field = modernUiSdfField();
            if (field != null && field.getType() == boolean.class) {
                field.setBoolean(null, previous);
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
        }
    }

    private static Field modernUiSdfField() throws ReflectiveOperationException {
        Class<?> renderer = Class.forName("icyllis.modernui.mc.text.ModernTextRenderer");
        try {
            return renderer.getField("sAllowSDFTextIn2D");
        } catch (NoSuchFieldException exception) {
            Field field = renderer.getDeclaredField("sAllowSDFTextIn2D");
            field.setAccessible(true);
            return field;
        }
    }

    public static void drawBackdrop(GuiGraphics graphics, int width, int height) {
        graphics.fill(0, 0, width, height, BACKDROP);
        graphics.fill(0, height / 2, width, height, 0xC60B1118);
    }

    public static void drawPanel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 3, y + 3, x + width + 3, y + height + 3, 0xA0000000);
        graphics.fill(x, y, x + width, y + height, SURFACE);
        graphics.renderOutline(x, y, width, height, BORDER);
    }

    public static void drawPanel(GuiGraphics graphics, int x, int y, int width, int height,
                                 int accent) {
        drawPanel(graphics, x, y, width, height);
        graphics.renderOutline(x, y, width, height, accent);
    }

    public static void drawCard(GuiGraphics graphics, int x, int y, int width, int height,
                                int accent) {
        graphics.fill(x, y, x + width, y + height, SURFACE_RAISED);
        graphics.renderOutline(x, y, width, height, accent);
        graphics.fill(x, y, x + 3, y + height, accent);
    }

    public static void drawSidebarItem(GuiGraphics graphics, int x, int y, int width, int height,
                                       boolean selected, int accent) {
        graphics.fill(x, y, x + width, y + height,
                selected ? SURFACE_SELECTED : SURFACE_RAISED);
        if (selected) graphics.fill(x, y, x + 3, y + height, accent);
        graphics.renderOutline(x, y, width, height, selected ? accent : BORDER);
    }

    public static void drawProgressBar(GuiGraphics graphics, int x, int y, int width, int height,
                                       double progress, int accent) {
        graphics.fill(x, y, x + width, y + height, 0xFF0B1117);
        graphics.renderOutline(x, y, width, height, BORDER);
        int filled = (int) Math.round(width * Math.max(0.0D, Math.min(1.0D, progress)));
        if (filled > 0) graphics.fill(x + 1, y + 1, x + Math.max(1, filled - 1), y + height - 1, accent);
    }

    public static void drawFitted(GuiGraphics graphics, Font font, Component text,
                                  int x, int y, int width, int color) {
        float poseScale = poseScale(graphics);
        float crispScale = crispTextScale(poseScale);
        int textWidth = font.width(text);
        int availableTextWidth = Math.max(1, Math.round(width * poseScale / crispScale));
        if (textWidth <= availableTextWidth) {
            drawAtScale(graphics, font, text, x, y, color, false, crispScale, poseScale);
            return;
        }
        int ellipsisWidth = font.width("…");
        int availableWidth = Math.max(1, availableTextWidth - ellipsisWidth);
        FormattedText fitted = font.substrByWidth(text, availableWidth);
        if (font.width(fitted) < textWidth) {
            fitted = FormattedText.composite(fitted, FormattedText.of("…"));
        }
        drawAtScaleFormatted(graphics, font, Language.getInstance().getVisualOrder(fitted),
                x, y, color, false, crispScale, poseScale);
    }

    public static void drawRightFitted(GuiGraphics graphics, Font font, Component text,
                                       int right, int y, int width, int color, boolean shadow) {
        float poseScale = poseScale(graphics);
        float crispScale = crispTextScale(poseScale);
        int textWidth = font.width(text);
        int availableTextWidth = Math.max(1, Math.round(width * poseScale / crispScale));
        FormattedText fitted = text;
        if (textWidth > availableTextWidth) {
            int ellipsisWidth = font.width("…");
            int availableWidth = Math.max(1, availableTextWidth - ellipsisWidth);
            fitted = font.substrByWidth(text, availableWidth);
            if (font.width(fitted) < textWidth) {
                fitted = FormattedText.composite(fitted, FormattedText.of("…"));
            }
        }
        int fittedWidth = font.width(fitted);
        float fittedRight = right - fittedWidth * crispScale / poseScale;
        drawAtScaleFormatted(graphics, font, Language.getInstance().getVisualOrder(fitted),
                fittedRight, y, color, shadow, crispScale, poseScale);
    }

    public static void drawCrispString(GuiGraphics graphics, Font font, Component text,
                                      int x, int y, int color, boolean shadow) {
        float poseScale = poseScale(graphics);
        drawAtScale(graphics, font, text, x, y, color, shadow,
                crispTextScale(poseScale), poseScale);
    }

    public static void drawCrispString(GuiGraphics graphics, Font font, FormattedCharSequence text,
                                       int x, int y, int color, boolean shadow) {
        float poseScale = poseScale(graphics);
        drawAtScaleFormatted(graphics, font, text, x, y, color, shadow,
                crispTextScale(poseScale), poseScale);
    }

    public static void drawClippedString(GuiGraphics graphics, Font font, Component text,
                                         int x, int y, int width, int height, int color) {
        enableScissor(graphics, x, y, width, height);
        try {
            graphics.drawString(font, text, x, y, color, false);
        } finally {
            graphics.disableScissor();
        }
    }

    static void enableScissor(GuiGraphics graphics, int x, int y, int width, int height) {
        var pose = graphics.pose().last().pose();
        Vector3f first = pose.transformPosition(new Vector3f(x, y, 0));
        Vector3f last = pose.transformPosition(new Vector3f(
                x + Math.max(1, width), y + Math.max(1, height), 0));
        graphics.enableScissor((int) Math.floor(Math.min(first.x(), last.x())),
                (int) Math.floor(Math.min(first.y(), last.y())),
                (int) Math.ceil(Math.max(first.x(), last.x())),
                (int) Math.ceil(Math.max(first.y(), last.y())));
    }

    public static ItemStack resolveItemStack(ResourceLocation id) {
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
        return stack.isEmpty() ? ItemStack.EMPTY : stack;
    }

    public static boolean drawItemIcon(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        if (stack == null || stack.isEmpty()) return false;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 100.0F);
        graphics.renderItem(stack, x, y);
        graphics.renderItemDecorations(font, stack, x, y);
        graphics.pose().popPose();
        return true;
    }

    public static void drawCrispWordWrap(GuiGraphics graphics, Font font, Component text,
                                         int x, int y, int width, int color) {
        float poseScale = poseScale(graphics);
        float crispScale = crispTextScale(poseScale);
        int availableTextWidth = Math.max(1, Math.round(width * poseScale / crispScale));
        int currentY = y;
        for (var line : font.split(text, availableTextWidth)) {
            drawAtScaleFormatted(graphics, font, line, x, currentY, color, false,
                    crispScale, poseScale);
            currentY += Math.max(1, Math.round(font.lineHeight / Math.max(0.1F, poseScale)));
        }
    }

    private static float poseScale(GuiGraphics graphics) {
        float scale = graphics.pose().last().pose().m00();
        return Float.isFinite(scale) && scale > 0.0F ? scale : 1.0F;
    }

    private static float crispTextScale(float poseScale) {
        float alignedScale = DCPUiScale.pixelAlignedScale(1.0F);
        return alignedScale > 0.0F ? alignedScale : 1.0F;
    }

    private static void drawAtScale(GuiGraphics graphics, Font font, Component text,
                                    float x, float y, int color, boolean shadow,
                                    float textScale, float poseScale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(textScale / poseScale, textScale / poseScale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, shadow);
        graphics.pose().popPose();
    }

    private static void drawAtScaleFormatted(GuiGraphics graphics, Font font, FormattedCharSequence text,
                                    float x, float y, int color, boolean shadow,
                                    float textScale, float poseScale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(textScale / poseScale, textScale / poseScale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, shadow);
        graphics.pose().popPose();
    }
}
