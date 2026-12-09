package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundCosmicMiningHubSnapshotPartPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightning;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningOreMode;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Vector2i;

public class CosmicMiningHubScreen extends Screen {
    private static final int GUI_WIDTH = 550;
    private static final int GUI_HEIGHT = 306;
    private static final int SLOT_SIZE = 20;
    private static final int SLOT_START_X = 238;
    private static final int SLOT_START_Y = 190;
    private static final int PLANET_X = 238;
    private static final int PLANET_Y = 28;
    private static final int PLANET_SIZE = 128;
    private static final int RESOURCE_ICON_CELL = 18;
    private static final int RESOURCE_DEFAULT_LIMIT = 10;
    private static final int RESOURCE_MAX_COLUMNS = 8;
    private static final int RESOURCE_VISIBLE_ROWS = 6;
    private static final int RESOURCE_SCROLLBAR_GUTTER = 12;
    private static final int RESOURCE_SCROLLBAR_WIDTH = 4;
    private static final BigDecimal EARTH_MASS_KG = new BigDecimal("5.9722E24");

    private final long blockPos;
    private final CosmicMiningHubSnapshotClientState snapshotState;
    private final ItemStack[] inventory = new ItemStack[9];
    private final String[] itemAmounts = new String[9];
    private EditBox laserInputBox;
    private EditBox customMassBox;
    private Button applyButton;
    private Button toggleButton;
    private Button nextButton;
    private Button tierDownButton;
    private Button tierUpButton;
    private Button customMassButton;
    private Button energySourceButton;
    private Button ae2Button;
    private Button oreModeButton;
    private ClientboundOpenCosmicMiningHubPacket latestPacket;
    private int refreshTicks;
    private String planetType = "silicate";
    private MiningOreMode oreMode = MiningOreMode.NORMAL;
    private boolean gregTechMiningAvailable;
    private String initialMass = "0";
    private String remainingMass = "0";
    private String remainingPercent = "0";
    private String laserInput = "1";
    private String zeroCount = "0";
    private String efficiencyPercent = "100.0";
    private String effectivePower = "1";
    private String storedEnergy = "0";
    private String externalEnergy = "0";
    private String botaniaManaBuffer = "0";
    private boolean botaniaManaAvailable;
    private String energySourceId = "";
    private String energySources = "";
    private int connectedPorts;
    private int starTier = 1;
    private String starTierId = "single_planet";
    private String tierMinimumMass = "0.1";
    private String tierMaximumMass = "1";
    private String tierEnergyMultiplier = "1";
    private String energyCost = "1000";
    private boolean canChangeTier = true;
    private boolean running;
    private boolean canSelectNext = true;
    private String status = "stopped";
    private String fluidId = "";
    private String fluidAmount = "0";
    private List<ItemStack> resourceItems = List.of();
    private List<Fluid> resourceFluids = List.of();
    private CosmicMiningLightningPreview lightningPreview = CosmicMiningLightningPreview.parse("", "");
    private String legacyLightningInventory = "0";
    private float uiScale = 1.0F;
    private int panelLeft;
    private int panelTop;
    private int viewportWidth;
    private int viewportHeight;
    private int resourceScrollRow;
    private boolean resourceScrollDragging;
    private int resourceScrollDragOffset;
    private HoveredResource hoveredResource;

    public CosmicMiningHubScreen(long blockPos) {
        this(blockPos, new CosmicMiningHubSnapshotClientState(currentDimension(), blockPos));
    }

    private static String currentDimension() {
        return Minecraft.getInstance().level == null ? ""
                : Minecraft.getInstance().level.dimension().location().toString();
    }

    public CosmicMiningHubScreen(long blockPos, CosmicMiningHubSnapshotClientState snapshotState) {
        super(Component.translatable("gui.dysoncubeproject.cosmic_mining.title"));
        this.blockPos = blockPos;
        this.snapshotState = snapshotState;
        for (int slot = 0; slot < inventory.length; slot++) {
            inventory[slot] = ItemStack.EMPTY;
            itemAmounts[slot] = "0";
        }
    }

    public long getBlockPos() {
        return blockPos;
    }

    public CosmicMiningHubSnapshotClientState getSnapshotState() {
        return snapshotState;
    }

    public void acceptSnapshotPart(ClientboundCosmicMiningHubSnapshotPartPacket part) {
        ClientboundOpenCosmicMiningHubPacket snapshot = snapshotState.accept(part);
        if (snapshot != null) updateData(snapshot);
    }

    public void updateData(ClientboundOpenCosmicMiningHubPacket packet) {
        latestPacket = packet;
        planetType = packet.planetType;
        oreMode = MiningOreMode.byId(packet.oreMode);
        gregTechMiningAvailable = packet.gregTechMiningAvailable;
        initialMass = packet.initialMass;
        remainingMass = packet.remainingMass;
        remainingPercent = packet.remainingPercent;
        laserInput = packet.laserInput;
        zeroCount = packet.zeroCount;
        efficiencyPercent = packet.efficiencyPercent;
        effectivePower = packet.effectivePower;
        storedEnergy = nonBlankNumber(packet.storedEnergy);
        externalEnergy = nonBlankNumber(packet.externalEnergy);
        botaniaManaBuffer = nonBlankNumber(packet.botaniaManaBuffer);
        botaniaManaAvailable = packet.botaniaManaAvailable;
        energySourceId = packet.energySourceId == null ? "" : packet.energySourceId;
        energySources = packet.energySources == null ? "" : packet.energySources;
        connectedPorts = packet.connectedPorts;
        starTier = packet.starTier;
        starTierId = packet.starTierId;
        tierMinimumMass = packet.tierMinimumMass;
        tierMaximumMass = packet.tierMaximumMass;
        tierEnergyMultiplier = packet.tierEnergyMultiplier;
        energyCost = packet.energyCost;
        canChangeTier = packet.canChangeTier;
        running = packet.running;
        canSelectNext = packet.canSelectNext;
        status = packet.status;
        parseFluids(packet.fluids);
        parseInventory(packet.inventory);
        resourceItems = parseResourceItems(packet.resourceItems);
        resourceFluids = parseResourceFluids(packet.resourceFluids);
        lightningPreview = CosmicMiningLightningPreview.parse(packet.resourceLightning, packet.lightningInventory);
        legacyLightningInventory = nonBlankNumber(packet.legacyLightningInventory);
        if (laserInputBox != null && !laserInputBox.isFocused()) laserInputBox.setValue(laserInput);
        if (customMassBox != null && !customMassBox.isFocused()) {
            customMassBox.setValue(earthMassFromKg(initialMass));
        }
        updateToggleLabel();
        updateNextButton();
        updateTierButtons();
        updateCustomMassControls();
        updateEnergySourceButton();
        updateOreModeButton();
    }

