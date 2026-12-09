package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class DCPButton extends Button {
    private final int accent;

    private DCPButton(int x, int y, int width, int height, Component message,
                      Button.OnPress onPress, int accent) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.accent = accent;
    }

    public static DCPButton create(int x, int y, int width, int height, Component message,
                                   Button.OnPress onPress, int accent) {
        return new DCPButton(x, y, width, height, message, onPress, accent);
    }

    public static DCPButton create(int x, int y, int width, int height, Component message,
                                   Button.OnPress onPress) {
        return create(x, y, width, height, message, onPress, DCPUiTheme.CYAN);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean highlighted = active && isHoveredOrFocused();
        int surface = !active ? 0xFF202A32
                : highlighted ? DCPUiTheme.SURFACE_SELECTED : DCPUiTheme.SURFACE_RAISED;
        int border = active ? (highlighted ? accent : DCPUiTheme.BORDER) : DCPUiTheme.BORDER;
        graphics.fill(getX(), getY(), (getX() + getWidth()), (getY() + getHeight()), surface);
        graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), border);
        if (highlighted) graphics.fill(getX(), getY(), getX() + 3, (getY() + getHeight()), accent);

        Font font = Minecraft.getInstance().font;
        int textWidth = font.width(getMessage());
        int maximumTextWidth = Math.max(1, getWidth() - 12);
        int textColor = active ? DCPUiTheme.TEXT : DCPUiTheme.TEXT_MUTED;
        if (textWidth <= maximumTextWidth && font.lineHeight <= getHeight()) {
            graphics.drawString(font, getMessage(), getX() + (getWidth() - textWidth) / 2,
                    getY() + (getHeight() - font.lineHeight) / 2, textColor, false);
       } else {
           DCPUiTheme.drawFitted(graphics, font, getMessage(), getX() + 6,
                   getY() + Math.max(0, (getHeight() - font.lineHeight) / 2),
                   maximumTextWidth, textColor);
       }
    }
}
