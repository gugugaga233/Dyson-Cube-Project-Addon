package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingSmeltSettings;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2i;

public class OreProcessingHubScreen extends Screen {
    private static final int GUI_WIDTH = OreProcessingHubUiLayout.MAIN_WIDTH;
    private static final int GUI_HEIGHT = OreProcessingHubUiLayout.MAIN_HEIGHT;
    private static final int MAIN_LOWER_SHIFT = OreProcessingHubUiLayout.MAIN_LOWER_SHIFT;
    private static final int GRID_COLUMNS = OreProcessingHubUiLayout.GRID_COLUMNS;
    private static final int GRID_ROWS = OreProcessingHubUiLayout.GRID_ROWS;
    private static final int CELL_SIZE = OreProcessingHubUiLayout.CELL_SIZE;
    private static final int GRID_X = OreProcessingHubUiLayout.GRID_X;
    private static final int GRID_Y = OreProcessingHubUiLayout.GRID_Y;
    private static final String[] STAGE_NAMES = {"grinding", "washing", "smelting"};
    private static final int[] STAGE_COLORS = {0xFF5D8FA8, 0xFF5A9A96, 0xFFB88A56};
    private static final AtomicLong REPLACEMENT_QI_REQUESTS = new AtomicLong();

    private final long blockPos;
    private final OreProcessingHubNavigation navigation = new OreProcessingHubNavigation();
    private ClientboundOpenOreProcessingHubPacket latestPacket;
    private final List<ProductEntry> products = new ArrayList<>();
    private int refreshTicks;
    private int scrollRow;
    private int activeProductIndex = -1;
    private int productDetailsScroll;
    private int productIdentityScroll;
    private int statusScroll;
    private int outputHelpScroll;
    private int settingsHelpScroll;
    private int settingsRuleScroll;
    private int cellPickerHelpScroll;
    private final TextViewport productIdentityText = new TextViewport();
    private final TextViewport productQuantityText = new TextViewport();
    private final TextViewport settingsIdentityText = new TextViewport();
    private final TextViewport statusText = new TextViewport();
    private final TextViewport outputHelpText = new TextViewport();
    private final TextViewport settingsHelpText = new TextViewport();
    private final TextViewport settingsRuleText = new TextViewport();
    private final TextViewport cellPickerHelpText = new TextViewport();
    private final TextViewport[] stageLabelText = {
            new TextViewport(), new TextViewport(), new TextViewport()
    };
    private final int[] stageLabelScroll = new int[OreProcessingHubUiLayout.STAGE_COUNT];
    private String status = "no_input";
    private String processingCellItem = "";
    private boolean enabled = true;
    private long costPerOre = 12_000L;
    private int connectedInputs;
    private String pendingOre = "0";
    private String lastProcessed = "0";
    private String totalProcessed = "0";
    private String storedProducts = "0";
    private String availableEnergy = "0";
    private String lastEnergyCost = "0";
    private String parallelCapacity = "1";
    private String outputMultiplier = "1";
    private String energyCostPerOre = "0";
    private boolean energyBelowOneFe;
    private String energyUnitsPerFe = "0";
    private String parallelUpgradeLevel = "0";
    private String outputUpgradeLevel = "0";
    private String energyUpgradeLevel = "0";
    private String remainingQi = "0";
    private String purchasedReplacementQiPoints = "0";
    private String remainingReplacementQiPoints = "0";
    private String nextReplacementQiPointCost = "0";
    private boolean replacementQiPointAffordable;
    private final SnapshotReturnTracker replacementQiPurchase = new SnapshotReturnTracker();
    private int replacementQiPurchasePendingTicks;
    private String replacementQiPointsBeforePurchase;
    private boolean ae2OutputEnabled;
    private boolean ae2TargetConnected;
    private final Map<ResourceLocation, ExportRule> exportRules = new LinkedHashMap<>();
    private final Map<ResourceLocation, SmeltRule> smeltRules = new LinkedHashMap<>();
    private final List<ResourceLocation> exportItems = new ArrayList<>();
    private final List<ResourceLocation> smeltableInputs = new ArrayList<>();
    private final List<ResourceLocation> smeltItems = new ArrayList<>();
    private boolean smeltingTab;
    private ResourceLocation selectedExportItem;
    private int selectedItemIdentityScroll;
    private int exportScroll;
    private EditBox exportSearch;
    private EditBox exportLimit;
    private EditBox smeltTag;
    private boolean bulkSmelting;
    private boolean bulkSmeltTagScope;
    private int bulkSmeltMode = 1;
    private int smeltBulkChanged = -1;
    private List<Component> settingsTooltip = List.of();
    private int viewportWidth;
    private int viewportHeight;
    private int panelLeft;
    private int panelTop;
    private float uiScale = 1.0F;

    public OreProcessingHubScreen(long blockPos) {
        super(Component.translatable("gui.dysoncubeproject.ore_processing.title"));
        this.blockPos = blockPos;
        this.smeltingTab = true;
    }

    void openSmeltingSettings() {
        setExportSettingsOpen(true);
    }

    public long getBlockPos() {
        return blockPos;
    }