    @Override
    protected void init() {
        updateLayout();
        laserInputBox = new EditBox(font, scaledX(16), scaledY(169), scaledSize(192), scaledSize(18),
                Component.translatable("gui.dysoncubeproject.cosmic_mining.laser_input"));
        laserInputBox.setMaxLength(Integer.MAX_VALUE);
        laserInputBox.setFilter(CosmicMiningHubScreen::isPotentialPowerInput);
        laserInputBox.setValue(laserInput);
        laserInputBox.setCanLoseFocus(true);
        laserInputBox.setFocused(false);
        addRenderableWidget(laserInputBox);

        energySourceButton = addRenderableWidget(DCPButton.create(scaledX(16), scaledY(136),
                scaledSize(192), scaledSize(20), Component.empty(),
                button -> send("energy_source_next", "", -1), DCPUiTheme.GOLD));
        ae2Button = addRenderableWidget(DCPButton.create(scaledX(338), scaledY(272),
                scaledSize(100), scaledSize(20), Component.translatable(
                        "gui.dysoncubeproject.cosmic_mining.ae2.open"),
                button -> openAE2Settings(), DCPUiTheme.CYAN));
        oreModeButton = addRenderableWidget(DCPButton.create(scaledX(446), scaledY(272),
                scaledSize(88), scaledSize(20), Component.empty(),
                button -> send("ore_mode", oreMode.next().id(), -1), DCPUiTheme.GOLD));

        applyButton = addRenderableWidget(DCPButton.create(scaledX(16), scaledY(272), scaledSize(94), scaledSize(20),
                Component.translatable("gui.dysoncubeproject.cosmic_mining.apply"),
                button -> send("apply", laserInputBox.getValue(), -1)));
        toggleButton = addRenderableWidget(DCPButton.create(scaledX(116), scaledY(272), scaledSize(94), scaledSize(20),
                Component.empty(), button -> send("toggle", "", -1), DCPUiTheme.GREEN));
        nextButton = addRenderableWidget(DCPButton.create(scaledX(216), scaledY(272), scaledSize(112), scaledSize(20),
                Component.translatable("gui.dysoncubeproject.cosmic_mining.next"),
                button -> send("next", "", -1), DCPUiTheme.BLUE));
        tierDownButton = addRenderableWidget(DCPButton.create(scaledX(390), scaledY(130), scaledSize(24), scaledSize(20),
                Component.literal("<"), button -> send("tier", Integer.toString(starTier - 1), -1)));
        tierUpButton = addRenderableWidget(DCPButton.create(scaledX(510), scaledY(130), scaledSize(24), scaledSize(20),
                Component.literal(">"), button -> send("tier", Integer.toString(starTier + 1), -1)));
        customMassBox = new EditBox(font, scaledX(422), scaledY(188), scaledSize(112), scaledSize(18),
                Component.translatable("gui.dysoncubeproject.cosmic_mining.custom_mass"));
        customMassBox.setMaxLength(128);
        customMassBox.setFilter(CosmicMiningHubScreen::isPotentialPowerInput);
        customMassBox.setValue(earthMassFromKg(initialMass));
        customMassBox.setCanLoseFocus(true);
        customMassBox.setFocused(false);
        addRenderableWidget(customMassBox);
        customMassButton = addRenderableWidget(DCPButton.create(scaledX(422), scaledY(210), scaledSize(112), scaledSize(20),
                Component.translatable("gui.dysoncubeproject.cosmic_mining.apply_custom_mass"),
                button -> send("mass", customMassBox.getValue(), -1), DCPUiTheme.GOLD));
        updateToggleLabel();
        updateNextButton();
        updateTierButtons();
        updateCustomMassControls();
        updateEnergySourceButton();
        updateOreModeButton();
        setFocused(null);
    }

    private void updateLayout() {
        int nextViewportWidth = DCPUiScale.guiScaledWidth(width);
        int nextViewportHeight = DCPUiScale.guiScaledHeight(height);
        float nextUiScale = DCPUiScale.fitScale(
                nextViewportWidth, nextViewportHeight, GUI_WIDTH, GUI_HEIGHT, 12);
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
        setBounds(laserInputBox, 16, 169, 192, 18);
        setBounds(energySourceButton, 16, 136, 192, 20);
        setBounds(ae2Button, 338, 272, 100, 20);
        setBounds(oreModeButton, 446, 272, 88, 20);
        setBounds(customMassBox, 422, 188, 112, 18);
        setBounds(applyButton, 16, 272, 94, 20);
        setBounds(toggleButton, 116, 272, 94, 20);
        setBounds(nextButton, 216, 272, 112, 20);
        setBounds(tierDownButton, 390, 130, 24, 20);
        setBounds(tierUpButton, 510, 130, 24, 20);
        setBounds(customMassButton, 422, 210, 112, 20);
    }

