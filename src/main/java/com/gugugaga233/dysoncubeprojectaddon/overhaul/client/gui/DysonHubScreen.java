package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.client.DCPUiBridge;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundOpenCosmicHeartRewardPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.StarData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render.StarTextureManager;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.ClientDysonSphere;
import com.hrznstudio.titanium.network.Message;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public final class DysonHubScreen extends Screen {
    private static final int GUI_WIDTH = 580;
    private static final int GUI_HEIGHT = 350;
    private static final int SIDEBAR_WIDTH = 140;
    private static final int CONTENT_X = 152;
    private static final int CONTENT_WIDTH = 414;

    private StarData starData = StarData.SUN;
    private double totalPower;
    private String totalPowerDisplay = "0";
    private String storedEnergyDisplay = "0";
    private String totalPowerCalculation = "0";
    private String storedEnergyCalculation = "0";
    private String totalWrapped = "0";
    private String totalWrappedDisplay = "0";
    private String hierarchyLevel = "SINGLE_STAR";
    private String hierarchyBatchDisplay = "100";
    private String hierarchyNextThresholdDisplay = "5000";
    private boolean hierarchyBatchCapped;
    private boolean universeAwakened;
    private String darkMatterResonance = "0";
    private String darkMatterResonanceCalculation = "0";
    private boolean cosmicHeartActive;
    private double cosmicHeartProgress;
    private boolean cosmicHeartComplete;
    private String cosmicHeartBatchDisplay = "0";
    private String queuedCosmicHeartDisplay = "0";
    private String cosmicHeartBeamDisplay = "0 / 0";
    private String cosmicHeartSailDisplay = "0 / 0";
    private float uiScale = 1.0F;
    private int panelLeft;
    private int panelTop;
    private int viewportWidth;
    private int viewportHeight;
    private int activeSection;
    @Nullable
    private Button overviewButton;
    @Nullable
    private Button heartButton;
    @Nullable
    private Button settingsButton;
    @Nullable
    private Button guideButton;
    @Nullable
    private Button unitButton;
    @Nullable
    private Button actionButton;
    @Nullable
    private ResourceLocation starTexture;

    public DysonHubScreen() {
        super(Component.translatable("gui.dysoncubeproject.dyson_hub.title"));
    }

    public void updateData(StarData star, double power, long wrapped, boolean awakened,
                           String powerDisplay, ResourceLocation texture) {
        updateData(star, power, Long.toString(wrapped), "SINGLE_STAR", "100", "5000", false,
                awakened, "0", false, 0, false, "0", "0",
                "0 / 0", "0 / 0", powerDisplay, "0", "0", "0", texture);
    }

    public void updateData(StarData star, double power, String wrapped, String hierarchyLevel,
                           String hierarchyBatchDisplay, String hierarchyNextThresholdDisplay,
                           boolean hierarchyBatchCapped, boolean awakened, String resonance,
                           boolean heartActive, double heartProgress, boolean heartComplete,
                           String heartBatchDisplay, String queuedHeartDisplay, String heartBeamDisplay,
                           String heartSailDisplay, String powerDisplay, String storedEnergyDisplay,
                           String powerCalculation, String storedEnergyCalculation,
                           ResourceLocation texture) {
        this.starData = star != null ? star : StarData.SUN;
        this.totalPower = power;
        this.totalPowerDisplay = NumberUtils.getDisplayAmount(nonBlank(powerDisplay));
        this.storedEnergyDisplay = NumberUtils.getDisplayAmount(nonBlank(storedEnergyDisplay));
        this.totalPowerCalculation = nonBlank(powerCalculation);
        this.storedEnergyCalculation = nonBlank(storedEnergyCalculation);
        this.totalWrapped = nonBlank(wrapped);
        this.totalWrappedDisplay = NumberUtils.getCompactAbsoluteCalculation(this.totalWrapped);
        this.hierarchyLevel = nonBlank(hierarchyLevel, "SINGLE_STAR");
        this.hierarchyBatchDisplay = NumberUtils.getDisplayAmount(
                nonBlank(hierarchyBatchDisplay, "1"));
        this.hierarchyNextThresholdDisplay = NumberUtils.getDisplayAmount(
                nonBlank(hierarchyNextThresholdDisplay));
        this.hierarchyBatchCapped = hierarchyBatchCapped;
        this.universeAwakened = awakened;
        this.darkMatterResonanceCalculation = nonBlank(resonance);
        this.darkMatterResonance = NumberUtils.getCompactAbsoluteCalculation(
                this.darkMatterResonanceCalculation);
        this.cosmicHeartActive = heartActive;
        this.cosmicHeartProgress = Math.max(0.0D, Math.min(100.0D, heartProgress));
        this.cosmicHeartComplete = heartComplete;
        this.cosmicHeartBatchDisplay = NumberUtils.getDisplayAmount(nonBlank(heartBatchDisplay));
        this.queuedCosmicHeartDisplay = NumberUtils.getDisplayAmount(nonBlank(queuedHeartDisplay));
        this.cosmicHeartBeamDisplay = NumberUtils.getDisplayProgressPair(nonBlank(heartBeamDisplay));
        this.cosmicHeartSailDisplay = NumberUtils.getDisplayProgressPair(nonBlank(heartSailDisplay));
        this.starTexture = texture;
        refreshActionButton();
    }

    private static String nonBlank(String value) {
        return nonBlank(value, "0");
    }

    private static String nonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    @Override
    protected void init() {
        updateLayout();
        overviewButton = addRenderableWidget(navButton(
                "gui.dysoncubeproject.nav.overview", 12, 65, 116,
                () -> selectSection(0)));
        heartButton = addRenderableWidget(navButton(
                "gui.dysoncubeproject.nav.cosmic_heart", 12, 91, 116,
                () -> selectSection(1)));
        settingsButton = addRenderableWidget(navButton(
                "gui.dysoncubeproject.nav.settings", 12, 117, 116,
                () -> this.minecraft.setScreen(new DCPSettingsScreen(this))));
        guideButton = addRenderableWidget(navButton(
                "gui.dysoncubeproject.nav.guide", 12, 143, 116,
                DCPUiBridge::openGuide));
        unitButton = addRenderableWidget(DCPButton.create(scaledX(12), scaledY(169), scaledSize(116),
                scaledSize(21), NumberUtils.getDisplayModeLabel(), button -> {
                    NumberUtils.toggleDisplayMode();
                    button.setMessage(NumberUtils.getDisplayModeLabel());
                    refreshFromClientSnapshot();
                }, DCPUiTheme.GOLD));
        refreshNavigation();
        createActionButton();
    }

    private Button navButton(String key, int x, int y, int width, Runnable action) {
        return DCPButton.create(scaledX(x), scaledY(y), scaledSize(width), scaledSize(21),
                Component.translatable(key), button -> action.run(),
                "gui.dysoncubeproject.nav.guide".equals(key) ? DCPUiTheme.PURPLE
                        : "gui.dysoncubeproject.display.units".equals(key)
                        ? DCPUiTheme.GOLD : DCPUiTheme.CYAN);
    }

    public void refreshFromClientSnapshot() {
        ClientboundOpenDysonHubPacket packet = ClientDysonSphere.createHubPacket();
        StarData star = StarData.deserializeFromString(packet.serializedStar);
        updateData(star, packet.totalPower, packet.totalWrappedExact, packet.hierarchyLevel,
                packet.hierarchyBatchDisplay, packet.hierarchyNextThresholdDisplay,
                packet.hierarchyBatchCapped, packet.universeAwakened,
                packet.darkMatterResonanceExact, packet.cosmicHeartActive,
                packet.cosmicHeartProgress, packet.cosmicHeartComplete,
                packet.cosmicHeartBatchDisplay, packet.queuedCosmicHeartDisplay,
                packet.cosmicHeartBeamDisplay, packet.cosmicHeartSailDisplay,
                packet.powerDisplay, packet.storedEnergyDisplay, packet.powerCalculation,
                packet.storedEnergyCalculation, StarTextureManager.getTexture(star));
    }

    private void createActionButton() {
        actionButton = addRenderableWidget(DCPButton.create(scaledX(CONTENT_X + 16),
                scaledY(GUI_HEIGHT - 30), scaledSize(178), scaledSize(22), actionLabel(), button -> {
            if (cosmicHeartComplete) {
                button.active = false;
                DysonCubeProject.NETWORK.sendToServer(
                        (Message) new ServerboundOpenCosmicHeartRewardPacket());
            } else if (cosmicHeartActive) {
                openHeartFeed();
            }
        }, cosmicHeartComplete ? DCPUiTheme.GREEN
                : cosmicHeartActive ? DCPUiTheme.PURPLE : DCPUiTheme.CYAN));
        actionButton.active = cosmicHeartActive || cosmicHeartComplete;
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

    private void updateWidgetLayout() {
        setBounds(overviewButton, 12, 65, 116, 21);
        setBounds(heartButton, 12, 91, 116, 21);
        setBounds(settingsButton, 12, 117, 116, 21);
        setBounds(guideButton, 12, 143, 116, 21);
        setBounds(unitButton, 12, 169, 116, 21);
        setBounds(actionButton, CONTENT_X + 16, GUI_HEIGHT - 30, 178, 22);
    }

    private void setBounds(@Nullable Button button, int x, int y, int buttonWidth, int buttonHeight) {
        if (button == null) return;
        button.setPosition(scaledX(x), scaledY(y));
        button.setSize(scaledSize(buttonWidth), scaledSize(buttonHeight));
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

    private void refreshActionButton() {
        if (actionButton != null) {
            actionButton.setMessage(actionLabel());
            actionButton.active = cosmicHeartActive || cosmicHeartComplete;
        }
    }

    @Override
    protected void repositionElements() {
        updateLayout();
    }

    private Component actionLabel() {
        return Component.translatable(cosmicHeartComplete
                ? "gui.dysoncubeproject.cosmic_heart.settle_btn"
                : cosmicHeartActive
                ? "gui.dysoncubeproject.cosmic_heart.feed_btn"
                : "gui.dysoncubeproject.cosmic_heart.wait_btn");
    }

    private void selectSection(int section) {
        activeSection = Math.max(0, Math.min(1, section));
        refreshNavigation();
    }

    private void refreshNavigation() {
        if (overviewButton != null) overviewButton.active = activeSection != 0;
        if (heartButton != null) heartButton.active = activeSection != 1;
    }

    private void openHeartFeed() {
        CosmicHeartFeedTab screen = new CosmicHeartFeedTab();
        screen.updateData(starData, cosmicHeartProgress, cosmicHeartActive,
                cosmicHeartComplete, cosmicHeartBeamDisplay, cosmicHeartSailDisplay, starTexture);
        minecraft.setScreen(screen);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, viewportWidth, viewportHeight);
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(panelLeft, panelTop, 0.0F);
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        DCPUiTheme.drawPanel(graphics, 0, 0, GUI_WIDTH, GUI_HEIGHT, DCPUiTheme.CYAN);
        graphics.fill(1, 1, SIDEBAR_WIDTH, GUI_HEIGHT - 1, 0xF00D151D);
        graphics.fill(SIDEBAR_WIDTH, 1, SIDEBAR_WIDTH + 1,
                GUI_HEIGHT - 1, DCPUiTheme.BORDER);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.nav.system"),
                18, 18, SIDEBAR_WIDTH - 24, DCPUiTheme.TEXT);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.nav.subtitle"),
                18, 37, SIDEBAR_WIDTH - 24, DCPUiTheme.TEXT_MUTED);
        drawNavigationBackground(graphics, 0, 0);

        int contentLeft = CONTENT_X;
        drawFitted(graphics, title, contentLeft + 16, 18,
                CONTENT_WIDTH - 32, DCPUiTheme.TEXT);
        drawFitted(graphics, Component.translatable(activeSection == 0
                        ? "gui.dysoncubeproject.nav.overview"
                        : "gui.dysoncubeproject.nav.cosmic_heart"),
                contentLeft + 16, 37, CONTENT_WIDTH - 32, DCPUiTheme.TEXT_MUTED);
        if (activeSection == 0) {
            renderOverview(graphics, contentLeft, 0, mouseX, mouseY);
        } else {
            renderHeart(graphics, contentLeft, 0);
        }
        graphics.pose().popPose();
        graphics.flush();
        for (Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
        graphics.flush();
        renderHoverTooltip(graphics, mouseX, mouseY);
        graphics.flush();
    }

    private void drawNavigationBackground(GuiGraphics graphics, int left, int top) {
        int[] ys = {65, 91, 117, 143, 169};
        for (int index = 0; index < ys.length; index++) {
            DCPUiTheme.drawSidebarItem(graphics, left + 12, top + ys[index], 116, 21,
                    index == activeSection || (index == 2 && activeSection > 1),
                    index == 3 ? DCPUiTheme.PURPLE
                            : index == 4 ? DCPUiTheme.GOLD : DCPUiTheme.CYAN);
        }
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.nav.live"),
                left + 18, top + GUI_HEIGHT - 38, SIDEBAR_WIDTH - 24, DCPUiTheme.GREEN);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.nav.live_hint"),
                left + 18, top + GUI_HEIGHT - 21, SIDEBAR_WIDTH - 24, DCPUiTheme.TEXT_MUTED);
    }

    private void renderOverview(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int cardY = top + 58;
        int cardWidth = 198;
        DCPUiTheme.drawCard(graphics, left + 12, cardY, cardWidth, 118, DCPUiTheme.BLUE);
        DCPUiTheme.drawCard(graphics, left + 220, cardY, cardWidth, 118, DCPUiTheme.GOLD);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.card.star"),
                left + 24, cardY + 10, 174, DCPUiTheme.BLUE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.current_star",
                starData.localizedDisplayName()), left + 24, cardY + 28, 174, DCPUiTheme.TEXT);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.star_type",
                starData.type()), left + 24, cardY + 44, 174, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.star_mass",
                String.format("%.2f", starData.massInMSun())), left + 24, cardY + 60,
                174, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.star_temp",
                String.format("%.0f", starData.temperatureK())), left + 24, cardY + 76,
                174, DCPUiTheme.TEXT_MUTED);
        if (starTexture != null) {
            graphics.setColor(0.72F, 0.76F, 0.78F, 1.0F);
            graphics.blit(starTexture, left + 155, cardY + 33, 0, 0, 52, 52, 128, 128);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }

        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.card.energy"),
                left + 232, cardY + 10, 174, DCPUiTheme.GOLD);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.total_power",
                totalPowerDisplay), left + 232, cardY + 30, 174, DCPUiTheme.GOLD);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.energy_buffer",
                storedEnergyDisplay), left + 232, cardY + 46, 174, DCPUiTheme.CYAN);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.universe_power",
                powerOfTen(totalWrappedDisplay)), left + 232, cardY + 62, 174, DCPUiTheme.GREEN);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.dark_matter_resonance",
                "2^(" + darkMatterResonance + ")"), left + 232, cardY + 78, 174, DCPUiTheme.PURPLE);

        int progressY = top + 186;
        DCPUiTheme.drawCard(graphics, left + 12, progressY, CONTENT_WIDTH - 24, 68, DCPUiTheme.GREEN);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.card.progress"),
                left + 24, progressY + 10, CONTENT_WIDTH - 48, DCPUiTheme.GREEN);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.hierarchy_level",
                hierarchyLevelNumber(), Component.translatable("gui.dysoncubeproject.hierarchy."
                        + hierarchyLevel.toLowerCase())), left + 24, progressY + 28, 194, DCPUiTheme.TEXT);
        drawFitted(graphics, Component.translatable(hierarchyBatchCapped
                        ? "gui.dysoncubeproject.hierarchy_batch_capped"
                        : "gui.dysoncubeproject.hierarchy_batch_next",
                hierarchyBatchDisplay, hierarchyNextThresholdDisplay), left + 224, progressY + 28,
                190, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.wrapped_count",
                totalWrappedDisplay), left + 24, progressY + 45, 194, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.universe_awakened_status",
                status(universeAwakened)), left + 224, progressY + 45, 190,
                universeAwakened ? DCPUiTheme.PURPLE : DCPUiTheme.TEXT_MUTED);

        renderHeartSummary(graphics, left, top);
    }

    private void renderHeartSummary(GuiGraphics graphics, int left, int top) {
        int y = top + 258;
        DCPUiTheme.drawCard(graphics, left + 12, y, CONTENT_WIDTH - 24, 52,
                cosmicHeartComplete ? DCPUiTheme.GREEN : DCPUiTheme.PURPLE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart_status_count",
                heartStatus(), cosmicHeartBatchDisplay, queuedCosmicHeartDisplay), left + 24, y + 8,
                CONTENT_WIDTH - 48, cosmicHeartComplete ? DCPUiTheme.GREEN : DCPUiTheme.PURPLE);
        DCPUiTheme.drawProgressBar(graphics, left + 24, y + 27, 222, 8,
                cosmicHeartProgress / 100.0D, DCPUiTheme.PURPLE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart_progress",
                String.format("%.4f", cosmicHeartProgress)), left + 256, y + 25,
                158, DCPUiTheme.TEXT_MUTED);
    }

    private void renderHeart(GuiGraphics graphics, int left, int top) {
        int y = top + 58;
        DCPUiTheme.drawCard(graphics, left + 12, y, CONTENT_WIDTH - 24, 248,
                cosmicHeartComplete ? DCPUiTheme.GREEN : DCPUiTheme.PURPLE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.card.cosmic_heart"),
                left + 24, y + 12, CONTENT_WIDTH - 48, DCPUiTheme.PURPLE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart_status_count",
                heartStatus(), cosmicHeartBatchDisplay, queuedCosmicHeartDisplay), left + 24, y + 34,
                CONTENT_WIDTH - 48, DCPUiTheme.TEXT);
        DCPUiTheme.drawProgressBar(graphics, left + 24, y + 57, 366, 10,
                cosmicHeartProgress / 100.0D, DCPUiTheme.PURPLE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart_progress",
                String.format("%.4f", cosmicHeartProgress)), left + 24, y + 77,
                CONTENT_WIDTH - 48, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart.beams",
                cosmicHeartBeamDisplay), left + 24, y + 106, CONTENT_WIDTH - 48, DCPUiTheme.BLUE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart.sails",
                cosmicHeartSailDisplay), left + 24, y + 124, CONTENT_WIDTH - 48, DCPUiTheme.BLUE);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart.manual_hint"),
                left + 24, y + 158, CONTENT_WIDTH - 48, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart.no_auto"),
                left + 24, y + 176, CONTENT_WIDTH - 48, DCPUiTheme.GOLD);
    }

    private void renderHoverTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (activeSection != 0) return;
        int localMouseX = Math.round((mouseX - panelLeft) / uiScale);
        int localMouseY = Math.round((mouseY - panelTop) / uiScale);
        if (inside(localMouseX, localMouseY, CONTENT_X + 220, 58, 198, 118)) {
            graphics.renderComponentTooltip(font, List.of(
                    Component.translatable("gui.dysoncubeproject.tooltip.total_power"),
                    Component.literal(totalPowerDisplay).withStyle(ChatFormatting.AQUA),
                    Component.literal(totalPowerCalculation).withStyle(ChatFormatting.GRAY),
                    Component.translatable("gui.dysoncubeproject.tooltip.energy_buffer"),
                    Component.literal(storedEnergyDisplay).withStyle(ChatFormatting.AQUA),
                    Component.literal(storedEnergyCalculation).withStyle(ChatFormatting.GRAY)),
                    mouseX, mouseY);
        }
    }

    private void drawFitted(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        DCPUiTheme.drawFitted(graphics, font, text, x, y, width, color);
    }

    private static boolean inside(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private static String powerOfTen(String exponent) {
        return exponent.matches("[0-9]{1,9}") ? "1E" + exponent : "1E(" + exponent + ")";
    }

    private Component status(boolean active) {
        return Component.translatable(active ? "gui.dysoncubeproject.status.active"
                : "gui.dysoncubeproject.status.inactive");
    }

    private Component heartStatus() {
        if (cosmicHeartComplete) return Component.translatable("gui.dysoncubeproject.status.complete");
        return status(cosmicHeartActive);
    }

    private int hierarchyLevelNumber() {
        return switch (hierarchyLevel) {
            case "STAR_CLUSTER" -> 2;
            case "GALAXY" -> 3;
            case "STAR_RIVER" -> 4;
            case "STAR_HUB" -> 5;
            case "STAR_DOME" -> 6;
            case "STAR_DOMAIN" -> 7;
            case "STAR_UNIVERSE" -> 8;
            default -> 1;
        };
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) {
            onClose();
            return true;
        }
        if (keyCode == 257 && activeSection == 1 && actionButton != null && actionButton.active) {
            actionButton.onPress();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