    public void updateData(ClientboundOpenOreProcessingHubPacket packet) {
        ProductEntry previousProduct = activeProduct();
        ResourceLocation previousProductId = previousProduct == null ? null
                : BuiltInRegistries.ITEM.getKey(previousProduct.stack().getItem());
        latestPacket = packet;
        if (packet.smeltBulkChanged >= 0) smeltBulkChanged = packet.smeltBulkChanged;
        status = packet.status;
        processingCellItem = packet.processingCellItem == null ? "" : packet.processingCellItem;
        enabled = packet.enabled;
        costPerOre = packet.costPerOre;
        connectedInputs = packet.connectedInputs;
        pendingOre = packet.pendingOre;
        lastProcessed = packet.lastProcessed;
        totalProcessed = packet.totalProcessed;
        storedProducts = packet.storedProducts;
        availableEnergy = packet.availableEnergy;
        lastEnergyCost = packet.lastEnergyCost;
        parallelCapacity = packet.parallelCapacity;
        outputMultiplier = packet.outputMultiplier;
        energyCostPerOre = packet.energyCostPerOre;
        energyBelowOneFe = packet.energyBelowOneFe;
        energyUnitsPerFe = packet.energyUnitsPerFe;
        parallelUpgradeLevel = packet.parallelUpgradeLevel;
        outputUpgradeLevel = packet.outputUpgradeLevel;
        energyUpgradeLevel = packet.energyUpgradeLevel;
        remainingQi = packet.remainingQi;
        purchasedReplacementQiPoints = packet.purchasedReplacementQiPoints;
        remainingReplacementQiPoints = packet.remainingReplacementQiPoints;
        nextReplacementQiPointCost = packet.nextReplacementQiPointCost;
        replacementQiPointAffordable = packet.replacementQiPointAffordable;
        boolean purchaseAcknowledged = replacementQiPurchase.acknowledge(packet.requestId);
        if (!purchaseAcknowledged && replacementQiPurchase.isPending()
                && !java.util.Objects.equals(replacementQiPointsBeforePurchase,
                packet.purchasedReplacementQiPoints)) {
            purchaseAcknowledged = replacementQiPurchase.acknowledge(
                    replacementQiPurchase.currentRequestId());
        }
        if (purchaseAcknowledged) {
            replacementQiPurchasePendingTicks = 0;
            replacementQiPointsBeforePurchase = null;
        }
        ae2OutputEnabled = packet.ae2OutputEnabled;
        ae2TargetConnected = packet.ae2TargetConnected;
        exportRules.clear();
        if (packet.ae2Rules != null && !packet.ae2Rules.isEmpty()) {
            for (String encoded : packet.ae2Rules.split(";")) {
                String[] parts = encoded.split(",", -1);
                if (parts.length != 4) continue;
                ResourceLocation id = ResourceLocation.tryParse(parts[0]);
                if (id != null) exportRules.put(id,
                        new ExportRule(Boolean.parseBoolean(parts[1]), parts[2], parts[3]));
            }
        }
        smeltableInputs.clear();
        if (packet.smeltableInputs != null && !packet.smeltableInputs.isBlank()) {
            for (String encoded : packet.smeltableInputs.split(";")) {
                ResourceLocation id = ResourceLocation.tryParse(encoded);
                if (id != null && !smeltableInputs.contains(id)) smeltableInputs.add(id);
            }
        }
        smeltRules.clear();
        if (packet.smeltRules != null && !packet.smeltRules.isEmpty()) {
            for (String encoded : packet.smeltRules.split(";")) {
                String[] parts = encoded.split(",", -1);
                if (parts.length != 4) continue;
                ResourceLocation id = ResourceLocation.tryParse(parts[0]);
                if (id == null) continue;
                try {
                    if (OreProcessingSmeltSettings.Mode.valueOf(parts[1]) != null) {
                        smeltRules.put(id, new SmeltRule(parts[1], parts[2], parts[3]));
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
        products.clear();
        if (!packet.inventory.isEmpty()) {
            for (String encoded : packet.inventory.split(";")) {
                String[] parts = encoded.split(",", 3);
                if (parts.length != 3) continue;
                ResourceLocation id = ResourceLocation.tryParse(parts[0]);
                if (id == null) continue;
                ItemStack stack = DCPUiTheme.resolveItemStack(id);
                if (!stack.isEmpty()) products.add(new ProductEntry(stack, parts[1], parts[2]));
            }
        }
        clampScroll();
        activeProductIndex = -1;
        if (previousProductId != null) {
            for (int index = 0; index < products.size(); index++) {
                if (previousProductId.equals(BuiltInRegistries.ITEM.getKey(products.get(index).stack().getItem()))) {
                    activeProductIndex = index;
                    break;
                }
            }
        }
        if (activeProductIndex < 0) {
            productDetailsScroll = 0;
            productIdentityScroll = 0;
        }
        rebuildExportItems();
    }

    @Override
    protected void init() {
        String search = exportSearch == null ? "" : exportSearch.getValue();
        String limit = exportLimit == null ? smeltRule(selectedExportItem).limit() : exportLimit.getValue();
        exportSearch = new EditBox(font, 0, 0, OreProcessingHubUiLayout.SETTINGS_ROW_WIDTH, 18,
                exportText("search"));
        exportSearch.setMaxLength(128);
        exportSearch.setHint(exportText("search"));
        exportSearch.setValue(search);
        exportSearch.setResponder(value -> {
            exportScroll = 0;
            rebuildExportItems();
        });
        addRenderableWidget(exportSearch);
        exportLimit = new EditBox(font, 0, 0, 208, 18, exportText("limit_label"));
        exportLimit.setMaxLength(OreProcessingExportSettings.MAX_AMOUNT_DIGITS);
        exportLimit.setFilter(value -> value.matches("[0-9eE+\\-.]*"));
        exportLimit.setHint(exportText("unlimited"));
        exportLimit.setValue(limit);
        addRenderableWidget(exportLimit);
        String tag = smeltTag == null ? "c:ores" : smeltTag.getValue();
        smeltTag = new EditBox(font, 0, 0, OreProcessingHubUiLayout.SETTINGS_DETAIL_WIDTH,
                18, exportText("smelt_tag"));
        smeltTag.setMaxLength(256);
        smeltTag.setHint(Component.literal("c:ores"));
        smeltTag.setValue(tag);
        smeltTag.setResponder(value -> smeltBulkChanged = -1);
        exportLimit.setResponder(value -> smeltBulkChanged = -1);
        addRenderableWidget(smeltTag);
        setFocused(null);
        updateLayout();
    }

    @Override
    public void tick() {
        super.tick();
        if (++refreshTicks >= 20) {
            refreshTicks = 0;
            send("refresh", -1);
        }
        if (replacementQiPurchase.isPending() && ++replacementQiPurchasePendingTicks >= 40) {
            replacementQiPurchase.acknowledge(replacementQiPurchase.currentRequestId());
            replacementQiPurchasePendingTicks = 0;
            replacementQiPointsBeforePurchase = null;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, viewportWidth, viewportHeight);
        int localMouseX = localMouseX(mouseX);
        int localMouseY = localMouseY(mouseY);
        settingsTooltip = List.of();
        settingsMouseX = localMouseX;
        settingsMouseY = localMouseY;
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(panelLeft, panelTop, 0.0F);
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        DCPUiTheme.drawPanel(graphics, 0, 0, GUI_WIDTH, GUI_HEIGHT, DCPUiTheme.CYAN);

        Component title = Component.translatable("gui.dysoncubeproject.ore_processing.title");
        DCPUiTheme.drawFitted(graphics, font, title, 18, 9,
                navigation.isSubpageOpen() ? 350 : GUI_WIDTH - 36, DCPUiTheme.CYAN);
        ProductEntry hovered = null;
        ItemStack hoveredPickerStack = ItemStack.EMPTY;
        if (navigation.isSettingsOpen()) {
            drawExportSettings(graphics, localMouseX, localMouseY);
        } else if (navigation.isProcessingCellPickerOpen()) {
            hoveredPickerStack = drawProcessingCellPicker(graphics, localMouseX, localMouseY);
        } else {
            drawPipeline(graphics, 0, 0);
            drawStatus(graphics, 0, 0);
            drawProcessingCellSlot(graphics, localMouseX, localMouseY);
            drawUpgrades(graphics, 0, 0);
            hovered = drawProducts(graphics, 0, 0, localMouseX, localMouseY);
            if (hovered == null && !OreProcessingHubUiLayout.insideProductDetailsInteraction(
                    localMouseX, localMouseY)) {
                activeProductIndex = -1;
            }
            ProductEntry details = activeProduct();
            if (details != null) drawProductDetails(graphics, details);
        }
        graphics.pose().popPose();
        graphics.flush();
        for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
        if (navigation.isSettingsOpen() && !settingsTooltip.isEmpty()) {
            renderTooltipOutsidePanel(graphics, settingsTooltip, mouseX, mouseY);
        } else if (navigation.isProcessingCellPickerOpen() && !hoveredPickerStack.isEmpty()) {
            renderTooltipOutsidePanel(graphics, processingCellPickerTooltip(hoveredPickerStack),
                    mouseX, mouseY);
        } else if (!navigation.isSubpageOpen() && isProcessingCellSlotHovered(localMouseX, localMouseY)) {
            renderTooltipOutsidePanel(graphics, processingCellTooltip(), mouseX, mouseY);
        } else if (!navigation.isSettingsOpen() && hovered != null) {
            List<Component> tooltip = new ArrayList<>(Screen.getTooltipFromItem(minecraft, hovered.stack()));
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(hovered.stack().getItem());
            if (id != null) tooltip.add(Component.literal(id.toString()).withStyle(ChatFormatting.DARK_GRAY));
            renderTooltipOutsidePanel(graphics, tooltip, mouseX, mouseY);
        }
    }

    private void renderTooltipOutsidePanel(GuiGraphics graphics, List<Component> tooltip,
                                           int mouseX, int mouseY) {
        if (tooltip.isEmpty()) return;
        int wrapWidth = Math.max(1, Math.min(300, width - 24));
        List<net.minecraft.util.FormattedCharSequence> visualOrder = tooltip.stream()
                .flatMap(line -> font.split(line, wrapWidth).stream()).toList();
        int tooltipWidth = visualOrder.stream().mapToInt(font::width).max().orElse(0) + 8;
        int tooltipHeight = visualOrder.size() * (font.lineHeight + 2) + 8;
        TooltipPlacement.Bounds panel = new TooltipPlacement.Bounds(panelLeft, panelTop,
                Math.round(GUI_WIDTH * uiScale), Math.round(GUI_HEIGHT * uiScale));
        TooltipPlacement.Position estimatedPosition = TooltipPlacement.find(
                width, height, panel, tooltipWidth, tooltipHeight);
        if (estimatedPosition == null) {
            graphics.renderTooltip(font, visualOrder, mouseX, mouseY);
            return;
        }
        ClientTooltipPositioner positioner = (screenWidth, screenHeight, ignoredX, ignoredY,
                                               actualWidth, actualHeight) -> {
            TooltipPlacement.Position position = TooltipPlacement.find(screenWidth, screenHeight,
                    panel, actualWidth, actualHeight);
            return position == null
                    ? new Vector2i(estimatedPosition.x(), estimatedPosition.y())
                    : new Vector2i(position.x(), position.y());
        };
        graphics.renderTooltip(font, visualOrder, positioner, mouseX, mouseY);
    }

    private void updateLayout() {
        int nextViewportWidth = DCPUiScale.guiScaledWidth(width);
        int nextViewportHeight = DCPUiScale.guiScaledHeight(height);
        float nextUiScale = DCPUiScale.fitScale(
                nextViewportWidth, nextViewportHeight, GUI_WIDTH, GUI_HEIGHT, 12);
        viewportWidth = nextViewportWidth;
        viewportHeight = nextViewportHeight;
        uiScale = nextUiScale;
        panelLeft = (viewportWidth - Math.round(GUI_WIDTH * uiScale)) / 2;
        panelTop = (viewportHeight - Math.round(GUI_HEIGHT * uiScale)) / 2;
        updateExportWidgets();
    }

    private void updateExportWidgets() {
        if (exportSearch == null || exportLimit == null || smeltTag == null) return;
        var layout = settingsLayout();
        exportSearch.visible = navigation.isSettingsOpen();
        exportLimit.visible = navigation.isSettingsOpen() && (bulkSmelting || selectedExportItem != null);
        smeltTag.visible = navigation.isSettingsOpen() && bulkSmelting && bulkSmeltTagScope;
        exportSearch.setPosition(panelLeft + Math.round(OreProcessingHubUiLayout.SETTINGS_LIST_X * uiScale),
                panelTop + Math.round(OreProcessingHubUiLayout.SETTINGS_SEARCH_Y * uiScale));
        exportSearch.setWidth(Math.max(1, Math.round(198 * uiScale)));
        exportSearch.setHeight(layout.inputPixels());
        exportLimit.setPosition(panelLeft + Math.round(OreProcessingHubUiLayout.SETTINGS_DETAIL_X * uiScale),
                panelTop + Math.round(layout.limitInputY() * uiScale));
        exportLimit.setWidth(Math.max(1, Math.round(208 * uiScale)));
        exportLimit.setHeight(layout.inputPixels());
        smeltTag.setPosition(panelLeft + Math.round(OreProcessingHubUiLayout.SETTINGS_DETAIL_X * uiScale),
                panelTop + Math.round(layout.tagInputY() * uiScale));
        smeltTag.setWidth(Math.max(1, Math.round(OreProcessingHubUiLayout.SETTINGS_DETAIL_WIDTH * uiScale)));
        smeltTag.setHeight(layout.inputPixels());
    }

    private OreProcessingHubUiLayout.SettingsLayout settingsLayout() {
        return OreProcessingHubUiLayout.settingsLayout(uiScale, font.lineHeight, bulkSmelting && bulkSmeltTagScope);
    }

    private OreProcessingHubUiLayout.ProductLayout productLayout() {
        return OreProcessingHubUiLayout.productLayout(uiScale, font.lineHeight);
    }

    private int localMouseX(double mouseX) {
        return Math.round((float) ((mouseX - panelLeft) / uiScale));
    }

    private int localMouseY(double mouseY) {
        return Math.round((float) ((mouseY - panelTop) / uiScale));
    }

    private void drawPipeline(GuiGraphics graphics, int left, int top) {
        long firstCost = costPerOre / 3;
        long secondCost = costPerOre / 3;
        long thirdCost = costPerOre - firstCost - secondCost;
        long[] costs = {firstCost, secondCost, thirdCost};
        int x = left + OreProcessingHubUiLayout.STAGE_X;
        int y = top + OreProcessingHubUiLayout.STAGE_Y;
        for (int stage = 0; stage < OreProcessingHubUiLayout.STAGE_COUNT; stage++) {
            int stageX = x + stage * OreProcessingHubUiLayout.STAGE_SPACING;
            drawStage(graphics, stageX, y, stage, costs[stage]);
            if (stage < OreProcessingHubUiLayout.STAGE_COUNT - 1) {
                drawArrow(graphics, stageX + 130, top + 52);
            }
        }
        DCPUiTheme.drawFitted(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.single_settlement"),
                left + 18, top + 88, GUI_WIDTH - 36, 0xFFAAB5BC);
    }

    private void drawStage(GuiGraphics graphics, int x, int y, int stageIndex, long cost) {
        int width = OreProcessingHubUiLayout.STAGE_WIDTH;
        int color = STAGE_COLORS[stageIndex];
        graphics.fill(x, y, x + width, y + OreProcessingHubUiLayout.STAGE_HEIGHT, 0xFF1B2328);
        graphics.renderOutline(x, y, width,
                OreProcessingHubUiLayout.STAGE_HEIGHT, color);
        Component text = Component.translatable(
                "gui.dysoncubeproject.ore_processing.stage." + STAGE_NAMES[stageIndex])
                .append("\n").append(Component.translatable(
                        "gui.dysoncubeproject.ore_processing.stage_cost", compactCost(cost))
                        .withStyle(style -> style.withColor(0xD5DCE0)));
        stageLabelScroll[stageIndex] = drawScrollableText(graphics, stageLabelText[stageIndex], text,
                x + OreProcessingHubUiLayout.STAGE_LABEL_X,
                y + OreProcessingHubUiLayout.STAGE_LABEL_Y,
                OreProcessingHubUiLayout.STAGE_LABEL_WIDTH, OreProcessingHubUiLayout.STAGE_LABEL_HEIGHT,
                stageLabelScroll[stageIndex], color);
    }

    private void drawArrow(GuiGraphics graphics, int x, int y) {
        DCPUiTheme.drawCrispString(graphics, font, Component.literal(">"), x, y, 0xFF8A979F, false);
    }

    private void drawStatus(GuiGraphics graphics, int left, int top) {
        Component state = Component.translatable("gui.dysoncubeproject.ore_processing.status." + status);
        Component content = Component.translatable("gui.dysoncubeproject.ore_processing.status", state)
                .append("\n").append(Component.translatable("gui.dysoncubeproject.ore_processing.config",
                        Component.translatable(enabled ? "options.on" : "options.off"), compactCost(costPerOre)))
                .append("\n").append(Component.translatable("gui.dysoncubeproject.ore_processing.inputs",
                        connectedInputs, pendingOre))
                .append("\n").append(Component.translatable("gui.dysoncubeproject.ore_processing.last_batch",
                        lastProcessed, lastEnergyCost))
                .append("\n").append(Component.translatable("gui.dysoncubeproject.ore_processing.energy",
                        availableEnergy, lastEnergyCost))
                .append("\n").append(exportText(ae2TargetConnected ? "local_connected" : "local_disconnected"));
        statusScroll = drawScrollableText(graphics, statusText, content,
                left + 18, top + OreProcessingHubUiLayout.STATUS_Y,
                OreProcessingHubUiLayout.STATUS_TEXT_WIDTH,
                OreProcessingHubUiLayout.STATUS_HEIGHT, statusScroll, statusColor());
    }

    private void drawProcessingCellSlot(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = OreProcessingHubUiLayout.PROCESSING_CELL_X;
        int y = OreProcessingHubUiLayout.PROCESSING_CELL_Y;
        ItemStack stack = processingCellStack();
        boolean hovered = isProcessingCellSlotHovered(mouseX, mouseY);
        graphics.fill(x, y, x + OreProcessingHubUiLayout.PROCESSING_CELL_SIZE,
                y + OreProcessingHubUiLayout.PROCESSING_CELL_SIZE, 0xFF161B20);
        graphics.renderOutline(x, y, OreProcessingHubUiLayout.PROCESSING_CELL_SIZE,
                OreProcessingHubUiLayout.PROCESSING_CELL_SIZE,
                hovered ? DCPUiTheme.CYAN : stack.isEmpty() ? 0xFF53656E : 0xFF75B894);
        DCPUiTheme.drawCrispString(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.cell.title"),
                OreProcessingHubUiLayout.PROCESSING_CELL_LABEL_X,
                OreProcessingHubUiLayout.PROCESSING_CELL_LABEL_Y, DCPUiTheme.CYAN, false);
        if (stack.isEmpty()) {
            graphics.drawCenteredString(font, "+", x + OreProcessingHubUiLayout.PROCESSING_CELL_SIZE / 2,
                    y + 16, DCPUiTheme.TEXT_MUTED);
        } else {
            DCPUiTheme.drawItemIcon(graphics, font, stack, x + 14, y + 14);
        }
    }

    private ItemStack drawProcessingCellPicker(GuiGraphics graphics, int mouseX, int mouseY) {
        drawButton(graphics, OreProcessingHubUiLayout.PICKER_BACK_X,
                OreProcessingHubUiLayout.PICKER_BACK_Y, OreProcessingHubUiLayout.PICKER_BACK_WIDTH,
                22, exportText("back"), DCPUiTheme.CYAN);
        DCPUiTheme.drawCrispString(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.cell.picker.title"),
                18, 40, DCPUiTheme.CYAN, false);
        DCPUiTheme.drawCrispString(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.cell.picker.inventory"),
                OreProcessingHubUiLayout.PICKER_GRID_X, 94, DCPUiTheme.TEXT, false);
        ItemStack hovered = ItemStack.EMPTY;
        for (int visualSlot = 0; visualSlot < OreProcessingHubUiLayout.PICKER_GRID_COLUMNS
                * OreProcessingHubUiLayout.PICKER_GRID_ROWS; visualSlot++) {
            int inventoryIndex = OreProcessingHubUiLayout.playerInventoryIndexForVisualSlot(visualSlot);
            int x = OreProcessingHubUiLayout.PICKER_GRID_X
                    + visualSlot % OreProcessingHubUiLayout.PICKER_GRID_COLUMNS
                    * OreProcessingHubUiLayout.PICKER_SLOT_SPACING;
            int y = OreProcessingHubUiLayout.PICKER_GRID_Y
                    + visualSlot / OreProcessingHubUiLayout.PICKER_GRID_COLUMNS
                    * OreProcessingHubUiLayout.PICKER_SLOT_SPACING;
            ItemStack stack = minecraft.player == null ? ItemStack.EMPTY
                    : minecraft.player.getInventory().getItem(inventoryIndex);
            boolean supported = isSupportedProcessingCell(stack);
            boolean slotHovered = inside(mouseX, mouseY, x, y,
                    OreProcessingHubUiLayout.PICKER_SLOT_SIZE,
                    OreProcessingHubUiLayout.PICKER_SLOT_SIZE);
            graphics.fill(x, y, x + OreProcessingHubUiLayout.PICKER_SLOT_SIZE,
                    y + OreProcessingHubUiLayout.PICKER_SLOT_SIZE, 0xFF161B20);
            graphics.renderOutline(x, y, OreProcessingHubUiLayout.PICKER_SLOT_SIZE,
                    OreProcessingHubUiLayout.PICKER_SLOT_SIZE,
                    supported ? slotHovered ? DCPUiTheme.CYAN : 0xFF75B894 : 0xFF465158);
            if (!stack.isEmpty()) {
                DCPUiTheme.drawItemIcon(graphics, font, stack, x + 9, y + 9);
                if (slotHovered) hovered = stack.copy();
            }
        }
        cellPickerHelpScroll = drawScrollableText(graphics, cellPickerHelpText,
                Component.translatable("gui.dysoncubeproject.ore_processing.cell.picker.help"),
                OreProcessingHubUiLayout.PICKER_HELP_X, OreProcessingHubUiLayout.PICKER_HELP_Y,
                OreProcessingHubUiLayout.PICKER_HELP_WIDTH, OreProcessingHubUiLayout.PICKER_HELP_HEIGHT,
                cellPickerHelpScroll, 0xFFAAB5BC);
        return hovered;
    }

    private List<Component> processingCellTooltip() {
        ItemStack stack = processingCellStack();
        List<Component> tooltip = new ArrayList<>();
        if (!stack.isEmpty()) tooltip.add(stack.getHoverName());
        tooltip.add(Component.translatable("gui.dysoncubeproject.ore_processing.cell.title"));
        tooltip.add(Component.translatable(stack.isEmpty()
                ? "gui.dysoncubeproject.ore_processing.cell.tooltip.empty"
                : "gui.dysoncubeproject.ore_processing.cell.tooltip.installed"));
        tooltip.add(Component.translatable("gui.dysoncubeproject.ore_processing.cell.tooltip.source"));
        tooltip.add(Component.translatable("gui.dysoncubeproject.ore_processing.cell.tooltip.upgrades"));
        tooltip.add(Component.translatable("gui.dysoncubeproject.ore_processing.cell.tooltip.smelt"));
        tooltip.add(Component.translatable("gui.dysoncubeproject.ore_processing.cell.tooltip.output"));
        return tooltip;
    }

    private List<Component> processingCellPickerTooltip(ItemStack stack) {
        return List.of(stack.getHoverName(), Component.translatable(isSupportedProcessingCell(stack)
                ? "gui.dysoncubeproject.ore_processing.cell.picker.select"
                : "gui.dysoncubeproject.ore_processing.cell.picker.unsupported"));
    }

    private ItemStack processingCellStack() {
        ResourceLocation itemId = ResourceLocation.tryParse(processingCellItem);
        return OreProcessingHubUiLayout.isSupportedProcessingCell(processingCellItem)
                ? DCPUiTheme.resolveItemStack(itemId) : ItemStack.EMPTY;
    }

    private static boolean isSupportedProcessingCell(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && OreProcessingHubUiLayout.isSupportedProcessingCell(
                BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    private static boolean isProcessingCellSlotHovered(int mouseX, int mouseY) {
        return inside(mouseX, mouseY, OreProcessingHubUiLayout.PROCESSING_CELL_X,
                OreProcessingHubUiLayout.PROCESSING_CELL_Y,
                OreProcessingHubUiLayout.PROCESSING_CELL_SIZE,
                OreProcessingHubUiLayout.PROCESSING_CELL_SIZE);
    }

    private int drawWrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(text, width);
        int lineHeight = font.lineHeight + 1;
        for (int index = 0; index < lines.size(); index++) {
            graphics.drawString(font, lines.get(index), x, y + index * lineHeight, color, false);
        }
        return Math.max(1, lines.size()) * lineHeight;
    }

    private void drawUpgrades(GuiGraphics graphics, int left, int top) {
        DCPUiTheme.drawFitted(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.replacement.status",
                        remainingQi, NumberUtils.getAeCompactAmount(remainingReplacementQiPoints),
                        NumberUtils.getAeCompactAmount(purchasedReplacementQiPoints)),
                left + 18, top + 157 + MAIN_LOWER_SHIFT, GUI_WIDTH - 36, 0xFFB9A5D8);
        boolean canUpgrade = !"0".equals(remainingQi)
                || !"0".equals(remainingReplacementQiPoints);
        drawUpgradeButton(graphics, left + 18, top + 173 + MAIN_LOWER_SHIFT, "parallel", parallelUpgradeLevel,
                Component.translatable("gui.dysoncubeproject.ore_processing.upgrade.parallel.actual",
                        parallelCapacity),
                canUpgrade, 0xFF58A6A0);
        drawUpgradeButton(graphics, left + 164, top + 173 + MAIN_LOWER_SHIFT, "output", outputUpgradeLevel,
                Component.translatable("gui.dysoncubeproject.ore_processing.upgrade.output.actual",
                        outputMultiplier),
                canUpgrade, 0xFF9C83C7);
        drawUpgradeButton(graphics, left + 310, top + 173 + MAIN_LOWER_SHIFT, "energy", energyUpgradeLevel,
                energyActualText(),
                canUpgrade, 0xFFD09A59);
        drawButton(graphics, left + 18, top + 218 + MAIN_LOWER_SHIFT, 210, 20,
                Component.translatable("gui.dysoncubeproject.ore_processing.allocate.evenly"),
                0xFF58A6A0);
        drawButton(graphics, left + 238, top + 218 + MAIN_LOWER_SHIFT, 214, 20,
                Component.translatable("gui.dysoncubeproject.ore_processing.allocate.smart"),
                0xFF9C83C7);
        drawButton(graphics, left + 18, top + 240 + MAIN_LOWER_SHIFT, 136, 20,
                Component.translatable("gui.dysoncubeproject.ore_processing.allocate.max.parallel"),
                0xFF58A6A0);
        drawButton(graphics, left + 164, top + 240 + MAIN_LOWER_SHIFT, 142, 20,
                Component.translatable("gui.dysoncubeproject.ore_processing.allocate.max.output"),
                0xFF9C83C7);
        drawButton(graphics, left + 316, top + 240 + MAIN_LOWER_SHIFT, 136, 20,
                Component.translatable("gui.dysoncubeproject.ore_processing.allocate.max.energy"),
                0xFFD09A59);
        drawReplacementQiButton(graphics, left + OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_X,
                top + OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_Y);
    }

    private void drawReplacementQiButton(GuiGraphics graphics, int x, int y) {
        boolean canBuy = replacementQiPointAffordable && !replacementQiPurchase.isPending();
        int accent = canBuy ? DCPUiTheme.CYAN : 0xFF465158;
        graphics.fill(x, y, x + OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_WIDTH,
                y + OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_HEIGHT,
                canBuy ? 0xFF20292F : 0xFF171D21);
        graphics.renderOutline(x, y, OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_WIDTH,
                OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_HEIGHT, accent);
        DCPUiTheme.drawFitted(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.replacement.buy",
                        nextReplacementQiPointCost),
                x + 6, y + 5, OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_WIDTH - 12,
                canBuy ? DCPUiTheme.TEXT : DCPUiTheme.TEXT_MUTED);
    }

    private void drawUpgradeButton(GuiGraphics graphics, int x, int y, String upgrade,
                                   String level, Component actual, boolean enabled, int accent) {
        int background = enabled ? 0xFF20292F : 0xFF171D21;
        graphics.fill(x, y, x + 142, y + 34, background);
        graphics.renderOutline(x, y, 142, 34, enabled ? accent : 0xFF465158);
        DCPUiTheme.drawFitted(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.upgrade." + upgrade,
                        NumberUtils.getAeCompactAmount(level)),
                x + 5, y + 4, 132, enabled ? accent : 0xFF7A858A);
        DCPUiTheme.drawFitted(graphics, font, actual, x + 5, y + 20, 132,
                enabled ? 0xFFD5DCE0 : 0xFF7A858A);
    }

    private Component energyActualText() {
        return Component.translatable(energyBelowOneFe
                ? "gui.dysoncubeproject.ore_processing.upgrade.energy.actual.per_fe"
                : "gui.dysoncubeproject.ore_processing.upgrade.energy.actual",
                energyBelowOneFe ? energyUnitsPerFe : energyCostPerOre);
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int width, int height,
                            Component label, int accent) {
        graphics.fill(x, y, x + width, y + height, 0xFF20292F);
        graphics.renderOutline(x, y, width, height, accent);
        DCPUiTheme.drawFitted(graphics, font, label, x + 5, y + 6,
                width - 10, accent);
    }

    private ProductEntry drawProducts(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        var layout = productLayout();
        DCPUiTheme.drawFitted(graphics, font,
                Component.translatable("gui.dysoncubeproject.ore_processing.products",
                        storedProducts, totalProcessed),
                left + GRID_X, top + OreProcessingHubUiLayout.PRODUCT_SUMMARY_Y,
                GUI_WIDTH - GRID_X * 2, 0xFF8BC4C0);
        int start = scrollRow * GRID_COLUMNS;
        ProductEntry hovered = null;
        for (int visible = 0; visible < GRID_COLUMNS * GRID_ROWS; visible++) {
            int x = left + GRID_X + visible % GRID_COLUMNS * CELL_SIZE;
            int y = top + GRID_Y + visible / GRID_COLUMNS * CELL_SIZE;
            graphics.fill(x, y, x + 22, y + 22, 0xFF20292F);
            graphics.renderOutline(x, y, 22, 22, 0xFF53656E);
            int index = start + visible;
            if (index >= products.size()) continue;
            ProductEntry entry = products.get(index);
            DCPUiTheme.drawItemIcon(graphics, font, entry.stack(), x + 3, y + 3);
            drawAmount(graphics, entry.compact(), x, y);
            if (inside(mouseX, mouseY, x, y, 22, 22)) {
                hovered = entry;
                if (activeProductIndex != index) {
                    productDetailsScroll = 0;
                    productIdentityScroll = 0;
                }
                activeProductIndex = index;
            }
        }
        int maxRows = Math.max(1, (products.size() + GRID_COLUMNS - 1) / GRID_COLUMNS);
        if (hovered == null && activeProduct() == null) {
            DCPUiTheme.drawFitted(graphics, font,
                    Component.translatable("gui.dysoncubeproject.ore_processing.page",
                            Math.min(scrollRow + 1, maxRows), maxRows),
                    left + 218, top + layout.pageY(), 230, 0xFF89969D);
            outputHelpScroll = drawScrollableText(graphics, outputHelpText,
                    Component.translatable("gui.dysoncubeproject.ore_processing.output_help"),
                    left + 218, top + layout.helpY(), 230, layout.helpHeight(),
                    outputHelpScroll, 0xFFAAB5BC);
        }
        drawButton(graphics, left + OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_X,
                top + OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_Y,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_WIDTH,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_HEIGHT,
                exportText("smelt_settings"), DCPUiTheme.CYAN);
        return hovered;
    }

    private void drawProductDetails(GuiGraphics graphics, ProductEntry entry) {
        var layout = productLayout();
        int left = OreProcessingHubUiLayout.DETAIL_X;
        int top = OreProcessingHubUiLayout.DETAIL_Y;
        int panelWidth = OreProcessingHubUiLayout.DETAIL_WIDTH;
        int panelHeight = OreProcessingHubUiLayout.DETAIL_HEIGHT;
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xFF161B20);
        graphics.renderOutline(left, top, panelWidth, panelHeight, DCPUiTheme.CYAN);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(entry.stack().getItem());
        if (id != null) {
            productIdentityScroll = drawScrollableText(graphics, productIdentityText, itemIdentity(entry.stack(), id),
                    left + 7, layout.identityY(), panelWidth - 14, layout.identityHeight(),
                    productIdentityScroll, DCPUiTheme.CYAN);
        }

        productDetailsScroll = drawScrollableText(graphics, productQuantityText,
                Component.translatable("gui.dysoncubeproject.ore_processing.exact_full")
                        .append(Component.literal(entry.exact())),
                left + 7, layout.quantityY(), panelWidth - 14, layout.quantityHeight(),
                productDetailsScroll, 0xFFE8F0F3);
    }

    private void drawExportSettings(GuiGraphics graphics, int mouseX, int mouseY) {
        var layout = settingsLayout();
        drawButton(graphics, OreProcessingHubUiLayout.SETTINGS_BACK_X,
                OreProcessingHubUiLayout.SETTINGS_BACK_Y, OreProcessingHubUiLayout.SETTINGS_BACK_WIDTH,
                22, exportText("back"), DCPUiTheme.CYAN);
        DCPUiTheme.drawFitted(graphics, font, exportText("smelt_settings_title"),
                18, 30, 434, DCPUiTheme.CYAN);
        drawButton(graphics, OreProcessingHubUiLayout.SETTINGS_BULK_ALL_X,
                OreProcessingHubUiLayout.SETTINGS_BULK_Y, OreProcessingHubUiLayout.SETTINGS_BULK_ALL_WIDTH,
                layout.controlHeight(), exportText("smelt_bulk_all"),
                bulkSmelting && !bulkSmeltTagScope ? DCPUiTheme.CYAN : 0xFF67727A);
        drawButton(graphics, OreProcessingHubUiLayout.SETTINGS_BULK_TAG_X,
                OreProcessingHubUiLayout.SETTINGS_BULK_Y, OreProcessingHubUiLayout.SETTINGS_BULK_TAG_WIDTH,
                layout.controlHeight(), exportText("smelt_bulk_tag"),
                bulkSmelting && bulkSmeltTagScope ? DCPUiTheme.CYAN : 0xFF67727A);
        for (int visible = 0; visible < OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS; visible++) {
            int index = exportScroll + visible;
            if (index >= smeltItems.size()) break;
            ResourceLocation id = smeltItems.get(index);
            int rowY = layout.rowY(visible);
            DCPUiTheme.drawSidebarItem(graphics, OreProcessingHubUiLayout.SETTINGS_LIST_X, rowY,
                    OreProcessingHubUiLayout.SETTINGS_ROW_WIDTH, layout.rowHeight() - 1,
                    id.equals(selectedExportItem), DCPUiTheme.CYAN);
            SmeltRule smeltRule = smeltRule(id);
            graphics.renderOutline(23, rowY + 6, 9, 9, 0xFF86B895);
            if (!"OFF".equals(smeltRule.mode())) {
                graphics.fill(25, rowY + 8, 30, rowY + 13, 0xFF86B895);
            }
            ItemStack stack = DCPUiTheme.resolveItemStack(id);
            DCPUiTheme.drawItemIcon(graphics, font, stack, 37, rowY + 6);
            drawRowName(graphics, stack.getHoverName(), 58, rowY + 3, 151,
                    layout.rowHeight() - 6, 0xFFD5DCE0);
            if (inside(mouseX, mouseY, OreProcessingHubUiLayout.SETTINGS_LIST_X, rowY,
                    OreProcessingHubUiLayout.SETTINGS_ROW_WIDTH,
                    layout.rowHeight() - 1)) {
                settingsTooltip = List.of(stack.getHoverName(), Component.literal(id.toString()));
            }
        }
        if (smeltItems.size() > OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS) {
            drawListScrollbar(graphics, OreProcessingHubUiLayout.SETTINGS_SCROLLBAR_X,
                    layout.listY(), layout.listHeight(),
                    exportScroll, smeltItems.size());
        }
        Component help = exportText("list_help", smeltItems.size()).copy().append("\n\n")
                .append(exportText(bulkSmelting ? "smelt_bulk_help" : "smelt_help"));
        settingsHelpScroll = drawScrollableText(graphics, settingsHelpText, help,
                OreProcessingHubUiLayout.SETTINGS_LIST_X, layout.helpY(),
                OreProcessingHubUiLayout.SETTINGS_ROW_WIDTH, layout.helpHeight(),
                settingsHelpScroll, 0xFFAAB5BC);
        if (!bulkSmelting && selectedExportItem == null) {
            DCPUiTheme.drawCrispWordWrap(graphics, font, exportText("smelt_select_item"),
                    OreProcessingHubUiLayout.SETTINGS_DETAIL_X, layout.identityY(),
                    OreProcessingHubUiLayout.SETTINGS_DETAIL_WIDTH, 0xFFAAB5BC);
        } else {
            drawSelectedSmeltSettings(graphics, layout);
        }
    }

    private void drawSelectedSmeltSettings(GuiGraphics graphics, OreProcessingHubUiLayout.SettingsLayout layout) {
        SmeltRule rule = bulkSmelting
                ? new SmeltRule(OreProcessingSmeltSettings.Mode.values()[bulkSmeltMode].name(), "", "0")
                : smeltRule(selectedExportItem);
        ItemStack stack = bulkSmelting ? ItemStack.EMPTY : DCPUiTheme.resolveItemStack(selectedExportItem);
        Component identity = bulkSmelting
                ? bulkSmeltTagScope ? exportText("smelt_bulk_tag_scope", smeltTag.getValue())
                        : exportText("smelt_bulk_all_scope")
                : itemIdentity(stack, selectedExportItem);
        selectedItemIdentityScroll = drawScrollableText(graphics, settingsIdentityText,
                identity, OreProcessingHubUiLayout.SETTINGS_DETAIL_X,
                layout.identityY(), OreProcessingHubUiLayout.SETTINGS_DETAIL_WIDTH,
                layout.identityHeight(),
                selectedItemIdentityScroll, DCPUiTheme.CYAN);
        if (!bulkSmelting && inside(settingsMouseX, settingsMouseY,
                244, layout.identityY(), 208, layout.identityHeight())) {
            settingsTooltip = List.of(stack.getHoverName(), Component.literal(selectedExportItem.toString()));
        }
        Component mode = exportText("smelt_mode." + rule.mode().toLowerCase(java.util.Locale.ROOT));
        drawButton(graphics, 244, layout.modeY(), 208, layout.controlHeight(), mode,
                "OFF".equals(rule.mode()) ? 0xFF67727A : DCPUiTheme.CYAN);
        drawWrapped(graphics, exportText("smelt_limit_label"), 244, layout.limitLabelY(), 208, 0xFFB7C2C7);
        drawButton(graphics, 244, layout.saveY(), bulkSmelting ? 208 : 100,
                layout.controlHeight(), exportText(bulkSmelting ? "smelt_bulk_apply" : "save"), DCPUiTheme.CYAN);
        Component details;
        if (bulkSmelting) {
            details = exportText("smelt_bulk_per_item").copy().append("\n\n")
                    .append(exportText("smelt_limit_help"));
            if (smeltBulkChanged >= 0) {
                details = exportText(smeltBulkChanged > 0 ? "smelt_bulk_applied" : "smelt_bulk_failed",
                        smeltBulkChanged).copy()
                        .withStyle(smeltBulkChanged > 0 ? ChatFormatting.GREEN : ChatFormatting.RED)
                        .append("\n\n").append(details);
            }
        } else {
            drawButton(graphics, 350, layout.saveY(), 102, layout.controlHeight(),
                    exportText("reset"), 0xFFC09B62);
            details = exportText("smelt_processed", NumberUtils.getAeCompactAmount(rule.processed()))
                    .copy().append("\n").append(exportText("smelt_limit", rule.limit().isEmpty()
                            ? exportText("unlimited") : NumberUtils.getAeCompactAmount(rule.limit())))
                    .append("\n\n").append(exportText("smelt_limit_help"));
        }
        settingsRuleScroll = drawScrollableText(graphics, settingsRuleText, details,
                244, layout.infoY(), 208, layout.infoHeight(), settingsRuleScroll, 0xFF8BC4C0);
    }

    private int settingsMouseX;
    private int settingsMouseY;

    private void drawListScrollbar(GuiGraphics graphics, int x, int y, int height,
                                   int offset, int itemCount) {
        graphics.fill(x, y, x + 3, y + height, 0xFF29353D);
        int visibleRows = OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS;
        int thumbHeight = Math.max(18, height * visibleRows / itemCount);
        int travel = height - thumbHeight;
        int maxOffset = Math.max(1, OreProcessingHubUiLayout.maxSettingsOffset(itemCount));
        int thumbY = y + Math.round(travel * offset / (float) maxOffset);
        graphics.fill(x, thumbY, x + 3, thumbY + thumbHeight, DCPUiTheme.CYAN);
    }

    private void drawRowName(GuiGraphics graphics, Component name, int x, int y,
                             int width, int height, int color) {
        List<net.minecraft.util.FormattedCharSequence> lines = splitForUi(name, width);
        int lineHeight = crispLineHeight();
        int visibleLines = Math.max(1, height / lineHeight);
        enablePanelScissor(graphics, x, y, width, height);
        for (int line = 0; line < Math.min(visibleLines, lines.size()); line++) {
            DCPUiTheme.drawCrispString(graphics, font, lines.get(line), x,
                    y + line * lineHeight, color, false);
        }
        graphics.disableScissor();
    }

    private int drawScrollableText(GuiGraphics graphics, TextViewport viewport, Component text, int x, int y,
                                   int width, int height, int offset, int color) {
        List<net.minecraft.util.FormattedCharSequence> lines = viewport.lines(text, width - 5);
        int lineHeight = crispLineHeight();
        int visibleLines = Math.max(1, height / lineHeight);
        int maximum = OreProcessingHubUiLayout.maxTextScrollOffset(lines.size(), visibleLines);
        int boundedOffset = Math.max(0, Math.min(offset, maximum));
        enablePanelScissor(graphics, x, y, width, height);
        for (int visible = 0; visible < visibleLines; visible++) {
            int line = boundedOffset + visible;
            if (line >= lines.size()) break;
            DCPUiTheme.drawCrispString(graphics, font, lines.get(line), x,
                    y + visible * lineHeight, color, false);
        }
        graphics.disableScissor();
        if (lines.size() > visibleLines) {
            drawTextScrollbar(graphics, x + width - 3, y, height,
                    boundedOffset, lines.size(), visibleLines);
        }
        return boundedOffset;
    }

    private void enablePanelScissor(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.enableScissor(panelLeft + Math.round(x * uiScale),
                panelTop + Math.round(y * uiScale),
                panelLeft + Math.round((x + width) * uiScale),
                panelTop + Math.round((y + height) * uiScale));
    }

    private void drawTextScrollbar(GuiGraphics graphics, int x, int y, int height,
                                   int offset, int lineCount, int visibleLines) {
        graphics.fill(x, y, x + 2, y + height, 0xFF29353D);
        int thumbHeight = Math.max(6, height * visibleLines / lineCount);
        int travel = height - thumbHeight;
        int maxOffset = OreProcessingHubUiLayout.maxTextScrollOffset(lineCount, visibleLines);
        int thumbY = y + (maxOffset == 0 ? 0 : Math.round(travel * offset / (float) maxOffset));
        graphics.fill(x, thumbY, x + 2, thumbY + thumbHeight, DCPUiTheme.CYAN);
    }

    private List<net.minecraft.util.FormattedCharSequence> splitForUi(Component text, int width) {
        float textScale = DCPUiScale.pixelAlignedScale(1.0F);
        int scaledWidth = Math.max(1, Math.round(Math.max(1, width) * uiScale / textScale));
        return font.split(text, scaledWidth);
    }

    private int crispLineHeight() {
        float textScale = DCPUiScale.pixelAlignedScale(1.0F);
        return Math.max(1, (int) Math.ceil(font.lineHeight * textScale / uiScale));
    }

    private static Component itemIdentity(ItemStack stack, ResourceLocation id) {
        return stack.getHoverName().copy().append("\n")
                .append(Component.literal(id.toString()).withStyle(ChatFormatting.DARK_GRAY));
    }

    private void rebuildExportItems() {
        List<ResourceLocation> candidates = new ArrayList<>(exportRules.keySet());
        for (ProductEntry product : products) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(product.stack().getItem());
            if (!candidates.contains(id)) candidates.add(id);
        }
        String search = exportSearch == null ? "" : exportSearch.getValue().toLowerCase(java.util.Locale.ROOT);
        exportItems.clear();
        for (ResourceLocation id : candidates) {
            ItemStack stack = DCPUiTheme.resolveItemStack(id);
            if (!stack.isEmpty() && (id.toString().contains(search)
                    || stack.getHoverName().getString().toLowerCase(java.util.Locale.ROOT).contains(search))) {
                exportItems.add(id);
            }
        }
        smeltItems.clear();
        for (ResourceLocation id : smeltableInputs) {
            ItemStack stack = DCPUiTheme.resolveItemStack(id);
            if (!stack.isEmpty() && (id.toString().contains(search)
                    || stack.getHoverName().getString().toLowerCase(java.util.Locale.ROOT).contains(search))) {
                smeltItems.add(id);
            }
        }
        if (selectedExportItem != null
                && !(smeltingTab ? smeltItems : exportItems).contains(selectedExportItem)) {
            selectedExportItem = null;
        }
        exportScroll = Math.max(0, Math.min(exportScroll,
                OreProcessingHubUiLayout.maxSettingsOffset(
                        (smeltingTab ? smeltItems : exportItems).size())));
    }