    private void setBounds(net.minecraft.client.gui.components.AbstractWidget widget, int x, int y,
                           int widgetWidth, int widgetHeight) {
        if (widget == null) return;
        widget.setPosition(scaledX(x), scaledY(y));
        widget.setWidth(scaledSize(widgetWidth));
        widget.setHeight(scaledSize(widgetHeight));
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

    private int localMouseX(double mouseX) {
        return Math.round((float) ((mouseX - panelLeft) / uiScale));
    }

    private int localMouseY(double mouseY) {
        return Math.round((float) ((mouseY - panelTop) / uiScale));
    }

    @Override
    public void tick() {
        super.tick();
        if (++refreshTicks >= 20) {
            refreshTicks = 0;
            send("refresh", "", -1);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, viewportWidth, viewportHeight);
        int localMouseX = localMouseX(mouseX);
        int localMouseY = localMouseY(mouseY);
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(panelLeft, panelTop, 0.0F);
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        int left = 0;
        int top = 0;
        DCPUiTheme.drawPanel(graphics, left, top, GUI_WIDTH, GUI_HEIGHT, DCPUiTheme.CYAN);
        DCPUiTheme.drawCard(graphics, left + 12, top + 28, 214, 238, DCPUiTheme.CYAN);
        DCPUiTheme.drawCard(graphics, left + 238, top + 28, 300, 238, DCPUiTheme.BLUE);
        Component title = Component.translatable("gui.dysoncubeproject.cosmic_mining.title");
        DCPUiTheme.drawFitted(graphics, font, title, left + 16, top + 8,
                GUI_WIDTH - 32, DCPUiTheme.CYAN);

        int x = left + 16;
        PlanetType definition = PlanetType.byId(planetType);
        drawLine(graphics, x, top + 30, Component.translatable("gui.dysoncubeproject.cosmic_mining.target",
                Component.translatable("gui.dysoncubeproject.planet." + definition.id()), Component.translatable("gui.dysoncubeproject.planet_category."
                        + definition.category().name().toLowerCase(java.util.Locale.ROOT))), 0xFFF0F3F5);
        drawLine(graphics, x, top + 44, Component.translatable("gui.dysoncubeproject.cosmic_mining.mass_remaining",
                remainingPercent, compactNumber(remainingMass), compactNumber(initialMass)), 0xFFC5CDD3);
        drawLine(graphics, x, top + 58, Component.translatable("gui.dysoncubeproject.cosmic_mining.abundance",
                abundance(definition)), 0xFF8FDC9A);
        drawLine(graphics, x, top + 72, Component.translatable("gui.dysoncubeproject.cosmic_mining.status",
                Component.translatable("gui.dysoncubeproject.cosmic_mining.status." + status)), statusColor());
        DCPUiTheme.drawProgressBar(graphics, x, top + 82, 198, 8,
                remainingProgressRatio(), DCPUiTheme.CYAN);
        drawLine(graphics, x, top + 94, Component.translatable("gui.dysoncubeproject.cosmic_mining.energy",
                storedEnergy), 0xFF66D9EF);
        drawLine(graphics, x, top + 108, Component.translatable("gui.dysoncubeproject.cosmic_mining.external_energy",
                externalEnergy, connectedPorts), 0xFF8FDC9A);
        drawLine(graphics, x, top + 122, Component.translatable("gui.dysoncubeproject.cosmic_mining.energy_cost"),
                0xFFFFB347);
        drawLine(graphics, x, top + 158,
                Component.translatable("gui.dysoncubeproject.cosmic_mining.laser_input"), 0xFFC5CDD3);
        drawLine(graphics, x, top + 190, Component.translatable("gui.dysoncubeproject.cosmic_mining.zero_count",
                zeroCount), 0xFFC5CDD3);
        drawLine(graphics, x, top + 204, Component.translatable("gui.dysoncubeproject.cosmic_mining.efficiency",
                efficiencyPercent), 0xFF8FDC9A);
        drawLine(graphics, x, top + 218, Component.translatable("gui.dysoncubeproject.cosmic_mining.effective_power",
                compactNumber(effectivePower)), 0xFFFFD45E);
        drawLine(graphics, x, top + 232, Component.translatable("gui.dysoncubeproject.cosmic_mining.multiplier",
                compactNumber(effectivePower)), 0xFFAEB8FF);
        if (botaniaManaAvailable || !"0".equals(botaniaManaBuffer)) {
            drawLine(graphics, x, top + 246,
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.botania_mana",
                            compactNumber(botaniaManaBuffer)), 0xFF72E0B4);
        }

        graphics.blit(definition.texture(), left + PLANET_X, top + PLANET_Y, 0, 0,
                PLANET_SIZE, PLANET_SIZE, PLANET_SIZE, PLANET_SIZE);
        drawTierPanel(graphics, left, top);

        drawInventory(graphics, left, top);
        drawFluid(graphics, left, top);
        if (starTier == 16) {
            graphics.drawString(font,
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.custom_mass"),
                    left + 422, top + 174, 0xFFC5CDD3, false);
        }
        hoveredResource = null;
        boolean resourcePanelHovered = renderPlanetResourcePanel(
                graphics, left, top, localMouseX, localMouseY);
        graphics.pose().popPose();
        graphics.flush();
        for (net.minecraft.client.gui.components.Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
        if (hoveredResource != null) {
            renderResourceTooltip(graphics, hoveredResource, mouseX, mouseY);
        } else if (!resourcePanelHovered) {
            renderInventoryTooltip(graphics, left, top, localMouseX, localMouseY, mouseX, mouseY);
            renderFluidTooltip(graphics, left, top, localMouseX, localMouseY, mouseX, mouseY);
            renderLineTooltips(graphics, left, top, localMouseX, localMouseY, mouseX, mouseY);
        }
    }

    private boolean renderPlanetResourcePanel(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int itemCount = leftResourceCount();
        int fluidCount = rightResourceCount();
        ResourcePanelLayout normalLayout = resourcePanelLayout(left, top, itemCount, fluidCount);
        boolean overPlanet = inside(mouseX, mouseY, left + PLANET_X, top + PLANET_Y,
                PLANET_SIZE, PLANET_SIZE);
        boolean overPanel = inside(mouseX, mouseY, normalLayout.x(), normalLayout.y(),
                normalLayout.width(), normalLayout.height());
        if (!overPlanet && !overPanel && !resourceScrollDragging) return false;

        ResourcePanelLayout layout = normalLayout;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        graphics.fill(layout.x(), layout.y(), layout.x() + layout.width(), layout.y() + layout.height(),
                0xF2161B20);
        graphics.renderOutline(layout.x(), layout.y(), layout.width(), layout.height(), 0xFF62BCEB);
        PlanetType definition = PlanetType.byId(planetType);
        Component title = Component.translatable("gui.dysoncubeproject.cosmic_mining.resources",
                Component.translatable("gui.dysoncubeproject.planet." + definition.id()));
        graphics.drawString(font, title, layout.x() + 7, layout.y() + 6, 0xFF62BCEB, false);

        Component itemHeading = Component.translatable("gui.dysoncubeproject.cosmic_mining.resource_items",
                leftResourceCount());
        Component fluidHeading = rightResourceHeading();
        graphics.drawString(font, itemHeading, layout.itemX(), layout.contentY(), 0xFFC5CDD3, false);
        graphics.drawString(font, fluidHeading, layout.fluidX(), layout.contentY(), 0xFFC5CDD3, false);

        HoveredResource hovered = null;
        int gridY = layout.contentY() + 13;
        int itemStart = resourceScrollRow * layout.itemColumns();
        int fluidStart = resourceScrollRow * layout.fluidColumns();
        if (itemCount == 0) {
            graphics.drawString(font, Component.translatable("gui.dysoncubeproject.cosmic_mining.resource_empty"),
                    layout.itemX(), gridY + 4, 0xFF7F8A92, false);
        } else {
            int visibleCount = Math.min(itemCount - itemStart,
                    layout.itemColumns() * RESOURCE_VISIBLE_ROWS);
            for (int index = 0; index < visibleCount; index++) {
                int iconX = layout.itemX() + index % layout.itemColumns() * RESOURCE_ICON_CELL;
                int iconY = gridY + index / layout.itemColumns() * RESOURCE_ICON_CELL;
                drawResourceSlot(graphics, iconX, iconY);
                int resourceIndex = itemStart + index;
                if (resourceIndex < resourceItems.size()) {
                    ItemStack stack = resourceItems.get(resourceIndex);
                    DCPUiTheme.drawItemIcon(graphics, font, stack, iconX + 1, iconY + 1);
                    if (inside(mouseX, mouseY, iconX, iconY, RESOURCE_ICON_CELL, RESOURCE_ICON_CELL)) {
                        hovered = new HoveredResource(stack, null);
                    }
                } else {
                    PlanetaryLightning.Tier lightning = lightningPreview.resources()
                            .get(resourceIndex - resourceItems.size());
                    renderLightningIcon(graphics, lightning, iconX + 1, iconY + 1);
                    if (inside(mouseX, mouseY, iconX, iconY, RESOURCE_ICON_CELL, RESOURCE_ICON_CELL)) {
                        hovered = new HoveredResource(ItemStack.EMPTY, null, lightning);
                    }
                }
            }
        }

        if (fluidCount == 0) {
            graphics.drawString(font, Component.translatable("gui.dysoncubeproject.cosmic_mining.resource_empty"),
                    layout.fluidX(), gridY + 4, 0xFF7F8A92, false);
        } else {
            int visibleCount = Math.min(fluidCount - fluidStart,
                    layout.fluidColumns() * RESOURCE_VISIBLE_ROWS);
            for (int index = 0; index < visibleCount; index++) {
                int iconX = layout.fluidX() + index % layout.fluidColumns() * RESOURCE_ICON_CELL;
                int iconY = gridY + index / layout.fluidColumns() * RESOURCE_ICON_CELL;
                drawResourceSlot(graphics, iconX, iconY);
                Fluid fluid = resourceFluids.get(fluidStart + index);
                renderFluidIcon(graphics, fluid, iconX + 1, iconY + 1);
                if (inside(mouseX, mouseY, iconX, iconY, RESOURCE_ICON_CELL, RESOURCE_ICON_CELL)) {
                    hovered = new HoveredResource(ItemStack.EMPTY, fluid);
                }
            }
        }

        hoveredResource = hovered;
        if (layout.maxScrollRow() > 0) {
            graphics.fill(layout.scrollTrackX(), layout.scrollTrackY(),
                    layout.scrollTrackX() + RESOURCE_SCROLLBAR_WIDTH,
                    layout.scrollTrackY() + layout.scrollTrackHeight(), 0xFF343B43);
            int thumbColor = resourceScrollDragging
                    || inside(mouseX, mouseY, layout.scrollTrackX() - 2, layout.thumbY(),
                    RESOURCE_SCROLLBAR_WIDTH + 4, layout.thumbHeight())
                    ? 0xFFFFD45E : 0xFF62BCEB;
            graphics.fill(layout.scrollTrackX(), layout.thumbY(),
                    layout.scrollTrackX() + RESOURCE_SCROLLBAR_WIDTH,
                    layout.thumbY() + layout.thumbHeight(), thumbColor);
            graphics.renderOutline(layout.scrollTrackX(), layout.thumbY(),
                    RESOURCE_SCROLLBAR_WIDTH, layout.thumbHeight(), 0xFF11161A);
        }
        if (layout.totalRows() > RESOURCE_VISIBLE_ROWS) {
            int pageCount = Math.max(1, layout.totalRows() - RESOURCE_VISIBLE_ROWS + 1);
            graphics.drawString(font,
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.resource_scroll",
                            resourceScrollRow + 1, pageCount),
                    layout.x() + 7, layout.y() + layout.height() - 14, 0xFFFFD45E, false);
        }
        graphics.pose().popPose();
        return true;
    }

