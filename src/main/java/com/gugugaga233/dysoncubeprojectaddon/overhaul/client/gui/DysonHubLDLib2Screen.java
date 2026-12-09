package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.client.DCPUiBridge;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundOpenCosmicHeartRewardPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.StarData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render.StarTextureManager;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.hrznstudio.titanium.network.Message;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import com.gugugaga233.dysoncubeprojectaddon.world.ClientDysonSphere;

/**
 * LDLib2 implementation of the Dyson Universe Hub. All interactive controls
 * are LDLib2 buttons rather than vanilla Screen widgets.
 */
public final class DysonHubLDLib2Screen extends DCPModularUIScreen {
    private static final int GUI_WIDTH = 580;
    private static final int GUI_HEIGHT = 340;
    private static final int SIDEBAR_WIDTH = 136;
    private final int section;
    private final UiRefs uiRefs;
    private HubState state;

    public DysonHubLDLib2Screen(ClientboundOpenDysonHubPacket packet) {
        this(HubState.from(packet), 0, new UiRefs());
    }

    private DysonHubLDLib2Screen(HubState state, int section) {
        this(state, section, new UiRefs());
    }

    private DysonHubLDLib2Screen(HubState state, int section, UiRefs uiRefs) {
        super(createUi(state, section, uiRefs), Component.translatable(
                "gui.dysoncubeproject.dyson_hub.title"), DCPUiTheme.CYAN);
        this.section = section;
        this.state = state;
        this.uiRefs = uiRefs;
    }

    public static void refreshOpenFromClientSnapshot() {
        if (Minecraft.getInstance().screen instanceof DysonHubLDLib2Screen screen) {
            screen.updateState(HubState.from(ClientDysonSphere.createHubPacket()));
        }
    }

    private void updateState(HubState nextState) {
        this.state = nextState;
        if (uiRefs.storedEnergyLine != null
                && !nextState.storedEnergyDisplay.equals(uiRefs.storedEnergyDisplay)) {
            uiRefs.storedEnergyLine.setValue(Component.translatable(
                    "gui.dysoncubeproject.energy_buffer", nextState.storedEnergyDisplay));
            uiRefs.storedEnergyDisplay = nextState.storedEnergyDisplay;
        }
        if (uiRefs.sourceButton != null) {
            Component sourceLabel = nextState.energySourceLabel();
            boolean sourceActive = !nextState.energySources.isBlank();
            String sourceText = sourceLabel.getString();
            if (!sourceText.equals(uiRefs.sourceButtonText)) {
                uiRefs.sourceButton.setText(sourceLabel);
                uiRefs.sourceButtonText = sourceText;
            }
            if (sourceActive != uiRefs.sourceButtonActive) {
                uiRefs.sourceButton.setActive(sourceActive);
                uiRefs.sourceButtonActive = sourceActive;
            }
        }
    }