    private ExportRule selectedRule() {
        return exportRules.getOrDefault(selectedExportItem, new ExportRule(false, "0", "0"));
    }

    private SmeltRule smeltRule(ResourceLocation id) {
        return smeltRules.getOrDefault(id, new SmeltRule("OFF", "", "0"));
    }

    private static Component exportText(String key, Object... arguments) {
        return Component.translatable("gui.dysoncubeproject.ore_processing.export." + key, arguments);
    }

    private void setExportSettingsOpen(boolean open) {
        if (open) navigation.openSettings();
        else navigation.returnToMain();
        if (open) activeProductIndex = -1;
        setFocused(null);
        if (exportSearch != null) exportSearch.setFocused(false);
        if (exportLimit != null) exportLimit.setFocused(false);
        if (smeltTag != null) smeltTag.setFocused(false);
        updateExportWidgets();
    }

    private void saveExportRule(boolean enabled) {
        if (exportLimit == null) return;
        if (bulkSmelting) {
            settingsRuleScroll = 0;
            smeltBulkChanged = -1;
            sendExport(bulkSmeltTagScope ? "set_tag_smelt_rules" : "set_all_smelt_rules", bulkSmeltMode,
                    bulkSmeltTagScope ? smeltTag.getValue() : "",
                    bulkSmeltMode == 2 ? exportLimit.getValue() : "");
        } else {
            if (selectedExportItem == null) return;
            sendExport("set_smelt_rule", smeltModeSlot(smeltRule(selectedExportItem).mode()),
                    selectedExportItem.toString(), exportLimit.getValue());
        }
        exportLimit.setFocused(false);
        smeltTag.setFocused(false);
        setFocused(null);
    }