    private void renderResourceTooltip(GuiGraphics graphics, HoveredResource hovered,
                                       int mouseX, int mouseY) {
        List<Component> tooltip;
        if (hovered.lightning() != null) {
            tooltip = List.of(hovered.lightning().displayName(),
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.lightning_stored",
                            compactNumber(lightningPreview.stored(hovered.lightning()))),
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.lightning_legacy_stored",
                            compactNumber(legacyLightningInventory)),
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.lightning_output"));
        } else if (hovered.item().isEmpty()) {
            tooltip = List.of(Component.translatable(hovered.fluid().getFluidType().getDescriptionId()),
                    Component.literal(BuiltInRegistries.FLUID.getKey(hovered.fluid()).toString()));
        } else {
            tooltip = Screen.getTooltipFromItem(minecraft, hovered.item());
        }
        ResourcePanelLayout layout = resourcePanelLayout(0, 0,
                leftResourceCount(), rightResourceCount());
        TooltipPlacement.Bounds panel = new TooltipPlacement.Bounds(
                panelLeft + Math.round(layout.x() * uiScale),
                panelTop + Math.round(layout.y() * uiScale),
                Math.round(layout.width() * uiScale),
                Math.round(layout.height() * uiScale));
        int lineWidth = Math.max(80, Math.min(300, width / 2 - 16));
        List<net.minecraft.util.FormattedCharSequence> visualOrder = tooltip.stream()
                .flatMap(line -> font.split(line, lineWidth).stream()).toList();
        int estimatedWidth = visualOrder.stream().mapToInt(font::width).max().orElse(0) + 8;
        int estimatedHeight = visualOrder.size() * (font.lineHeight + 2) + 8;
        TooltipPlacement.Position estimatedPosition = TooltipPlacement.find(
                width, height, panel, estimatedWidth, estimatedHeight);
        if (estimatedPosition == null) return;
        ClientTooltipPositioner positioner = (screenWidth, screenHeight, ignoredX, ignoredY,
                                               tooltipWidth, tooltipHeight) -> {
            TooltipPlacement.Position position = TooltipPlacement.find(screenWidth, screenHeight,
                    panel, tooltipWidth, tooltipHeight);
            return position == null
                    ? new Vector2i(estimatedPosition.x(), estimatedPosition.y())
                    : new Vector2i(position.x(), position.y());
        };
        graphics.renderTooltip(font, visualOrder, positioner, mouseX, mouseY);
    }

    private ResourcePanelLayout resourcePanelLayout(int left, int top, int itemCount, int fluidCount) {
        int itemColumns = CosmicMiningHubResourceLayout.columns(
                itemCount, RESOURCE_VISIBLE_ROWS, RESOURCE_MAX_COLUMNS, RESOURCE_DEFAULT_LIMIT);
        int fluidColumns = CosmicMiningHubResourceLayout.columns(
                fluidCount, RESOURCE_VISIBLE_ROWS, RESOURCE_MAX_COLUMNS, RESOURCE_DEFAULT_LIMIT);
        int itemRows = CosmicMiningHubResourceLayout.rowCount(itemCount, itemColumns);
        int fluidRows = CosmicMiningHubResourceLayout.rowCount(fluidCount, fluidColumns);
        int totalRows = Math.max(itemRows, fluidRows);
        int maxScrollRow = CosmicMiningHubResourceLayout.maxScrollRow(totalRows, RESOURCE_VISIBLE_ROWS);
        resourceScrollRow = Math.max(0, Math.min(resourceScrollRow, maxScrollRow));
        Component itemHeading = Component.translatable("gui.dysoncubeproject.cosmic_mining.resource_items",
                leftResourceCount());
        Component fluidHeading = rightResourceHeading();
        int itemWidth = Math.max(itemColumns * RESOURCE_ICON_CELL, font.width(itemHeading));
        int fluidWidth = Math.max(fluidColumns * RESOURCE_ICON_CELL, font.width(fluidHeading));
        int panelWidth = 14 + itemWidth + 10 + fluidWidth + RESOURCE_SCROLLBAR_GUTTER;
        int panelHeight = 32 + RESOURCE_VISIBLE_ROWS * RESOURCE_ICON_CELL + 13
                + (totalRows > RESOURCE_VISIBLE_ROWS ? 13 : 0);
        int planetX = left + PLANET_X;
        int planetY = top + PLANET_Y;
        int panelX = Math.max(4, Math.min(GUI_WIDTH - panelWidth - 4,
                planetX + PLANET_SIZE / 2 - panelWidth / 2));
        int below = planetY + PLANET_SIZE;
        int panelY = below + panelHeight <= GUI_HEIGHT - 4 ? below : Math.max(4, planetY - panelHeight);
        int itemX = panelX + 7;
        int contentY = panelY + 19;
        int scrollTrackY = contentY + 13;
        int scrollTrackHeight = RESOURCE_VISIBLE_ROWS * RESOURCE_ICON_CELL;
        int thumbHeight = CosmicMiningHubResourceLayout.thumbHeight(
                scrollTrackHeight, totalRows, RESOURCE_VISIBLE_ROWS);
        int scrollTrackX = panelX + panelWidth - 9;
        int thumbY = CosmicMiningHubResourceLayout.thumbY(scrollTrackY, scrollTrackHeight,
                thumbHeight, resourceScrollRow, maxScrollRow);
        return new ResourcePanelLayout(panelX, panelY, panelWidth, panelHeight, itemX,
                itemX + itemWidth + 10, contentY, itemColumns, fluidColumns, totalRows,
                scrollTrackX, scrollTrackY, scrollTrackHeight, thumbY, thumbHeight, maxScrollRow);
    }

    private static void drawResourceSlot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + RESOURCE_ICON_CELL, y + RESOURCE_ICON_CELL, 0xFF20262D);
        graphics.renderOutline(x, y, RESOURCE_ICON_CELL, RESOURCE_ICON_CELL, 0xFF65717B);
    }

    private int leftResourceCount() {
        return resourceItems.size() + lightningPreview.resources().size();
    }

    private int rightResourceCount() {
        return resourceFluids.size();
    }

    private Component rightResourceHeading() {
        return Component.translatable("gui.dysoncubeproject.cosmic_mining.resource_fluids", resourceFluids.size());
    }

    static void renderLightningIcon(GuiGraphics graphics, PlanetaryLightning.Tier resource,
                                            int x, int y) {
        int color = resource == PlanetaryLightning.Tier.HIGH_VOLTAGE ? 0xFFFFD45E : 0xFFAE86FF;
        graphics.fill(x + 7, y + 1, x + 12, y + 4, color);
        graphics.fill(x + 5, y + 4, x + 10, y + 7, color);
        graphics.fill(x + 3, y + 7, x + 12, y + 9, color);
        graphics.fill(x + 7, y + 9, x + 11, y + 12, color);
        graphics.fill(x + 5, y + 12, x + 9, y + 15, color);
    }

    private static void renderFluidIcon(GuiGraphics graphics, Fluid fluid, int x, int y) {
        try {
            IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(fluid);
            ResourceLocation texture = extensions.getStillTexture();
            if (texture != null) {
                TextureAtlasSprite sprite = Minecraft.getInstance()
                        .getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
                int tint = extensions.getTintColor();
                float alpha = ((tint >>> 24) & 0xFF) / 255.0F;
                graphics.setColor(((tint >>> 16) & 0xFF) / 255.0F,
                        ((tint >>> 8) & 0xFF) / 255.0F, (tint & 0xFF) / 255.0F,
                        alpha == 0.0F ? 1.0F : alpha);
                graphics.blit(x, y, 0, 16, 16, sprite);
                graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                return;
            }
        } catch (RuntimeException ignored) {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        ItemStack bucket = new ItemStack(fluid.getBucket());
        if (!bucket.isEmpty()) {
            DCPUiTheme.drawItemIcon(graphics, Minecraft.getInstance().font, bucket, x, y);
        } else {
            graphics.fill(x, y, x + 16, y + 16, fluid == Fluids.LAVA ? 0xFFD96228 : 0xFF397DCE);
        }
    }

    private void drawInventory(GuiGraphics graphics, int left, int top) {
        graphics.drawString(font, Component.translatable("gui.dysoncubeproject.cosmic_mining.inventory"),
                left + SLOT_START_X, top + 174, 0xFFC5CDD3, false);
        for (int slot = 0; slot < inventory.length; slot++) {
            int slotX = left + SLOT_START_X + (slot % 3) * SLOT_SIZE;
            int slotY = top + SLOT_START_Y + (slot / 3) * SLOT_SIZE;
            graphics.fill(slotX, slotY, slotX + 18, slotY + 18, 0xFF20262D);
            graphics.renderOutline(slotX, slotY, 18, 18, 0xFF65717B);
            ItemStack stack = inventory[slot];
            if (!stack.isEmpty()) {
                DCPUiTheme.drawItemIcon(graphics, font, stack, slotX + 1, slotY + 1);
            }
        }
    }

    private void drawTierPanel(GuiGraphics graphics, int left, int top) {
        int x = left + 382;
        int y = top + 28;
        int panelWidth = 152;
        int panelHeight = 128;
        DCPUiTheme.drawCard(graphics, x, y, panelWidth, panelHeight, DCPUiTheme.BLUE);

        Component heading = Component.translatable("gui.dysoncubeproject.cosmic_mining.star_tier",
                starTier, Component.translatable("gui.dysoncubeproject.cosmic_mining.tier." + starTierId));
        DCPUiTheme.drawFitted(graphics, font, heading, x + 6, y + 8, panelWidth - 12,
                DCPUiTheme.CYAN);
        drawTierLine(graphics, x + 6, y + 30,
                starTier == 16
                        ? Component.translatable("gui.dysoncubeproject.cosmic_mining.tier_mass_unlimited",
                        compactNumber(tierMinimumMass))
                        : Component.translatable("gui.dysoncubeproject.cosmic_mining.tier_mass_range",
                        compactNumber(tierMinimumMass), compactNumber(tierMaximumMass)), 0xFFC5CDD3);
        drawTierLine(graphics, x + 6, y + 48,
                Component.translatable("gui.dysoncubeproject.cosmic_mining.tier_energy_multiplier",
                        compactNumber(tierEnergyMultiplier)), 0xFFAEB8FF);
        drawTierLine(graphics, x + 6, y + 66,
                Component.translatable("gui.dysoncubeproject.cosmic_mining.tier_energy_cost",
                        compactNumber(energyCost)), 0xFFFFB347);
        drawTierLine(graphics, x + 6, y + 88,
                Component.translatable(canChangeTier
                        ? "gui.dysoncubeproject.cosmic_mining.tier_selectable"
                        : "gui.dysoncubeproject.cosmic_mining.tier_fixed"),
                canChangeTier ? 0xFF8FDC9A : 0xFFFFB347);
    }

    private void drawTierLine(GuiGraphics graphics, int x, int y, Component text, int color) {
        DCPUiTheme.drawFitted(graphics, font, text, x, y, 140, color);
    }

    private void drawFluid(GuiGraphics graphics, int left, int top) {
        int x = left + 316;
        int y = top + 190;
        int height = 58;
        graphics.drawString(font, Component.translatable("gui.dysoncubeproject.cosmic_mining.fluid"),
                x, top + 174, 0xFFC5CDD3, false);
        graphics.fill(x, y, x + 96, y + height, 0xFF20262D);
        int filled = fluidId.isEmpty() ? 0 : height - 2;
        if (filled > 0) graphics.fill(x + 1, y + height - 1 - filled, x + 95, y + height - 1,
                fluidId.contains("lava") ? 0xFFD96228 : 0xFF397DCE);
        graphics.renderOutline(x, y, 96, height, 0xFF65717B);
        Component amount = Component.literal(compactNumber(fluidAmount) + " mB");
        graphics.drawString(font, amount, x + (96 - font.width(amount)) / 2, y + 25, 0xFFFFFFFF, true);
    }

    private void renderInventoryTooltip(GuiGraphics graphics, int left, int top,
                                        int localMouseX, int localMouseY,
                                        int tooltipMouseX, int tooltipMouseY) {
        for (int slot = 0; slot < inventory.length; slot++) {
            int slotX = left + SLOT_START_X + (slot % 3) * SLOT_SIZE;
            int slotY = top + SLOT_START_Y + (slot / 3) * SLOT_SIZE;
            ItemStack stack = inventory[slot];
            if (!stack.isEmpty() && inside(localMouseX, localMouseY, slotX, slotY, 18, 18)) {
                List<Component> tooltip = new java.util.ArrayList<>(Screen.getTooltipFromItem(minecraft, stack));
                tooltip.add(Component.translatable("gui.dysoncubeproject.cosmic_mining.tooltip.amount",
                        itemAmounts[slot]));
                graphics.renderComponentTooltip(font, tooltip, tooltipMouseX, tooltipMouseY);
                return;
            }
        }
    }

    private void renderFluidTooltip(GuiGraphics graphics, int left, int top,
                                    int localMouseX, int localMouseY,
                                    int tooltipMouseX, int tooltipMouseY) {
        int x = left + 316;
        int y = top + 190;
        int height = 58;
        if (inside(localMouseX, localMouseY, x, y, 96, height)) {
            Component fluidName = fluidId.isEmpty() ? Component.translatable("gui.dysoncubeproject.cosmic_mining.empty")
                    : Component.translatable(BuiltInRegistries.FLUID.get(new ResourceLocation(fluidId))
                    .getFluidType().getDescriptionId());
            graphics.renderComponentTooltip(font, List.of(fluidName,
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.tooltip.amount_mb", fluidAmount),
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.tooltip.fluid")),
                    tooltipMouseX, tooltipMouseY);
        }
    }

    private void renderLineTooltips(GuiGraphics graphics, int left, int top,
                                    int localMouseX, int localMouseY,
                                    int tooltipMouseX, int tooltipMouseY) {
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 28, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.target");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 42, 260,
                "gui.dysoncubeproject.cosmic_mining.tooltip.mass");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 56, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.abundance");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 70, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.status");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 92, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.energy");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 106, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.external_energy");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 120, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.energy_cost");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 190, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.zero_count");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 204, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.efficiency");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 218, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.effective_power");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 14, top + 232, 204,
                "gui.dysoncubeproject.cosmic_mining.tooltip.multiplier");
        if (botaniaManaAvailable || !"0".equals(botaniaManaBuffer)) {
            tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                    left + 14, top + 244, 204,
                    "gui.dysoncubeproject.cosmic_mining.tooltip.botania_mana");
        }
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 382, top + 28, 152,
                "gui.dysoncubeproject.cosmic_mining.tooltip.star_tier");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 382, top + 56, 152,
                "gui.dysoncubeproject.cosmic_mining.tooltip.tier_mass_range");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 382, top + 74, 152,
                "gui.dysoncubeproject.cosmic_mining.tooltip.tier_energy_multiplier");
        tooltipLine(graphics, localMouseX, localMouseY, tooltipMouseX, tooltipMouseY,
                left + 382, top + 92, 152,
                "gui.dysoncubeproject.cosmic_mining.tooltip.tier_energy_cost");
    }

    private void tooltipLine(GuiGraphics graphics, int localMouseX, int localMouseY,
                             int tooltipMouseX, int tooltipMouseY,
                             int x, int y, int width, String key) {
        if (inside(localMouseX, localMouseY, x, y, width, 12)) {
            graphics.renderComponentTooltip(font, List.of(Component.translatable(key)),
                    tooltipMouseX, tooltipMouseY);
        }
    }

    private void parseInventory(String snapshot) {
        for (int slot = 0; slot < inventory.length; slot++) {
            inventory[slot] = ItemStack.EMPTY;
            itemAmounts[slot] = "0";
        }
        String[] entries = snapshot.split(";", -1);
        for (int slot = 0; slot < inventory.length && slot < entries.length; slot++) {
            if (entries[slot].isEmpty()) continue;
            String[] fields = entries[slot].split(",", 2);
            ResourceLocation id = ResourceLocation.tryParse(fields[0]);
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
            itemAmounts[slot] = fields.length > 1 ? fields[1] : "1";
            ItemStack stack = DCPUiTheme.resolveItemStack(id);
            inventory[slot] = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        }
    }

    private void parseFluids(String snapshot) {
        fluidId = "";
        fluidAmount = "0";
        if (snapshot == null || snapshot.isEmpty()) return;
        String first = snapshot.split(";", 2)[0];
        String[] fields = first.split(",", 2);
        ResourceLocation id = ResourceLocation.tryParse(fields[0]);
        if (id != null && BuiltInRegistries.FLUID.containsKey(id)) {
            fluidId = id.toString();
            fluidAmount = fields.length > 1 ? fields[1] : "1";
        }
    }

    private static List<ItemStack> parseResourceItems(String snapshot) {
        if (snapshot == null || snapshot.isEmpty()) return List.of();
        java.util.LinkedHashMap<ResourceLocation, ItemStack> parsed = new java.util.LinkedHashMap<>();
        for (String value : snapshot.split(";")) {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id == null) continue;
            ItemStack stack = DCPUiTheme.resolveItemStack(id);
            if (!stack.isEmpty()) parsed.putIfAbsent(id, stack);
        }
        return List.copyOf(parsed.values());
    }

    private static List<Fluid> parseResourceFluids(String snapshot) {
        if (snapshot == null || snapshot.isEmpty()) return List.of();
        java.util.LinkedHashSet<Fluid> parsed = new java.util.LinkedHashSet<>();
        for (String value : snapshot.split(";")) {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id == null || !BuiltInRegistries.FLUID.containsKey(id)) continue;
            Fluid fluid = BuiltInRegistries.FLUID.get(id);
            if (fluid != Fluids.EMPTY) parsed.add(fluid);
        }
        return List.copyOf(parsed);
    }

    private static String abundance(PlanetType definition) {
        return BigDecimal.valueOf(definition.abundanceBasisPoints()).movePointLeft(4)
                .setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String compactNumber(String value) {
        return NumberUtils.getAeCompactAmount(value);
    }

    private static String nonBlankNumber(String value) {
        return value == null || value.isBlank() ? "0" : value;
    }

    private static String earthMassFromKg(String value) {
        try {
            return new BigDecimal(value).divide(EARTH_MASS_KG).stripTrailingZeros().toEngineeringString();
        } catch (ArithmeticException | NumberFormatException ignored) {
            return "1E118";
        }
    }

    private static boolean isPotentialPowerInput(String value) {
        if (value.isEmpty()) return true;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (!Character.isDigit(character) && character != '.' && character != 'e'
                    && character != 'E' && character != '+' && character != '-') return false;
        }
        return true;
    }

    private void drawLine(GuiGraphics graphics, int x, int y, Component text, int color) {
        DCPUiTheme.drawFitted(graphics, font, text, x, y, 198, color);
    }

    private double remainingProgressRatio() {
        try {
            double percent = Double.parseDouble(remainingPercent.replace("%", "").trim());
            if (!Double.isFinite(percent)) return 0.0D;
            return Math.max(0.0D, Math.min(1.0D, percent / 100.0D));
        } catch (NumberFormatException ignored) {
            return 0.0D;
        }
    }

    private int statusColor() {
        return switch (status) {
            case "running" -> 0xFF8FDC9A;
            case "output_full", "no_energy" -> 0xFFFFB347;
            case "depleted" -> 0xFFFF6B6B;
            default -> 0xFF9AA4AC;
        };
    }

    private void updateToggleLabel() {
        if (toggleButton != null) toggleButton.setMessage(Component.translatable(running
                ? "gui.dysoncubeproject.cosmic_mining.stop"
                : "gui.dysoncubeproject.cosmic_mining.start"));
    }

    private void updateNextButton() {
        if (nextButton != null) {
            nextButton.active = canSelectNext;
            nextButton.setTooltip(canSelectNext ? null : net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.next_locked")));
        }
    }

    private void updateTierButtons() {
        if (tierDownButton != null) {
            tierDownButton.active = canChangeTier && starTier > 1;
            tierDownButton.setTooltip(canChangeTier ? null : net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.tier_locked")));
        }
        if (tierUpButton != null) {
            tierUpButton.active = canChangeTier && starTier < 16;
            tierUpButton.setTooltip(canChangeTier ? null : net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("gui.dysoncubeproject.cosmic_mining.tier_locked")));
        }
    }

    private void updateCustomMassControls() {
        boolean visible = starTier == 16;
        if (customMassBox != null) {
            customMassBox.visible = visible;
            customMassBox.active = visible && canChangeTier;
            customMassBox.setTooltip(visible ? net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable(canChangeTier
                            ? "gui.dysoncubeproject.cosmic_mining.tooltip.custom_mass"
                            : "gui.dysoncubeproject.cosmic_mining.custom_mass_locked")) : null);
        }
        if (customMassButton != null) {
            customMassButton.visible = visible;
            customMassButton.active = visible && canChangeTier;
            customMassButton.setTooltip(visible && !canChangeTier
                    ? net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
                    "gui.dysoncubeproject.cosmic_mining.custom_mass_locked")) : null);
        }
    }

    private void updateEnergySourceButton() {
        if (energySourceButton == null) return;
        String[] ids = energySources == null || energySources.isBlank()
                ? new String[0] : energySources.split(";");
        int selectedIndex = java.util.Arrays.asList(ids).indexOf(energySourceId);
        if (selectedIndex < 0) selectedIndex = 0;
        Component label = ids.length == 0
                ? Component.translatable("gui.dysoncubeproject.energy_source.none")
                : Component.translatable("gui.dysoncubeproject.energy_source.named",
                        selectedIndex + 1, ids.length);
        energySourceButton.setMessage(label);
        energySourceButton.active = ids.length > 0;
        energySourceButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("gui.dysoncubeproject.energy_source.next")
                        .append(Component.literal(ids.length == 0 ? "" : "\n" + ids[selectedIndex]))));
    }

    private void openAE2Settings() {
        if (latestPacket != null) minecraft.setScreen(new CosmicMiningAE2Screen(this, latestPacket));
    }

    private void updateOreModeButton() {
        if (oreModeButton == null) return;
        String key = "gui.dysoncubeproject.cosmic_mining.ore_mode.";
        oreModeButton.setMessage(Component.translatable(key + oreMode.id()));
        oreModeButton.active = gregTechMiningAvailable || oreMode == MiningOreMode.GREGTECH;
        oreModeButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
                key + (oreModeButton.active ? oreMode.id() + "_hint" : "unavailable"))));
    }

    private void send(String action, String value, int slot) {
        long requestId = "refresh".equals(action)
                ? snapshotState.refreshRequest() : snapshotState.beginRequest();
        DysonCubeProject.sendToServer(new ServerboundCosmicMiningHubPacket(
                blockPos, action, value, slot, "", requestId));
    }

    private static boolean inside(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        updateLayout();
        int mouseLocalX = localMouseX(mouseX);
        int mouseLocalY = localMouseY(mouseY);
        ResourcePanelLayout resourceLayout = resourcePanelLayout(0, 0,
                leftResourceCount(), rightResourceCount());
        boolean overPlanet = inside(mouseLocalX, mouseLocalY, PLANET_X, PLANET_Y,
                PLANET_SIZE, PLANET_SIZE);
        boolean overPanel = inside(mouseLocalX, mouseLocalY, resourceLayout.x(), resourceLayout.y(),
                resourceLayout.width(), resourceLayout.height());
        if (button == 0 && overPanel) {
            if (resourceLayout.maxScrollRow() > 0
                    && inside(mouseLocalX, mouseLocalY, resourceLayout.scrollTrackX() - 2,
                    resourceLayout.scrollTrackY(), RESOURCE_SCROLLBAR_WIDTH + 4,
                    resourceLayout.scrollTrackHeight())) {
                boolean onThumb = inside(mouseLocalX, mouseLocalY, resourceLayout.scrollTrackX() - 2,
                        resourceLayout.thumbY(), RESOURCE_SCROLLBAR_WIDTH + 4,
                        resourceLayout.thumbHeight());
                resourceScrollDragOffset = onThumb
                        ? mouseLocalY - resourceLayout.thumbY() : resourceLayout.thumbHeight() / 2;
                resourceScrollDragging = true;
                updateResourceScrollFromMouse(mouseLocalY, resourceLayout);
            }
            return true;
        }
        for (int slot = 0; slot < inventory.length; slot++) {
            int slotX = SLOT_START_X + (slot % 3) * SLOT_SIZE;
            int slotY = SLOT_START_Y + (slot / 3) * SLOT_SIZE;
            if (inside(mouseLocalX, mouseLocalY, slotX, slotY, 18, 18)) {
                send("extract", "", slot);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (resourceScrollDragging && button == 0) {
            updateLayout();
            ResourcePanelLayout layout = resourcePanelLayout(0, 0,
                    leftResourceCount(), rightResourceCount());
            updateResourceScrollFromMouse(localMouseY(mouseY), layout);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    private void updateResourceScrollFromMouse(int mouseY, ResourcePanelLayout layout) {
        resourceScrollRow = CosmicMiningHubResourceLayout.scrollRowAt(mouseY,
                layout.scrollTrackY(), layout.scrollTrackHeight(), layout.thumbHeight(),
                resourceScrollDragOffset, layout.maxScrollRow());
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && resourceScrollDragging) {
            resourceScrollDragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void removed() {
        resourceScrollDragging = false;
        super.removed();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaY) {
        updateLayout();
        int mouseLocalX = localMouseX(mouseX);
        int mouseLocalY = localMouseY(mouseY);
        ResourcePanelLayout normalLayout = resourcePanelLayout(0, 0,
                leftResourceCount(), rightResourceCount());
        boolean overPlanet = inside(mouseLocalX, mouseLocalY, PLANET_X, PLANET_Y,
                PLANET_SIZE, PLANET_SIZE);
        boolean overPanel = inside(mouseLocalX, mouseLocalY, normalLayout.x(), normalLayout.y(),
                normalLayout.width(), normalLayout.height());
        if (deltaY != 0.0D && (overPlanet || overPanel)) {
            int maximum = normalLayout.maxScrollRow();
            resourceScrollRow = Math.max(0, Math.min(maximum,
                    resourceScrollRow + (deltaY < 0.0D ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) {
            onClose();
            return true;
        }
        if (keyCode == 257 && laserInputBox != null && laserInputBox.isFocused()) {
            send("apply", laserInputBox.getValue(), -1);
            laserInputBox.setFocused(false);
            setFocused(null);
            return true;
        }
        if (keyCode == 257 && customMassBox != null && customMassBox.isFocused()) {
            send("mass", customMassBox.getValue(), -1);
            customMassBox.setFocused(false);
            setFocused(null);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record ResourcePanelLayout(int x, int y, int width, int height, int itemX, int fluidX,
                                       int contentY, int itemColumns, int fluidColumns, int totalRows,
                                       int scrollTrackX, int scrollTrackY, int scrollTrackHeight,
                                       int thumbY, int thumbHeight, int maxScrollRow) {
    }

    private record HoveredResource(ItemStack item, Fluid fluid, PlanetaryLightning.Tier lightning) {
        private HoveredResource(ItemStack item, Fluid fluid) {
            this(item, fluid, null);
        }
    }
}