    private static ModularUI createUi(HubState state, int section, UiRefs uiRefs) {
        UIElement canvas = new UIElement();
        canvas.layout(layout -> layout.width(GUI_WIDTH).height(GUI_HEIGHT)
                .paddingAll(8).flexDirection(FlexDirection.COLUMN));
        canvas.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(DCPUiTheme.SURFACE, DCPUiTheme.CYAN)));

        UIElement header = new UIElement();
        header.layout(layout -> layout.widthPercent(100).height(30)
                .paddingHorizontal(8).flexDirection(FlexDirection.ROW));
        header.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(DCPUiTheme.SURFACE_RAISED, DCPUiTheme.BORDER)));
        Label headerTitle = DCPUiComponents.label(
                Component.translatable("gui.dysoncubeproject.dyson_hub.title"),
                DCPUiTheme.TEXT, 12);
        headerTitle.layout(layout -> layout.flexGrow(1).heightPercent(100));
        headerTitle.transform(transform -> transform.translate(0.0F, 3.0F));
        Label live = DCPUiComponents.label(
                Component.translatable("gui.dysoncubeproject.nav.live"),
                DCPUiTheme.GREEN, 8);
        live.layout(layout -> layout.width(72).heightPercent(100));
        live.transform(transform -> transform.translate(0.0F, 3.0F));
        Button close = DCPUiComponents.button(
                Component.translatable("guide.dysoncubeproject.close"),
                DCPUiTheme.CYAN,
                () -> Minecraft.getInstance().setScreen(null));
        close.layout(layout -> layout.width(68).height(20));
        header.addChildren(headerTitle, live, close);

        UIElement body = new UIElement();
        body.layout(layout -> layout.widthPercent(100).flexGrow(1)
                .paddingTop(6).flexDirection(FlexDirection.ROW));

        UIElement navigation = DCPUiComponents.card(DCPUiTheme.CYAN);
        navigation.layout(layout -> layout.width(SIDEBAR_WIDTH).heightPercent(100)
                .paddingAll(6).flexDirection(FlexDirection.COLUMN));
        Label navigationTitle = DCPUiComponents.label(
                Component.translatable("gui.dysoncubeproject.nav.system"),
                DCPUiTheme.TEXT, 9);
        navigationTitle.layout(layout -> layout.widthPercent(100).height(18));
        Label navigationSubtitle = DCPUiComponents.label(
                Component.translatable("gui.dysoncubeproject.nav.subtitle"),
                DCPUiTheme.TEXT_MUTED, 7);
        navigationSubtitle.layout(layout -> layout.widthPercent(100).height(14));
        Button unitToggle = DCPUiComponents.button(
                NumberUtils.getDisplayModeLabel(), DCPUiTheme.GOLD,
                () -> {
                    NumberUtils.toggleDisplayMode();
                    DCPUiBridge.refreshOpenDysonHub();
                });
        unitToggle.layout(layout -> layout.widthPercent(100).height(18));
        Button sourceButton = DCPUiComponents.button(
                state.energySourceLabel(), DCPUiTheme.GOLD,
                () -> {
                    if (state.blockPos != 0L) {
                        DysonCubeProject.NETWORK.sendToServer(new ServerboundDysonHubPacket(
                                state.blockPos, "energy_source_next", ""));
                    }
                });
        sourceButton.layout(layout -> layout.widthPercent(100).height(22));
        sourceButton.setActive(!state.energySources.isBlank());
        uiRefs.sourceButton = sourceButton;
        uiRefs.sourceButtonText = state.energySourceLabel().getString();
        uiRefs.sourceButtonActive = !state.energySources.isBlank();
        Button overview = DCPUiComponents.button(
                Component.translatable("gui.dysoncubeproject.nav.overview"),
                DCPUiTheme.CYAN,
                () -> DCPUiBridge.setScreenPreservingDysonSync(
                        new DysonHubLDLib2Screen(state, 0)));
        Button heart = DCPUiComponents.button(
                Component.translatable("gui.dysoncubeproject.nav.cosmic_heart"),
                DCPUiTheme.PURPLE,
                () -> DCPUiBridge.setScreenPreservingDysonSync(
                        new DysonHubLDLib2Screen(state, 1)));
        Button settings = DCPUiComponents.button(
                Component.translatable("gui.dysoncubeproject.nav.settings"),
                DCPUiTheme.CYAN,
                () -> DCPUiBridge.openSettings(Minecraft.getInstance().screen));
        Button guide = DCPUiComponents.button(
                Component.translatable("gui.dysoncubeproject.nav.guide"),
                DCPUiTheme.PURPLE,
                DCPUiBridge::openGuide);
        for (Button navigationButton : new Button[]{overview, heart, settings, guide}) {
            navigationButton.layout(layout -> layout.widthPercent(100).height(22));
        }
        DCPUiComponents.setNavigationState(overview, DCPUiTheme.CYAN, section == 0);
        DCPUiComponents.setNavigationState(heart, DCPUiTheme.PURPLE, section == 1);
        Label footer = DCPUiComponents.wrappedLabel(
                Component.translatable("gui.dysoncubeproject.nav.live_hint"),
                DCPUiTheme.TEXT_MUTED, 7);
        footer.layout(layout -> layout.widthPercent(100).flexGrow(1));
        navigation.addChildren(navigationTitle, navigationSubtitle, unitToggle, sourceButton, overview, heart,
                settings, guide, footer);

        UIElement content = DCPUiComponents.card(DCPUiTheme.CYAN);
        content.layout(layout -> layout.flexGrow(1).heightPercent(100)
                .paddingAll(8).flexDirection(FlexDirection.COLUMN));
        Label contentTitle = DCPUiComponents.label(
                Component.translatable(section == 0
                        ? "gui.dysoncubeproject.nav.overview"
                        : "gui.dysoncubeproject.nav.cosmic_heart"),
                DCPUiTheme.TEXT, 11);
        contentTitle.layout(layout -> layout.widthPercent(100).height(20));
        content.addChild(contentTitle);
        ScrollerView contentScroller = new ScrollerView();
        contentScroller.layout(layout -> layout.widthPercent(100).flexGrow(1)
                .flexShrink(1).minHeight(1).marginTop(4));
        contentScroller.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.ALWAYS)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .adaptiveWidth(false)
                .adaptiveHeight(false));
        contentScroller.verticalScroller(scroller -> {
            scroller.layout(layout -> layout.width(10).heightPercent(100)
                    .flexShrink(0));
            scroller.scrollerStyle(style -> style.scrollBarSize(18));
            scroller.scrollBar(button -> button.buttonStyle(style -> style
                    .baseTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.CYAN, DCPUiTheme.CYAN))
                    .hoverTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.BLUE, DCPUiTheme.TEXT))
                    .pressedTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.PURPLE, DCPUiTheme.TEXT))));
        });
        installScrollbarDragFix(contentScroller);
        contentScroller.viewContainer(container -> container.layout(layout -> layout
                .widthPercent(100).heightAuto().flexDirection(FlexDirection.COLUMN)
                .gapRow(6).paddingRight(2)));
        UIElement contentBody = new UIElement();
        contentBody.layout(layout -> layout.widthPercent(100).heightAuto()
                .flexDirection(FlexDirection.COLUMN).gapRow(6));
        if (section == 0) {
            addOverview(contentBody, state, uiRefs);
        } else {
            addCosmicHeart(contentBody, state);
        }
        contentScroller.addScrollViewChild(contentBody);
        content.addChild(contentScroller);

        body.addChildren(navigation, content);
        canvas.addChildren(header, body);
        return DCPModularUIScreen.responsiveUi(canvas, GUI_WIDTH, GUI_HEIGHT);
    }

    private static void addOverview(UIElement content, HubState state, UiRefs uiRefs) {
        UIElement statistics = new UIElement();
        statistics.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(88)
                .flexDirection(FlexDirection.ROW));
        UIElement starCard = DCPUiComponents.card(DCPUiTheme.BLUE);
        starCard.layout(layout -> layout.flexGrow(1).heightAuto().minHeight(88)
                .paddingAll(7).flexDirection(FlexDirection.ROW));
        UIElement starText = new UIElement();
        starText.layout(layout -> layout.flexGrow(1).heightAuto()
                .flexDirection(FlexDirection.COLUMN));
        addCardHeading(starText, "gui.dysoncubeproject.card.star", DCPUiTheme.BLUE);
        addLine(starText, "gui.dysoncubeproject.current_star",
                DCPUiTheme.TEXT, state.starData.localizedDisplayName());
        addLine(starText, "gui.dysoncubeproject.star_type",
                DCPUiTheme.TEXT_MUTED, state.starData.type());
        addLine(starText, "gui.dysoncubeproject.star_mass",
                DCPUiTheme.TEXT_MUTED, String.format("%.2f", state.starData.massInMSun()));
        starCard.addChild(starText);
        if (state.starTexture != null) {
            UIElement starIcon = new UIElement();
            starIcon.layout(layout -> layout.width(42).height(42));
            starIcon.style(style -> style.backgroundTexture(
                    SpriteTexture.of(state.starTexture)));
            starCard.addChild(starIcon);
        }

        UIElement energyCard = DCPUiComponents.card(DCPUiTheme.GOLD);
        energyCard.layout(layout -> layout.flexGrow(1).heightAuto().minHeight(88)
                .paddingAll(7).flexDirection(FlexDirection.COLUMN));
        addCardHeading(energyCard, "gui.dysoncubeproject.card.energy", DCPUiTheme.GOLD);
        addLine(energyCard, "gui.dysoncubeproject.total_power",
                DCPUiTheme.GOLD, state.totalPowerDisplay);
        uiRefs.storedEnergyLine = addLine(energyCard, "gui.dysoncubeproject.energy_buffer",
                DCPUiTheme.CYAN, state.storedEnergyDisplay);
        uiRefs.storedEnergyDisplay = state.storedEnergyDisplay;
        addLine(energyCard, "gui.dysoncubeproject.universe_power",
                DCPUiTheme.GREEN, powerOfTen(state.totalWrappedDisplay));
        addLine(energyCard, "gui.dysoncubeproject.dark_matter_resonance",
                DCPUiTheme.PURPLE, "2^(" + state.darkMatterResonance + ")");
        statistics.addChildren(starCard, energyCard);
        content.addChild(statistics);

        UIElement progressCard = DCPUiComponents.card(DCPUiTheme.GREEN);
        progressCard.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(54)
                .paddingAll(7).flexDirection(FlexDirection.ROW));
        UIElement progressLeft = new UIElement();
        progressLeft.layout(layout -> layout.flexGrow(1).heightAuto()
                .flexDirection(FlexDirection.COLUMN));
        addCardHeading(progressLeft, "gui.dysoncubeproject.card.progress", DCPUiTheme.GREEN);
        addLine(progressLeft, "gui.dysoncubeproject.hierarchy_level", DCPUiTheme.TEXT,
                state.hierarchyLevelNumber(), Component.translatable(
                        "gui.dysoncubeproject.hierarchy." + state.hierarchyLevel.toLowerCase()));
        addLine(progressLeft, "gui.dysoncubeproject.wrapped_count", DCPUiTheme.TEXT_MUTED,
                state.totalWrappedDisplay);
        UIElement progressRight = new UIElement();
        progressRight.layout(layout -> layout.flexGrow(1).heightAuto()
                .flexDirection(FlexDirection.COLUMN));
        addLine(progressRight, state.hierarchyBatchCapped
                        ? "gui.dysoncubeproject.hierarchy_batch_capped"
                        : "gui.dysoncubeproject.hierarchy_batch_next",
                DCPUiTheme.TEXT_MUTED, state.hierarchyBatchDisplay,
                state.hierarchyNextThresholdDisplay);
        addLine(progressRight, "gui.dysoncubeproject.universe_awakened_status",
                state.universeAwakened ? DCPUiTheme.PURPLE : DCPUiTheme.TEXT_MUTED,
                state.status(state.universeAwakened));
        progressCard.addChildren(progressLeft, progressRight);
        content.addChild(progressCard);

        addHeartSummary(content, state);
        addActionButton(content, state);
    }

    private static void addHeartSummary(UIElement content, HubState state) {
        UIElement heartCard = DCPUiComponents.card(
                state.cosmicHeartComplete ? DCPUiTheme.GREEN : DCPUiTheme.PURPLE);
        heartCard.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(54)
                .paddingAll(7).flexDirection(FlexDirection.COLUMN));
        addLine(heartCard, "gui.dysoncubeproject.cosmic_heart_status_count",
                state.cosmicHeartComplete ? DCPUiTheme.GREEN : DCPUiTheme.PURPLE,
                state.heartStatus(), state.cosmicHeartBatchDisplay,
                state.queuedCosmicHeartDisplay);
        addLine(heartCard, "gui.dysoncubeproject.cosmic_heart_progress",
                DCPUiTheme.TEXT_MUTED, String.format("%.4f", state.cosmicHeartProgress));
        content.addChild(heartCard);
    }

    private static void addCosmicHeart(UIElement content, HubState state) {
        UIElement heartCard = DCPUiComponents.card(
                state.cosmicHeartComplete ? DCPUiTheme.GREEN : DCPUiTheme.PURPLE);
        heartCard.layout(layout -> layout.widthPercent(100).heightAuto()
                .minHeight(214).flexGrow(0).flexShrink(0).paddingAll(10)
                .flexDirection(FlexDirection.COLUMN));
        addCardHeading(heartCard, "gui.dysoncubeproject.card.cosmic_heart", DCPUiTheme.PURPLE);
        addLine(heartCard, "gui.dysoncubeproject.cosmic_heart_status_count",
                DCPUiTheme.TEXT, state.heartStatus(), state.cosmicHeartBatchDisplay,
                state.queuedCosmicHeartDisplay);
        addLine(heartCard, "gui.dysoncubeproject.cosmic_heart_progress",
                DCPUiTheme.TEXT_MUTED, String.format("%.4f", state.cosmicHeartProgress));
        addLine(heartCard, "gui.dysoncubeproject.cosmic_heart.beams",
                DCPUiTheme.BLUE, state.cosmicHeartBeamDisplay);
        addLine(heartCard, "gui.dysoncubeproject.cosmic_heart.sails",
                DCPUiTheme.BLUE, state.cosmicHeartSailDisplay);
        Label hint = DCPUiComponents.wrappedLabel(
                Component.translatable("gui.dysoncubeproject.cosmic_heart.manual_hint"),
                DCPUiTheme.TEXT_MUTED, 8);
        hint.layout(layout -> layout.widthPercent(100).heightAuto().flexGrow(1));
        heartCard.addChild(hint);
        Label noAuto = DCPUiComponents.wrappedLabel(
                Component.translatable("gui.dysoncubeproject.cosmic_heart.no_auto"),
                DCPUiTheme.GOLD, 8);
        noAuto.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(28));
        heartCard.addChild(noAuto);
        content.addChild(heartCard);
        addActionButton(content, state);
    }

    private static void addActionButton(UIElement content, HubState state) {
        int accent = state.cosmicHeartComplete ? DCPUiTheme.GREEN
                : state.cosmicHeartActive ? DCPUiTheme.PURPLE : DCPUiTheme.CYAN;
        Button action = DCPUiComponents.button(state.actionLabel(), accent, () -> {
            if (state.cosmicHeartComplete) {
                DysonCubeProject.NETWORK.sendToServer(
                        (Message) new ServerboundOpenCosmicHeartRewardPacket());
            } else if (state.cosmicHeartActive) {
                openHeartFeed(state);
            }
        });
        action.layout(layout -> layout.widthPercent(100).height(22)
                .flexGrow(0).flexShrink(0).marginTop(6));
        action.setActive(state.cosmicHeartActive || state.cosmicHeartComplete);
        content.addChild(action);
    }

    private static void openHeartFeed(HubState state) {
        CosmicHeartFeedTab screen = new CosmicHeartFeedTab();
        screen.updateData(state.starData, state.cosmicHeartProgress, state.cosmicHeartActive,
                state.cosmicHeartComplete, state.cosmicHeartBeamDisplay,
                state.cosmicHeartSailDisplay, state.starTexture);
        Minecraft.getInstance().setScreen(screen);
    }

    private static void addCardHeading(UIElement parent, String key, int color) {
        Label heading = DCPUiComponents.label(Component.translatable(key), color, 8);
        heading.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(15));
        parent.addChild(heading);
    }

    private static Label addLine(UIElement parent, String key, int color, Object... args) {
        Label line = DCPUiComponents.label(Component.translatable(key, args), color, 8);
        line.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(13));
        parent.addChild(line);
        return line;
    }

    private static String powerOfTen(String exponent) {
        return exponent.matches("[0-9]{1,9}") ? "1E" + exponent : "1E(" + exponent + ")";
    }

    private static final class HubState {
        private final StarData starData;
        private final String totalPowerDisplay;
        private final String storedEnergyDisplay;
        private final String totalWrappedDisplay;
        private final String hierarchyLevel;
        private final String hierarchyBatchDisplay;
        private final String hierarchyNextThresholdDisplay;
        private final boolean hierarchyBatchCapped;
        private final boolean universeAwakened;
        private final String darkMatterResonance;
        private final boolean cosmicHeartActive;
        private final double cosmicHeartProgress;
        private final boolean cosmicHeartComplete;
        private final String cosmicHeartBatchDisplay;
        private final String queuedCosmicHeartDisplay;
        private final String cosmicHeartBeamDisplay;
        private final String cosmicHeartSailDisplay;
        private final ResourceLocation starTexture;
        private final long blockPos;
        private final String energySourceId;
        private final String energySources;

        private HubState(StarData starData, String totalPowerDisplay, String storedEnergyDisplay,
                         String totalWrappedDisplay, String hierarchyLevel,
                         String hierarchyBatchDisplay, String hierarchyNextThresholdDisplay,
                         boolean hierarchyBatchCapped, boolean universeAwakened,
                         String darkMatterResonance, boolean cosmicHeartActive,
                         double cosmicHeartProgress, boolean cosmicHeartComplete,
                         String cosmicHeartBatchDisplay, String queuedCosmicHeartDisplay,
                         String cosmicHeartBeamDisplay, String cosmicHeartSailDisplay,
                          ResourceLocation starTexture, long blockPos,
                          String energySourceId, String energySources) {
            this.starData = starData;
            this.totalPowerDisplay = totalPowerDisplay;
            this.storedEnergyDisplay = storedEnergyDisplay;
            this.totalWrappedDisplay = totalWrappedDisplay;
            this.hierarchyLevel = hierarchyLevel;
            this.hierarchyBatchDisplay = hierarchyBatchDisplay;
            this.hierarchyNextThresholdDisplay = hierarchyNextThresholdDisplay;
            this.hierarchyBatchCapped = hierarchyBatchCapped;
            this.universeAwakened = universeAwakened;
            this.darkMatterResonance = darkMatterResonance;
            this.cosmicHeartActive = cosmicHeartActive;
            this.cosmicHeartProgress = Math.max(0.0D, Math.min(100.0D, cosmicHeartProgress));
            this.cosmicHeartComplete = cosmicHeartComplete;
            this.cosmicHeartBatchDisplay = cosmicHeartBatchDisplay;
            this.queuedCosmicHeartDisplay = queuedCosmicHeartDisplay;
            this.cosmicHeartBeamDisplay = cosmicHeartBeamDisplay;
            this.cosmicHeartSailDisplay = cosmicHeartSailDisplay;
            this.starTexture = starTexture;
            this.blockPos = blockPos;
            this.energySourceId = energySourceId == null ? "" : energySourceId;
            this.energySources = energySources == null ? "" : energySources;
        }

        private static HubState from(ClientboundOpenDysonHubPacket packet) {
            StarData star = StarData.deserializeFromString(packet.serializedStar);
            StarData normalizedStar = star == null ? StarData.SUN : star;
            String wrapped = nonBlank(packet.totalWrappedExact, Long.toString(packet.totalWrapped));
            return new HubState(
                    normalizedStar,
                    NumberUtils.getDisplayAmount(nonBlank(packet.powerDisplay)),
                    NumberUtils.getDisplayAmount(nonBlank(packet.storedEnergyDisplay)),
                    NumberUtils.getCompactAbsoluteCalculation(wrapped),
                    nonBlank(packet.hierarchyLevel, "SINGLE_STAR"),
                    NumberUtils.getDisplayAmount(nonBlank(packet.hierarchyBatchDisplay, "1")),
                    NumberUtils.getDisplayAmount(nonBlank(packet.hierarchyNextThresholdDisplay)),
                    packet.hierarchyBatchCapped,
                    packet.universeAwakened,
                    NumberUtils.getCompactAbsoluteCalculation(
                            nonBlank(packet.darkMatterResonanceExact)),
                    packet.cosmicHeartActive,
                    packet.cosmicHeartProgress,
                    packet.cosmicHeartComplete,
                    NumberUtils.getDisplayAmount(nonBlank(packet.cosmicHeartBatchDisplay)),
                    NumberUtils.getDisplayAmount(nonBlank(packet.queuedCosmicHeartDisplay)),
                    NumberUtils.getDisplayProgressPair(nonBlank(packet.cosmicHeartBeamDisplay, "0 / 0")),
                    NumberUtils.getDisplayProgressPair(nonBlank(packet.cosmicHeartSailDisplay, "0 / 0")),
                     StarTextureManager.getTexture(normalizedStar), packet.blockPos,
                     nonBlank(packet.energySourceId), nonBlank(packet.energySources));
        }

        private static String nonBlank(String value) {
            return nonBlank(value, "0");
        }

        private static String nonBlank(String value, String fallback) {
            return value == null || value.isBlank() ? fallback : value;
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

        private Component status(boolean active) {
            return Component.translatable(active ? "gui.dysoncubeproject.status.active"
                    : "gui.dysoncubeproject.status.inactive");
        }

        private Component heartStatus() {
            if (cosmicHeartComplete) {
                return Component.translatable("gui.dysoncubeproject.status.complete");
            }
            return status(cosmicHeartActive);
        }

        private Component actionLabel() {
            return Component.translatable(cosmicHeartComplete
                    ? "gui.dysoncubeproject.cosmic_heart.settle_btn"
                    : cosmicHeartActive
                    ? "gui.dysoncubeproject.cosmic_heart.feed_btn"
                    : "gui.dysoncubeproject.cosmic_heart.wait_btn");
        }

        private Component energySourceLabel() {
            String source = energySourceId.isBlank()
                    ? Component.translatable("gui.dysoncubeproject.energy_source.none").getString()
                    : energySourceId.length() > 18
                    ? energySourceId.substring(0, 8) + "..." + energySourceId.substring(energySourceId.length() - 6)
                    : energySourceId;
            return Component.translatable("gui.dysoncubeproject.energy_source", source);
        }
    }

    private static final class UiRefs {
        private Label storedEnergyLine;
        private String storedEnergyDisplay;
        private Button sourceButton;
        private String sourceButtonText;
        private boolean sourceButtonActive;
    }
}