    private void openBulkSmelting(boolean useTag) {
        if (!bulkSmelting) {
            bulkSmeltMode = selectedExportItem == null ? 1 : smeltModeSlot(smeltRule(selectedExportItem).mode());
        }
        bulkSmelting = true;
        bulkSmeltTagScope = useTag;
        selectedExportItem = null;
        selectedItemIdentityScroll = 0;
        settingsHelpScroll = 0;
        settingsRuleScroll = 0;
        smeltBulkChanged = -1;
        setFocused(null);
        exportLimit.setFocused(false);
        smeltTag.setFocused(false);
        updateExportWidgets();
    }

    private boolean clickProcessingCellPicker(int mouseX, int mouseY, int button) {
        if (button != 0) return false;
        if (inside(mouseX, mouseY, OreProcessingHubUiLayout.PICKER_BACK_X,
                OreProcessingHubUiLayout.PICKER_BACK_Y, OreProcessingHubUiLayout.PICKER_BACK_WIDTH, 22)) {
            setExportSettingsOpen(false);
            return true;
        }
        int inventoryIndex = OreProcessingHubUiLayout.playerInventoryIndexAt(mouseX, mouseY);
        if (inventoryIndex < 0 || minecraft.player == null
                || !isSupportedProcessingCell(minecraft.player.getInventory().getItem(inventoryIndex))) {
            return false;
        }
        send("insert_processing_cell", inventoryIndex);
        setExportSettingsOpen(false);
        return true;
    }

