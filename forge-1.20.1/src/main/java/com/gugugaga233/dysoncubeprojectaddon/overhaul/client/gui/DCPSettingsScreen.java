package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

public final class DCPSettingsScreen extends Screen {
    private static final int GUI_WIDTH = 560;
    private static final int GUI_HEIGHT = 280;
    private static final int SETTING_CONTROL_X = 384;
    private static final int SETTING_CONTROL_WIDTH = 144;
    private static final int SETTING_TEXT_WIDTH = 340;
    @Nullable
    private final Screen parent;
    private Button aeNetworkButton;
    private Button vmpLoggingButton;
    private Button doneButton;
    private float uiScale = 1.0F;
    private int panelLeft;
    private int panelTop;
    private int viewportWidth;
    private int viewportHeight;

    public DCPSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.dysoncubeproject.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        updateLayout();
        aeNetworkButton = addRenderableWidget(DCPButton.create(scaledX(SETTING_CONTROL_X), scaledY(98),
                scaledSize(SETTING_CONTROL_WIDTH), scaledSize(22),
                aeNetworkLabel(), button -> {
            DCPConfig.AE_NETWORK_ENABLED.set(!DCPConfig.AE_NETWORK_ENABLED.get());
            DCPConfig.AE_NETWORK_ENABLED.save();
            updateLabels();
        }));
        vmpLoggingButton = addRenderableWidget(DCPButton.create(scaledX(SETTING_CONTROL_X), scaledY(178),
                scaledSize(SETTING_CONTROL_WIDTH), scaledSize(22),
                vmpLoggingLabel(), button -> {
            DCPConfig.VMP_PERFORMANCE_LOGGING.set(!DCPConfig.VMP_PERFORMANCE_LOGGING.get());
            DCPConfig.VMP_PERFORMANCE_LOGGING.save();
            updateLabels();
        }, DCPUiTheme.PURPLE));
        doneButton = addRenderableWidget(DCPButton.create(scaledX(GUI_WIDTH - 148), scaledY(GUI_HEIGHT - 34),
                scaledSize(120), scaledSize(22),
                Component.translatable("gui.dysoncubeproject.settings.done"), button -> onClose()));
    }

    private void updateLayout() {
        int nextViewportWidth = DCPUiScale.guiScaledWidth(width);
        int nextViewportHeight = DCPUiScale.guiScaledHeight(height);
        float widthScale = Math.max(0.1F, (nextViewportWidth - 12.0F) / GUI_WIDTH);
        float heightScale = Math.max(0.1F, (nextViewportHeight - 12.0F) / GUI_HEIGHT);
        float nextUiScale = DCPUiScale.responsiveScale(Math.min(widthScale, heightScale));
        if (!Float.isFinite(nextUiScale) || nextUiScale <= 0.0F) nextUiScale = 0.1F;
        int nextPanelLeft = (nextViewportWidth - Math.round(GUI_WIDTH * nextUiScale)) / 2;
        int nextPanelTop = (nextViewportHeight - Math.round(GUI_HEIGHT * nextUiScale)) / 2;
        boolean changed = viewportWidth != nextViewportWidth || viewportHeight != nextViewportHeight
                || Math.abs(uiScale - nextUiScale) > 1.0E-4F
                || panelLeft != nextPanelLeft || panelTop != nextPanelTop;
        viewportWidth = nextViewportWidth;
        viewportHeight = nextViewportHeight;
        uiScale = nextUiScale;
        panelLeft = nextPanelLeft;
        panelTop = nextPanelTop;
        if (changed) updateWidgetLayout();
    }

    private int scaledX(int value) {
        return panelLeft + Math.round(value * uiScale);
    }

    private int scaledY(int value) {
        return panelTop + Math.round(value * uiScale);
    }

    private int scaledSize(int value) {
        return Math.max(1, Math.round(value * uiScale));
    }

    private void updateWidgetLayout() {
        setBounds(aeNetworkButton, SETTING_CONTROL_X, 98, SETTING_CONTROL_WIDTH, 22);
        setBounds(vmpLoggingButton, SETTING_CONTROL_X, 178, SETTING_CONTROL_WIDTH, 22);
        setBounds(doneButton, GUI_WIDTH - 148, GUI_HEIGHT - 34, 120, 22);
    }

    private void setBounds(@Nullable Button button, int x, int y,
                           int buttonWidth, int buttonHeight) {
        if (button == null) return;
        button.setPosition(scaledX(x), scaledY(y));
        button.setWidth(scaledSize(buttonWidth));
        button.setHeight(scaledSize(buttonHeight));
    }

    private void updateLabels() {
        if (aeNetworkButton != null) aeNetworkButton.setMessage(aeNetworkLabel());
        if (vmpLoggingButton != null) vmpLoggingButton.setMessage(vmpLoggingLabel());
    }

    private Component aeNetworkLabel() {
        return Component.translatable("gui.dysoncubeproject.settings.ae_network.button",
                enabled(DCPConfig.AE_NETWORK_ENABLED.get()));
    }

    private Component vmpLoggingLabel() {
        return Component.translatable("gui.dysoncubeproject.settings.vmp_logging.button",
                enabled(DCPConfig.VMP_PERFORMANCE_LOGGING.get()));
    }

    private Component enabled(boolean value) {
        return Component.translatable(value ? "options.on" : "options.off");
    }

    @Override
    protected void repositionElements() {
        updateLayout();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, viewportWidth, viewportHeight);
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(panelLeft, panelTop, 0.0F);
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        DCPUiTheme.drawPanel(graphics, 0, 0, GUI_WIDTH, GUI_HEIGHT, DCPUiTheme.CYAN);
        DCPUiTheme.drawCrispString(graphics, font, title, 24, 18, DCPUiTheme.TEXT, false);
        DCPUiTheme.drawCrispString(graphics, font,
                Component.translatable("gui.dysoncubeproject.settings.subtitle"),
                24, 38, DCPUiTheme.TEXT_MUTED, false);

        drawSettingCard(graphics, 18, 62, DCPUiTheme.CYAN,
                Component.translatable("gui.dysoncubeproject.settings.ae_network.title"),
                Component.translatable("gui.dysoncubeproject.settings.ae_network.description"),
                Component.translatable("gui.dysoncubeproject.settings.detected",
                        enabled(ModList.get().isLoaded("ae2"))));
        drawSettingCard(graphics, 18, 142, DCPUiTheme.PURPLE,
                Component.translatable("gui.dysoncubeproject.settings.vmp_logging.title"),
                Component.translatable("gui.dysoncubeproject.settings.vmp_logging.description"),
                Component.translatable("gui.dysoncubeproject.settings.detected",
                        enabled(ModList.get().isLoaded("vmp"))));
        graphics.pose().popPose();
        graphics.flush();
        for (Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    private void drawSettingCard(GuiGraphics graphics, int x, int y, int accent, Component heading,
                                 Component description, Component detected) {
        DCPUiTheme.drawCard(graphics, x, y, GUI_WIDTH - 36, 66, accent);
        DCPUiTheme.drawCrispString(graphics, font, heading, x + 12, y + 9,
                DCPUiTheme.TEXT, false);
        DCPUiTheme.drawCrispWordWrap(graphics, font, description, x + 12, y + 24,
                SETTING_TEXT_WIDTH, DCPUiTheme.TEXT_MUTED);
        DCPUiTheme.drawCrispString(graphics, font, detected, x + 390, y + 12,
                DCPUiTheme.TEXT_MUTED, false);
    }

    @Override
    public void onClose() {
        if (parent != null) {
            minecraft.setScreen(parent);
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
