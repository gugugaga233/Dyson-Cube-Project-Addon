package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.RectTexture;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.UIElement;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Horizontal;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.TextWrap;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Vertical;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Button;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Label;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.FlexDirection;
import net.minecraft.network.chat.Component;

/** Shared LDLib2 UI components used by the optional client screens. */
public final class DCPUiComponents {
    private DCPUiComponents() {
    }

    public static UIElement panel(int accent) {
        UIElement panel = new UIElement();
        panel.style(style -> style.backgroundTexture(
                borderedTexture(DCPUiTheme.SURFACE, accent)));
        return panel;
    }

    public static UIElement card(int accent) {
        UIElement card = new UIElement();
        card.layout(layout -> layout.paddingAll(8).flexDirection(FlexDirection.COLUMN));
        card.style(style -> style.backgroundTexture(
                borderedTexture(DCPUiTheme.SURFACE_RAISED, accent)));
        return card;
    }

    static RectTexture borderedTexture(int fill, int border) {
        return RectTexture.of(fill).setStroke(1).setBorderColor(border);
    }

    public static Label label(Component text, int color, float fontSize) {
        Label label = new Label();
        label.setText(text);
        label.textStyle(style -> style.textColor(color)
                .fontSize(DCPUiScale.pixelAlignedFontSize(fontSize))
                .textWrap(TextWrap.WRAP)
                .adaptiveHeight(true)
                .textAlignVertical(Vertical.CENTER));
        return label;
    }

    public static Label wrappedLabel(Component text, int color, float fontSize) {
        Label label = label(text, color, fontSize);
        label.textStyle(style -> style.textWrap(TextWrap.WRAP)
                .lineSpacing(2));
        return label;
    }

    public static Button button(Component text, int accent, Runnable action) {
        Button button = new Button();
        button.setText(text);
        button.layout(layout -> layout.height(22).paddingHorizontal(4));
        button.textStyle(style -> style.textColor(DCPUiTheme.TEXT)
                .fontSize(DCPUiScale.pixelAlignedFontSize(9))
                .textWrap(TextWrap.WRAP)
                .textAlignHorizontal(Horizontal.CENTER)
                .textAlignVertical(Vertical.CENTER));
        setButtonTextures(button, accent, false);
        button.setOnClick(event -> action.run());
        return button;
    }

    public static void setNavigationState(Button button, int accent, boolean selected) {
        button.setActive(!selected);
        button.textStyle(style -> style.textColor(selected
                ? DCPUiTheme.TEXT : DCPUiTheme.TEXT_MUTED));
        setButtonTextures(button, accent, selected);
    }

    private static void setButtonTextures(Button button, int accent, boolean selected) {
        int baseColor = selected ? DCPUiTheme.SURFACE_SELECTED : DCPUiTheme.SURFACE_RAISED;
        int baseBorder = selected ? accent : DCPUiTheme.BORDER;
        button.buttonStyle(style -> style
                .baseTexture(borderedTexture(baseColor, baseBorder))
                .hoverTexture(borderedTexture(DCPUiTheme.SURFACE_SELECTED, accent))
                .pressedTexture(borderedTexture(DCPUiTheme.SURFACE_SELECTED,
                        DCPUiTheme.PURPLE)));
    }
}