    private boolean clickExportSettings(int mouseX, int mouseY, int button) {
        if (button != 0) return false;
        var layout = settingsLayout();
        if (inside(mouseX, mouseY, OreProcessingHubUiLayout.SETTINGS_BACK_X,
                OreProcessingHubUiLayout.SETTINGS_BACK_Y, OreProcessingHubUiLayout.SETTINGS_BACK_WIDTH, 22)) {
            setExportSettingsOpen(false);
            return true;
        }
        if (inside(mouseX, mouseY, OreProcessingHubUiLayout.SETTINGS_BULK_ALL_X,
                OreProcessingHubUiLayout.SETTINGS_BULK_Y, OreProcessingHubUiLayout.SETTINGS_BULK_ALL_WIDTH,
                layout.controlHeight())) {
            openBulkSmelting(false);
            return true;
        }
        if (inside(mouseX, mouseY, OreProcessingHubUiLayout.SETTINGS_BULK_TAG_X,
                OreProcessingHubUiLayout.SETTINGS_BULK_Y, OreProcessingHubUiLayout.SETTINGS_BULK_TAG_WIDTH,
                layout.controlHeight())) {
            openBulkSmelting(true);
            return true;
        }
        if (bulkSmelting && inside(mouseX, mouseY, 244, layout.modeY(), 208, layout.controlHeight())) {
            bulkSmeltMode = (bulkSmeltMode + 1) % 3;
            smeltBulkChanged = -1;
            return true;
        }
        if (selectedExportItem != null && inside(mouseX, mouseY,
                244, layout.modeY(), 208, layout.controlHeight())) {
            int next = (smeltModeSlot(smeltRule(selectedExportItem).mode()) + 1) % 3;
            sendExport("set_smelt_rule", next, selectedExportItem.toString(),
                    next == 2 ? exportLimit.getValue() : "");
            return true;
        }
        for (int visible = 0; visible < OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS; visible++) {
            int index = exportScroll + visible;
            List<ResourceLocation> list = smeltItems;
            if (index < list.size() && inside(mouseX, mouseY,
                    OreProcessingHubUiLayout.SETTINGS_LIST_X,
                    layout.rowY(visible),
                    OreProcessingHubUiLayout.SETTINGS_ROW_WIDTH,
                    layout.rowHeight() - 1)) {
                ResourceLocation nextItem = list.get(index);
                if (!nextItem.equals(selectedExportItem)) {
                    bulkSmelting = false;
                    selectedExportItem = nextItem;
                    selectedItemIdentityScroll = 0;
                    settingsRuleScroll = 0;
                    exportLimit.setValue(smeltRule(nextItem).limit());
                    setFocused(null);
                    exportLimit.setFocused(false);
                    smeltTag.setFocused(false);
                }
                updateExportWidgets();
                if (mouseX < 35) {
                    int next = (smeltModeSlot(smeltRule(nextItem).mode()) + 1) % 3;
                    sendExport("set_smelt_rule", next, nextItem.toString(),
                            next == 2 ? exportLimit.getValue() : "");
                }
                return true;
            }
        }
        if (!bulkSmelting && selectedExportItem == null) return false;
        if (inside(mouseX, mouseY, 244, layout.saveY(),
                bulkSmelting ? 208 : 100, layout.controlHeight())) {
            saveExportRule(false);
            return true;
        }
        if (!bulkSmelting && inside(mouseX, mouseY, 350, layout.saveY(), 102, layout.controlHeight())) {
            sendExport("reset_smelt_count", -1, selectedExportItem.toString(), "");
            return true;
        }
        return false;
    }

