package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ModularUI;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.UIElement;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Button;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Label;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** LDLib2 settings screen for the optional AE2 and VMP integrations. */
public final class DCPSettingsLDLib2Screen extends DCPModularUIScreen {
    @Nullable
    private final Screen parent;

    public DCPSettingsLDLib2Screen(@Nullable Screen parent) {
        this(parent, createUi(parent));
    }

    private DCPSettingsLDLib2Screen(@Nullable Screen parent, ModularUI ui) {
        super(ui, Component.translatable("gui.dysoncubeproject.settings.title"), DCPUiTheme.CYAN);
        this.parent = parent;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    private static ModularUI createUi(@Nullable Screen parent) {
        UIElement canvas = new UIElement();
        canvas.layout(layout -> layout.width(560).height(280)
                .paddingAll(8).flexDirection(FlexDirection.COLUMN));
        canvas.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(DCPUiTheme.SURFACE, DCPUiTheme.CYAN)));

        Label title = DCPUiComponents.label(
                Component.translatable("gui.dysoncubeproject.settings.title"),
                DCPUiTheme.TEXT, 12);
        title.layout(layout -> layout.widthPercent(100).height(22));
        Label subtitle = DCPUiComponents.wrappedLabel(
                Component.translatable("gui.dysoncubeproject.settings.subtitle"),
                DCPUiTheme.TEXT_MUTED, 8);
        subtitle.layout(layout -> layout.widthPercent(100).height(26));
        canvas.addChildren(title, subtitle);

        Button aeNetwork = DCPUiComponents.button(aeNetworkLabel(), DCPUiTheme.CYAN, () -> {
        });
        aeNetwork.layout(layout -> layout.width(240).height(24));
        aeNetwork.setOnClick(event -> {
            DCPConfig.AE_NETWORK_ENABLED.set(!DCPConfig.AE_NETWORK_ENABLED.get());
            DCPConfig.AE_NETWORK_ENABLED.save();
            aeNetwork.setText(aeNetworkLabel());
        });
        canvas.addChild(settingRow(
                "gui.dysoncubeproject.settings.ae_network.title",
                "gui.dysoncubeproject.settings.ae_network.description",
                "gui.dysoncubeproject.settings.detected",
                DCPUiTheme.CYAN, aeNetwork, ModList.get().isLoaded("ae2")));

        Button vmpLogging = DCPUiComponents.button(vmpLoggingLabel(), DCPUiTheme.PURPLE, () -> {
        });
        vmpLogging.layout(layout -> layout.width(240).height(24));
        vmpLogging.setOnClick(event -> {
            DCPConfig.VMP_PERFORMANCE_LOGGING.set(!DCPConfig.VMP_PERFORMANCE_LOGGING.get());
            DCPConfig.VMP_PERFORMANCE_LOGGING.save();
            vmpLogging.setText(vmpLoggingLabel());
        });
        canvas.addChild(settingRow(
                "gui.dysoncubeproject.settings.vmp_logging.title",
                "gui.dysoncubeproject.settings.vmp_logging.description",
                "gui.dysoncubeproject.settings.detected",
                DCPUiTheme.PURPLE, vmpLogging, ModList.get().isLoaded("vmp")));

        UIElement footer = new UIElement();
        footer.layout(layout -> layout.widthPercent(100).flexGrow(1)
                .flexDirection(FlexDirection.ROW));
        Button done = DCPUiComponents.button(
                Component.translatable("gui.dysoncubeproject.settings.done"),
                DCPUiTheme.CYAN,
                () -> Minecraft.getInstance().setScreen(parent));
        done.layout(layout -> layout.width(120).height(22));
        footer.addChild(done);
        canvas.addChild(footer);
        return DCPModularUIScreen.responsiveUi(canvas, 560, 280);
    }

    private static UIElement settingRow(String titleKey, String descriptionKey,
                                        String detectedKey, int accent, Button button,
                                        boolean detected) {
        UIElement row = DCPUiComponents.card(accent);
        row.layout(layout -> layout.widthPercent(100).height(72)
                .paddingAll(7).flexDirection(FlexDirection.ROW));
        UIElement text = new UIElement();
        text.layout(layout -> layout.flexGrow(1).heightPercent(100)
                .flexDirection(FlexDirection.COLUMN));
        Label title = DCPUiComponents.label(Component.translatable(titleKey), DCPUiTheme.TEXT, 9);
        title.layout(layout -> layout.widthPercent(100).height(15));
        Label description = DCPUiComponents.wrappedLabel(
                Component.translatable(descriptionKey), DCPUiTheme.TEXT_MUTED, 7);
        description.layout(layout -> layout.widthPercent(100).flexGrow(1));
        text.addChildren(title, description);
        Label detectedLabel = DCPUiComponents.label(
                Component.translatable(detectedKey,
                        Component.translatable(detected ? "options.on" : "options.off")),
                DCPUiTheme.TEXT_MUTED, 7);
        detectedLabel.layout(layout -> layout.width(80).height(18));
        button.layout(layout -> layout.marginLeft(6));
        row.addChildren(text, detectedLabel, button);
        return row;
    }

    private static Component aeNetworkLabel() {
        return Component.translatable("gui.dysoncubeproject.settings.ae_network.button",
                enabled(DCPConfig.AE_NETWORK_ENABLED.get()));
    }

    private static Component vmpLoggingLabel() {
        return Component.translatable("gui.dysoncubeproject.settings.vmp_logging.button",
                enabled(DCPConfig.VMP_PERFORMANCE_LOGGING.get()));
    }

    private static Component enabled(boolean value) {
        return Component.translatable(value ? "options.on" : "options.off");
    }
}