    private void drawAmount(GuiGraphics graphics, String amount, int x, int y) {
        String display = NumberUtils.getAeCompactAmount(amount == null ? "0" : amount);
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F);
        int badgeWidth = Math.min(19, font.width(display) + 2);
        int badgeLeft = x + 22 - badgeWidth;
        graphics.fill(badgeLeft, y + 13, x + 22, y + 22, 0xC0101519);
        DCPUiTheme.drawRightFitted(graphics, font, Component.literal(display),
                x + 21, y + 13, Math.max(1, badgeWidth - 2), 0xFFFFFFFF, true);
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        updateLayout();
        int localMouseX = localMouseX(mouseX);
        int localMouseY = localMouseY(mouseY);
        if (navigation.isProcessingCellPickerOpen()) {
            return clickProcessingCellPicker(localMouseX, localMouseY, button);
        }
        if (navigation.isSettingsOpen()) {
            return clickExportSettings(localMouseX, localMouseY, button)
                    || super.mouseClicked(mouseX, mouseY, button);
        }
        if (button == 0 && isProcessingCellSlotHovered(localMouseX, localMouseY)) {
            if (!processingCellItem.isEmpty()) {
                send("take_processing_cell", -1);
            } else {
                navigation.openProcessingCellPicker();
                activeProductIndex = -1;
                setFocused(null);
                updateExportWidgets();
            }
            return true;
        }
        if (button == 0) {
            int stageIndex = OreProcessingHubUiLayout.stageIndexAt(localMouseX, localMouseY);
            if (stageIndex >= 0) {
                stageLabelScroll[stageIndex] = stageLabelText[stageIndex].nextPage(
                        stageLabelScroll[stageIndex], OreProcessingHubUiLayout.STAGE_LABEL_HEIGHT);
                return true;
            }
        }
        if (button == 0 && inside(localMouseX, localMouseY,
                OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_X,
                OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_Y,
                OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_WIDTH,
                OreProcessingHubUiLayout.REPLACEMENT_QI_BUTTON_HEIGHT)) {
            if (replacementQiPointAffordable && !replacementQiPurchase.isPending()) {
                long requestId = replacementQiPurchase.begin(REPLACEMENT_QI_REQUESTS);
                replacementQiPointsBeforePurchase = purchasedReplacementQiPoints;
                replacementQiPurchasePendingTicks = 0;
                var purchase = new ServerboundOreProcessingHubPacket(blockPos, "buy_replacement_qi", -1);
                purchase.revision = latestPacket.qiPurchaseRevision;
                purchase.requestId = requestId;
                DysonCubeProject.sendToServer(purchase);
            }
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_X,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_Y,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_WIDTH,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_HEIGHT)) {
            setExportSettingsOpen(true);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 18, 173 + MAIN_LOWER_SHIFT, 142, 34)) {
            if (hasShiftDown()) {
                send("upgrade_parallel_max", -1);
                return true;
            }
            send("upgrade_parallel", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 164, 173 + MAIN_LOWER_SHIFT, 142, 34)) {
            if (hasShiftDown()) {
                send("upgrade_output_max", -1);
                return true;
            }
            send("upgrade_output", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 310, 173 + MAIN_LOWER_SHIFT, 142, 34)) {
            if (hasShiftDown()) {
                send("upgrade_energy_max", -1);
                return true;
            }
            send("upgrade_energy", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 18, 218 + MAIN_LOWER_SHIFT, 210, 20)) {
            send("allocate_evenly", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 238, 218 + MAIN_LOWER_SHIFT, 214, 20)) {
            send("allocate_smart", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 18, 240 + MAIN_LOWER_SHIFT, 136, 20)) {
            send("upgrade_parallel_max", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 164, 240 + MAIN_LOWER_SHIFT, 142, 20)) {
            send("upgrade_output_max", -1);
            return true;
        }
        if (button == 0 && inside(localMouseX, localMouseY, 316, 240 + MAIN_LOWER_SHIFT, 136, 20)) {
            send("upgrade_energy_max", -1);
            return true;
        }
        int start = scrollRow * GRID_COLUMNS;
        for (int visible = 0; visible < GRID_COLUMNS * GRID_ROWS; visible++) {
            int x = GRID_X + visible % GRID_COLUMNS * CELL_SIZE;
            int y = GRID_Y + visible / GRID_COLUMNS * CELL_SIZE;
            int index = start + visible;
            if (index < products.size() && inside(localMouseX, localMouseY, x, y, 22, 22)) {
                send("extract", index);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaY) {
        updateLayout();
        int localMouseX = localMouseX(mouseX);
        int localMouseY = localMouseY(mouseY);
        if (navigation.isProcessingCellPickerOpen()) {
            if (inside(localMouseX, localMouseY, OreProcessingHubUiLayout.PICKER_HELP_X,
                    OreProcessingHubUiLayout.PICKER_HELP_Y, OreProcessingHubUiLayout.PICKER_HELP_WIDTH,
                    OreProcessingHubUiLayout.PICKER_HELP_HEIGHT)) {
                cellPickerHelpScroll = cellPickerHelpText.scroll(cellPickerHelpScroll, deltaY,
                        OreProcessingHubUiLayout.PICKER_HELP_HEIGHT);
                return true;
            }
            return false;
        }
        if (deltaY != 0) {
            if (!navigation.isSettingsOpen()) {
                int stageIndex = OreProcessingHubUiLayout.stageIndexAt(localMouseX, localMouseY);
                if (stageIndex >= 0) {
                    stageLabelScroll[stageIndex] = stageLabelText[stageIndex].scroll(
                            stageLabelScroll[stageIndex], deltaY,
                            OreProcessingHubUiLayout.STAGE_LABEL_HEIGHT);
                    return true;
                }
            }
            if (navigation.isSettingsOpen()) {
                var layout = settingsLayout();
                if (inside(localMouseX, localMouseY, 18, layout.helpY(),
                        OreProcessingHubUiLayout.SETTINGS_ROW_WIDTH, layout.helpHeight())) {
                    settingsHelpScroll = settingsHelpText.scroll(settingsHelpScroll, deltaY, layout.helpHeight());
                    return true;
                }
                if (inside(localMouseX, localMouseY, 244, layout.infoY(), 208, layout.infoHeight())) {
                    settingsRuleScroll = settingsRuleText.scroll(settingsRuleScroll, deltaY, layout.infoHeight());
                    return true;
                }
                if (inside(localMouseX, localMouseY,
                        OreProcessingHubUiLayout.SETTINGS_LIST_X,
                        layout.listY(),
                        OreProcessingHubUiLayout.SETTINGS_SCROLL_REGION_WIDTH,
                        layout.listHeight())) {
                    exportScroll = OreProcessingHubNavigation.scrollOffset(
                            exportScroll, deltaY, smeltItems.size(),
                            OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS);
                    return true;
                }
                if ((bulkSmelting || selectedExportItem != null) && inside(localMouseX, localMouseY,
                        OreProcessingHubUiLayout.SETTINGS_DETAIL_X, layout.identityY(),
                        OreProcessingHubUiLayout.SETTINGS_DETAIL_WIDTH, layout.identityHeight())) {
                    selectedItemIdentityScroll = settingsIdentityText.scroll(
                            selectedItemIdentityScroll, deltaY, layout.identityHeight());
                    return true;
                }
                return super.mouseScrolled(mouseX, mouseY, deltaY);
            }
            if (inside(localMouseX, localMouseY, 18, OreProcessingHubUiLayout.STATUS_Y,
                    OreProcessingHubUiLayout.STATUS_TEXT_WIDTH, OreProcessingHubUiLayout.STATUS_HEIGHT)) {
                statusScroll = statusText.scroll(statusScroll, deltaY, OreProcessingHubUiLayout.STATUS_HEIGHT);
                return true;
            }
            var layout = productLayout();
            if (activeProduct() == null && inside(localMouseX, localMouseY,
                    218, layout.helpY(), 230, layout.helpHeight())) {
                outputHelpScroll = outputHelpText.scroll(outputHelpScroll, deltaY,
                        layout.helpHeight());
                return true;
            }
            if (activeProduct() != null && inside(localMouseX, localMouseY,
                    OreProcessingHubUiLayout.DETAIL_X + 7, layout.identityY(),
                    OreProcessingHubUiLayout.DETAIL_WIDTH - 14, layout.identityHeight())) {
                productIdentityScroll = productIdentityText.scroll(productIdentityScroll, deltaY,
                        layout.identityHeight());
                return true;
            }
            boolean overProduct = productAt(localMouseX, localMouseY) != null;
            boolean overDetails = OreProcessingHubUiLayout.insideProductDetailsInteraction(
                    localMouseX, localMouseY);
            ProductEntry details = activeProduct();
            if (overDetails && details != null) {
                productDetailsScroll = productQuantityText.scroll(productDetailsScroll, deltaY,
                        layout.quantityHeight());
                return true;
            }
            if (overProduct || inside(localMouseX, localMouseY,
                    GRID_X, GRID_Y, OreProcessingHubUiLayout.gridRenderedWidth(),
                    OreProcessingHubUiLayout.gridRenderedHeight())) {
                scrollRow += deltaY > 0 ? -1 : 1;
                clampScroll();
                activeProductIndex = -1;
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, deltaY);
    }

    private ProductEntry productAt(int mouseX, int mouseY) {
        int start = scrollRow * GRID_COLUMNS;
        for (int visible = 0; visible < GRID_COLUMNS * GRID_ROWS; visible++) {
            int x = GRID_X + visible % GRID_COLUMNS * CELL_SIZE;
            int y = GRID_Y + visible / GRID_COLUMNS * CELL_SIZE;
            int index = start + visible;
            if (index < products.size() && inside(mouseX, mouseY, x, y, 22, 22)) {
                return products.get(index);
            }
        }
        return null;
    }

    private ProductEntry activeProduct() {
        return activeProductIndex >= 0 && activeProductIndex < products.size()
                ? products.get(activeProductIndex) : null;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (navigation.isSubpageOpen() && keyCode == 256) {
            onClose();
            return true;
        }
        if (navigation.isSettingsOpen() && keyCode == 257
                && exportLimit != null && (exportLimit.isFocused() || smeltTag.isFocused())) {
            saveExportRule(false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (navigation.isSubpageOpen()) setExportSettingsOpen(false);
        else super.onClose();
    }

    private void clampScroll() {
        int rows = (products.size() + GRID_COLUMNS - 1) / GRID_COLUMNS;
        scrollRow = Math.max(0, Math.min(scrollRow, Math.max(0, rows - GRID_ROWS)));
    }

    private int statusColor() {
        return switch (status) {
            case "processed" -> 0xFF7DE09A;
            case "no_energy", "disabled" -> 0xFFE06F6F;
            default -> 0xFFFFC766;
        };
    }

    private static String compactCost(long cost) {
        return NumberUtils.getAeCompactAmount(Long.toString(cost));
    }

    private void send(String action, int slot) {
        DysonCubeProject.sendToServer(
                new ServerboundOreProcessingHubPacket(blockPos, action, slot,
                        "extract".equals(action) && slot >= 0 && slot < products.size()
                                ? BuiltInRegistries.ITEM.getKey(products.get(slot).stack().getItem()).toString() : "", ""));
    }

    private void sendExport(String action, int slot, String itemId, String amount) {
        DysonCubeProject.sendToServer(
                new ServerboundOreProcessingHubPacket(blockPos, action, slot, itemId, amount));
    }

    private static int smeltModeSlot(String mode) {
        return switch (mode) {
            case "ALL" -> 1;
            case "LIMITED" -> 2;
            default -> 0;
        };
    }

    private static boolean inside(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record ProductEntry(ItemStack stack, String compact, String exact) {
    }

    private record ExportRule(boolean enabled, String limit, String transferred) {
    }

    private record SmeltRule(String mode, String limit, String processed) {
    }

    private final class TextViewport {
        private Component cachedText;
        private int cachedWidth;
        private float cachedScale;
        private List<net.minecraft.util.FormattedCharSequence> cachedLines = List.of();

        private List<net.minecraft.util.FormattedCharSequence> lines(Component text, int width) {
            if (cachedWidth != width || cachedScale != uiScale || !text.equals(cachedText)) {
                cachedText = text.copy();
                cachedWidth = width;
                cachedScale = uiScale;
                cachedLines = splitForUi(text, width);
            }
            return cachedLines;
        }

        private int scroll(int offset, double delta, int height) {
            return OreProcessingHubNavigation.scrollOffset(offset, delta, cachedLines.size(),
                    Math.max(1, height / crispLineHeight()));
        }

        private int nextPage(int offset, int height) {
            return OreProcessingHubNavigation.nextTextPageOffset(offset, cachedLines.size(),
                    Math.max(1, height / crispLineHeight()));
        }
    }
}

