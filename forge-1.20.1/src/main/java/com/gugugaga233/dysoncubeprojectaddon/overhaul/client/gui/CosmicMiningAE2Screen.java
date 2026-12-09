package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundCosmicMiningHubSnapshotPartPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightning;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Vector2i;

public final class CosmicMiningAE2Screen extends Screen {
    private static final int WIDTH = CosmicMiningAE2Layout.WIDTH;
    private static final int HEIGHT = CosmicMiningAE2Layout.HEIGHT;
    private final Screen parent;
    private final long blockPos;
    private final CosmicMiningHubSnapshotClientState snapshotState;
    private final List<ResourceLocation> itemIds = new ArrayList<>();
    private final List<ResourceLocation> processedItemIds = new ArrayList<>();
    private final List<ResourceLocation> fluidIds = new ArrayList<>();
    private final Map<ResourceLocation, Rule> itemRules = new LinkedHashMap<>();
    private final Map<ResourceLocation, Rule> processedItemRules = new LinkedHashMap<>();
    private final Map<ResourceLocation, Rule> fluidRules = new LinkedHashMap<>();
    private final List<AE2StorageCellTarget> storageCells = new ArrayList<>();
    private final CosmicMiningAE2CellPicker cellPicker = new CosmicMiningAE2CellPicker();
    private final CosmicMiningAE2ResourceList<ResourceLocation> minedList =
            new CosmicMiningAE2ResourceList<>(CosmicMiningAE2Layout.VISIBLE_ROWS);
    private final CosmicMiningAE2ResourceList<ResourceLocation> processedList =
            new CosmicMiningAE2ResourceList<>(CosmicMiningAE2Layout.VISIBLE_ROWS);
    private final CosmicMiningAE2ResourceList<ResourceLocation> fluidList =
            new CosmicMiningAE2ResourceList<>(CosmicMiningAE2Layout.VISIBLE_ROWS);
    private final Map<String, String> englishNames = new LinkedHashMap<>();
    private final Map<String, String> chineseNames = new LinkedHashMap<>();
    private ClientboundOpenCosmicMiningHubPacket packet;
    private EditBox amountBox;
    private EditBox searchBox;
    private EditBox cellSearchBox;
    private boolean amountDirty;
    private boolean syncingAmount;
    private int left;
    private int top;
    private float scale = 1.0F;
    private CosmicMiningAE2Layout.Viewport viewport;
    private SourceTab sourceTab = SourceTab.MINED_ITEMS;
    private int refreshTicks;
    private boolean choosingCell;
    private final ScrollLine instructionScroll = new ScrollLine();
    private final ScrollLine connectionScroll = new ScrollLine();
    private final ScrollLine resourceNameScroll = new ScrollLine();
    private final ScrollLine resourceIdScroll = new ScrollLine();
    private final ScrollLine cellTargetScroll = new ScrollLine();
    private final SnapshotReturnTracker returnTracker = new SnapshotReturnTracker();
    private ScrollLine draggingScroll;
    private int draggingGrabOffset;
    private boolean draggingResourceList;
    private boolean draggingResourceScrollbar;
    private int resourceScrollbarGrabOffset;
    private boolean draggingCellPicker;

    public CosmicMiningAE2Screen(Screen parent, ClientboundOpenCosmicMiningHubPacket packet) {
        super(Component.translatable("gui.dysoncubeproject.cosmic_mining.ae2.title"));
        this.parent = parent;
        this.packet = packet;
        this.blockPos = packet.blockPos;
        this.snapshotState = parent instanceof CosmicMiningHubScreen hubScreen
                ? hubScreen.getSnapshotState()
                : new CosmicMiningHubSnapshotClientState(
                        Minecraft.getInstance().level.dimension().location().toString(), blockPos);
        updateData(packet);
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
        ResourceLocation previousSelection = selected();
        this.packet = packet;
        if (parent instanceof CosmicMiningHubScreen hubScreen) hubScreen.updateData(packet);
        itemIds.clear();
        processedItemIds.clear();
        fluidIds.clear();
        addIds(itemIds, packet.resourceItems);
        addIds(itemIds, packet.minedExportItems);
        CosmicMiningLightningPreview lightning = CosmicMiningLightningPreview.parse(
                packet.resourceLightning, packet.lightningInventory);
        for (ResourceLocation id : lightning.itemRuleIds(packet.legacyLightningInventory)) {
            if (!itemIds.contains(id)) itemIds.add(id);
        }
        addIds(processedItemIds, packet.processedResourceItems);
        addIds(fluidIds, packet.resourceFluids);
        addIds(fluidIds, packet.fluidExportItems);
        itemRules.clear();
        processedItemRules.clear();
        fluidRules.clear();
        readRules(packet.ae2ItemRules, itemRules);
        readRules(packet.ae2ProcessedItemRules, processedItemRules);
        readRules(packet.ae2FluidRules, fluidRules);
        storageCells.clear();
        if (packet.ae2StorageCells != null) {
            for (String encoded : packet.ae2StorageCells.split(";")) {
                AE2StorageCellTarget target = AE2StorageCellTarget.decode(encoded);
                if (target != null) storageCells.add(target);
            }
        }
        rebuildCellPicker();
        addRuleIds(itemIds, itemRules);
        addRuleIds(processedItemIds, processedItemRules);
        addRuleIds(fluidIds, fluidRules);
        rebuildResourceLists();
        selectionChanged(previousSelection);
        if (!amountDirty) syncAmount();
        if (packet.blockPos == blockPos && returnTracker.acknowledge(packet.requestId)) {
            Minecraft.getInstance().setScreen(parent);
        }
    }

    @Override
    protected void init() {
        updateLayout();
        String draft = amountBox == null ? "" : amountBox.getValue();
        var amount = CosmicMiningAE2Layout.AMOUNT;
        amountBox = new EditBox(font, amount.x(), amount.y(), amount.width(), amount.height(), text("limit_label"));
        amountBox.setMaxLength(OreProcessingExportSettings.MAX_AMOUNT_DIGITS);
        amountBox.setFilter(value -> value.matches("[0-9eE+\\-.]*"));
        amountBox.setHint(text("unlimited"));
        amountBox.setResponder(value -> { if (!syncingAmount) amountDirty = true; });
        addRenderableWidget(amountBox);
        var search = CosmicMiningAE2Layout.SEARCH;
        searchBox = new EditBox(font, search.x(), search.y(), search.width(), search.height(), text("search"));
        searchBox.setMaxLength(128);
        searchBox.setHint(text("search"));
        searchBox.setValue(resourceList().query());
        searchBox.setResponder(this::searchChanged);
        addRenderableWidget(searchBox);
        var cellSearch = CosmicMiningAE2CellPickerLayout.SEARCH;
        cellSearchBox = new EditBox(font, cellSearch.x(), cellSearch.y(),
                cellSearch.width(), cellSearch.height(), text("search"));
        cellSearchBox.setMaxLength(128);
        cellSearchBox.setHint(text("search"));
        cellSearchBox.setResponder(cellPicker::setQuery);
        cellSearchBox.setValue(cellPicker.query());
        addRenderableWidget(cellSearchBox);
        loadSearchNames("en_us", englishNames);
        loadSearchNames("zh_cn", chineseNames);
        rebuildResourceLists();
        rebuildCellPicker();
        setFocused(null);
        if (amountDirty) {
            syncingAmount = true;
            amountBox.setValue(draft);
            syncingAmount = false;
        } else syncAmount();
    }

    private void updateLayout() {
        viewport = CosmicMiningAE2Layout.fit(width, height);
        scale = viewport.scale();
        left = viewport.left();
        top = viewport.top();
        updateWidgetLayout();
    }

    private void updateWidgetLayout() {
        if (amountBox == null || searchBox == null || cellSearchBox == null || viewport == null) return;
        positionWidget(searchBox, CosmicMiningAE2Layout.SEARCH);
        positionWidget(cellSearchBox, CosmicMiningAE2CellPickerLayout.SEARCH);
        positionWidget(amountBox, CosmicMiningAE2Layout.AMOUNT);
        searchBox.visible = !choosingCell;
        cellSearchBox.visible = choosingCell;
        amountBox.visible = !choosingCell && selected() != null;
    }

    private void positionWidget(EditBox widget, CosmicMiningAE2Layout.Bounds bounds) {
        widget.setPosition(left + Math.round(bounds.x() * scale),
                top + Math.round(bounds.y() * scale));
        widget.setWidth(Math.max(1, Math.round(bounds.width() * scale)));
        widget.setHeight(Math.max(1, Math.round(bounds.height() * scale)));
    }

    private void positionWidget(EditBox widget, CosmicMiningAE2CellPickerLayout.Bounds bounds) {
        widget.setPosition(left + Math.round(bounds.x() * scale),
                top + Math.round(bounds.y() * scale));
        widget.setWidth(Math.max(1, Math.round(bounds.width() * scale)));
        widget.setHeight(Math.max(1, Math.round(bounds.height() * scale)));
    }

    private int localX(double value) { return viewport.localX(value); }
    private int localY(double value) { return viewport.localY(value); }

    @Override
    public void tick() {
        super.tick();
        if (returnTracker.isPending()) {
            if (++refreshTicks >= 5) {
                refreshTicks = 0;
                sendReturnRefresh();
            }
            return;
        }
        if (++refreshTicks >= 20) {
            refreshTicks = 0;
            send("refresh", "", -1, "");
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, width, height);
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        DCPUiTheme.drawPanel(graphics, 0, 0, WIDTH, HEIGHT, DCPUiTheme.CYAN);
        if (choosingCell) {
            drawCellPicker(graphics);
            graphics.pose().popPose();
            updateWidgetLayout();
            for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        updateWidgetLayout();
        drawFitted(graphics, getTitle(), 14, 9, 350, DCPUiTheme.CYAN);
        drawButton(graphics, 376, 7, 70, 22, text("back"), DCPUiTheme.CYAN);
        drawScrollableLine(graphics, text("grid_label"), 14, 30, 432, 20,
                instructionScroll, DCPUiTheme.TEXT_MUTED, true);
        if (selected() != null) {
            drawScrollableLine(graphics, cellLabel(selectedRule().cellTarget()), 14, 55, 432, 22,
                    cellTargetScroll, DCPUiTheme.TEXT, true);
            drawButton(graphics, 14, 81, 158, 22, text("choose_cell"), DCPUiTheme.CYAN);
        }
        if (packet.ae2LegacyTargetConflicts > 0) {
            drawButton(graphics, 348, 82, 98, 22, text("combine_legacy"), DCPUiTheme.GOLD);
        }
        Component connection = text(packet.ae2TargetConnected
                ? "local_network_connected" : "local_network_disconnected");
        if (packet.ae2LegacyTargetConflicts > 0) {
            connection = connection.copy().append("  ").append(text(
                    "legacy_target_conflicts", packet.ae2LegacyTargetConflicts));
        }
        drawScrollableLine(graphics, connection, 14, 105, 432, 18, connectionScroll,
                packet.ae2TargetConnected ? DCPUiTheme.GREEN : DCPUiTheme.GOLD, true);
        drawButton(graphics, CosmicMiningAE2Layout.TAB_ITEMS, text("tab_items"),
                sourceTab == SourceTab.MINED_ITEMS ? DCPUiTheme.CYAN : DCPUiTheme.BORDER);
        drawButton(graphics, CosmicMiningAE2Layout.TAB_PROCESSED, text("tab_processed"),
                sourceTab == SourceTab.PROCESSED_ITEMS ? DCPUiTheme.CYAN : DCPUiTheme.BORDER);
        drawButton(graphics, CosmicMiningAE2Layout.TAB_FLUIDS, text("tab_fluids"),
                sourceTab == SourceTab.FLUIDS ? DCPUiTheme.CYAN : DCPUiTheme.BORDER);
        List<ResourceLocation> ids = resourceList().filtered();
        int scroll = resourceList().offset();
        Map<ResourceLocation, Rule> rules = selectedRules();
        drawButton(graphics, CosmicMiningAE2Layout.CLEAR, text("clear_search"), DCPUiTheme.CYAN);
        for (int index = 0; index < CosmicMiningAE2Layout.VISIBLE_ROWS && scroll + index < ids.size(); index++) {
            ResourceLocation id = ids.get(scroll + index);
            int rowY = CosmicMiningAE2Layout.rowY(index);
            DCPUiTheme.drawSidebarItem(graphics, 14, rowY, CosmicMiningAE2Layout.ROW_WIDTH, 20,
                    id.equals(selected()), DCPUiTheme.CYAN);
            Rule rule = rules.get(id);
            if (rule != null && rule.enabled()) graphics.fill(20, rowY + 7, 25, rowY + 12, DCPUiTheme.GREEN);
            drawSourceIcon(graphics, id, 30, rowY + 2);
            DCPUiTheme.drawClippedString(graphics, font, sourceName(id), 51, rowY + 4,
                    CosmicMiningAE2Layout.ROW_WIDTH - 41, 12, DCPUiTheme.TEXT);
        }
        drawResourceScrollbar(graphics);
        if (ids.isEmpty()) drawWrapped(graphics, text(resourceList().total() == 0
                ? "no_resources" : "no_results"), 18, CosmicMiningAE2Layout.LIST.y() + 8, 194, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, text("filtered_count", ids.size(), resourceList().total()),
                14, 346, 204, DCPUiTheme.TEXT_MUTED);
        drawDetails(graphics, rules);
        graphics.flush();
        graphics.pose().popPose();
        for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
        renderResourceTooltip(graphics, mouseX, mouseY);
        if (selected() != null && CosmicMiningAE2Layout.APPLY_ALL.contains(localX(mouseX), localY(mouseY))) {
            graphics.renderTooltip(font, text("apply_all_help"), mouseX, mouseY);
        }
    }

    private void drawDetails(GuiGraphics graphics, Map<ResourceLocation, Rule> rules) {
        ResourceLocation selected = selected();
        if (selected == null) {
            drawWrapped(graphics, text("select_resource"), 244, 156, 202,
                    DCPUiTheme.TEXT_MUTED);
            return;
        }
        Rule rule = rules.getOrDefault(selected, new Rule(false, "", "0", ""));
        var nameBounds = CosmicMiningAE2Layout.NAME;
        drawScrollableLine(graphics, sourceName(selected), nameBounds.x(), nameBounds.y(),
                nameBounds.width(), nameBounds.height(), resourceNameScroll, DCPUiTheme.CYAN, true);
        var idBounds = CosmicMiningAE2Layout.ID;
        drawScrollableLine(graphics, Component.literal(selected.toString()),
                idBounds.x(), idBounds.y(), idBounds.width(), idBounds.height(),
                resourceIdScroll, DCPUiTheme.TEXT_MUTED, true);
        drawButton(graphics, CosmicMiningAE2Layout.ENABLED,
                text("resource_enabled", Component.translatable(rule.enabled() ? "options.on" : "options.off")),
                rule.enabled() ? DCPUiTheme.GREEN : DCPUiTheme.BORDER);
        drawFitted(graphics, text("limit_label"), CosmicMiningAE2Layout.LIMIT_LABEL, DCPUiTheme.TEXT_MUTED);
        drawFitted(graphics, text("limit_help"), CosmicMiningAE2Layout.HELP, DCPUiTheme.TEXT_MUTED);
        drawButton(graphics, CosmicMiningAE2Layout.SAVE, text("save"), DCPUiTheme.CYAN);
        drawButton(graphics, CosmicMiningAE2Layout.RESET, text("reset"), DCPUiTheme.GOLD);
        drawButton(graphics, CosmicMiningAE2Layout.APPLY_ALL, text(sourceTab == SourceTab.FLUIDS
                ? "apply_all_fluids" : "apply_all_items"), DCPUiTheme.CYAN);
        drawFitted(graphics, text("transferred",
                NumberUtils.getAeCompactAmount(rule.transferred())), CosmicMiningAE2Layout.TRANSFERRED, DCPUiTheme.TEXT);
        drawFitted(graphics, text("remaining_limit", rule.limit().isEmpty()
                ? text("unlimited") : NumberUtils.getAeCompactAmount(rule.limit())),
                CosmicMiningAE2Layout.REMAINING, DCPUiTheme.TEXT_MUTED);
    }

    private void drawResourceScrollbar(GuiGraphics graphics) {
        var track = CosmicMiningAE2Layout.LIST_TRACK;
        int total = resourceList().filtered().size();
        int thumbHeight = CosmicMiningAE2Layout.scrollbarThumbHeight(
                track.height(), total, CosmicMiningAE2Layout.VISIBLE_ROWS);
        int thumbY = CosmicMiningAE2Layout.scrollbarThumbY(track.y(), track.height(), thumbHeight,
                resourceList().offset(), resourceList().maxOffset());
        graphics.fill(track.x(), track.y(), track.x() + track.width(), track.y() + track.height(),
                0xFF111820);
        graphics.renderOutline(track.x(), track.y(), track.width(), track.height(), DCPUiTheme.BORDER);
        graphics.fill(track.x() + 1, thumbY, track.x() + track.width() - 1,
                thumbY + thumbHeight, resourceList().maxOffset() == 0
                        ? DCPUiTheme.BORDER : DCPUiTheme.CYAN);
    }

    private void scrollResourceListFromTrack(int mouseY) {
        var track = CosmicMiningAE2Layout.LIST_TRACK;
        int thumbHeight = CosmicMiningAE2Layout.scrollbarThumbHeight(
                track.height(), resourceList().filtered().size(), CosmicMiningAE2Layout.VISIBLE_ROWS);
        int travel = Math.max(0, track.height() - thumbHeight);
        double fraction = travel == 0 ? 0.0D
                : (mouseY - track.y() - thumbHeight / 2.0D) / travel;
        resourceList().scrollToFraction(fraction);
    }

    private void renderResourceTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int localMouseX = localX(mouseX);
        int localMouseY = localY(mouseY);
        var list = CosmicMiningAE2Layout.LIST;
        if (!list.contains(localMouseX, localMouseY)) return;
        int row = (localMouseY - list.y()) / CosmicMiningAE2Layout.ROW_STEP;
        if (row < 0 || row >= CosmicMiningAE2Layout.VISIBLE_ROWS
                || localMouseY >= CosmicMiningAE2Layout.rowY(row) + 20) return;
        int index = resourceList().offset() + row;
        List<ResourceLocation> ids = resourceList().filtered();
        if (index >= ids.size()) return;

        ResourceLocation id = ids.get(index);
        int tooltipX = left + Math.round(226 * scale);
        graphics.renderComponentTooltip(font,
                List.of(sourceName(id), Component.literal(id.toString())), tooltipX, mouseY);
    }

    private void drawScrollableLine(GuiGraphics graphics, Component component, int x, int y,
                                   int width, int height, ScrollLine state, int color,
                                   boolean drawScrollbar) {
        String value = component.getString();
        int textWidth = font.width(value);
        int viewportWidth = Math.max(1, width - 10);
        state.contentWidth = textWidth;
        state.trackX = x;
        state.trackWidth = width;
        state.maximum = Math.max(0, textWidth - viewportWidth);
        state.offset = Mth.clamp(state.offset, 0, state.maximum);
        graphics.fill(x, y, x + width, y + height, 0xFF111820);
        graphics.renderOutline(x, y, width, height, DCPUiTheme.BORDER);
        DCPUiTheme.enableScissor(graphics, x + 5, y + 3, viewportWidth, height - 5);
        try {
            graphics.drawString(font, component, x + 5 - state.offset, y + 5, color, false);
        } finally {
            graphics.disableScissor();
        }
        if (!drawScrollbar) return;
        int trackY = y + height - 2;
        graphics.fill(x, trackY, x + width, trackY + 2, 0xFF29353D);
        int thumbWidth = scrollbarThumbWidth(width, textWidth, viewportWidth);
        int thumbTravel = width - thumbWidth;
        int thumbX = state.maximum == 0 ? x : x + Math.round(
                thumbTravel * (state.offset / (float) state.maximum));
        graphics.fill(thumbX, trackY, thumbX + thumbWidth, trackY + 2, DCPUiTheme.CYAN);
    }

    private int scrollbarThumbWidth(int width, int contentWidth, int viewportWidth) {
        if (contentWidth <= 0) return width;
        return Math.min(width, Math.max(14, Math.round(width * viewportWidth / (float) contentWidth)));
    }

    private CosmicMiningAE2ResourceList<ResourceLocation> resourceList() {
        return switch (sourceTab) {
            case MINED_ITEMS -> minedList;
            case PROCESSED_ITEMS -> processedList;
            case FLUIDS -> fluidList;
        };
    }

    private ResourceLocation selected() { return resourceList().selected(); }

    private void changeTab(SourceTab tab) {
        if (sourceTab == tab) return;
        sourceTab = tab;
        setFocused(null);
        amountDirty = false;
        resourceNameScroll.offset = 0;
        resourceIdScroll.offset = 0;
        cellTargetScroll.offset = 0;
        searchBox.setValue(resourceList().query());
        syncAmount();
    }

    private void searchChanged(String query) {
        ResourceLocation previous = selected();
        resourceList().setQuery(query);
        selectionChanged(previous);
    }

    private void selectionChanged(ResourceLocation previous) {
        if (Objects.equals(previous, selected())) return;
        amountDirty = false;
        resourceNameScroll.offset = 0;
        resourceIdScroll.offset = 0;
        cellTargetScroll.offset = 0;
        if (selected() == null) choosingCell = false;
        syncAmount();
    }

    private void rebuildResourceLists() {
        minedList.replace(searchEntries(itemIds, SourceTab.MINED_ITEMS));
        processedList.replace(searchEntries(processedItemIds, SourceTab.PROCESSED_ITEMS));
        fluidList.replace(searchEntries(fluidIds, SourceTab.FLUIDS));
    }

    private void rebuildCellPicker() {
        List<CosmicMiningAE2CellPicker.Entry> entries = new ArrayList<>();
        for (AE2StorageCellTarget target : storageCells) {
            ResourceLocation itemId = ResourceLocation.tryParse(target.itemId());
            ItemStack stack = DCPUiTheme.resolveItemStack(itemId);
            String descriptionId = stack.isEmpty() ? "" : stack.getDescriptionId();
            entries.add(new CosmicMiningAE2CellPicker.Entry(target,
                    stack.isEmpty() ? target.itemId() : stack.getHoverName().getString(),
                    englishNames.getOrDefault(descriptionId, ""),
                    chineseNames.getOrDefault(descriptionId, "")));
        }
        cellPicker.replace(entries);
    }

    private List<CosmicMiningAE2ResourceList.Entry<ResourceLocation>> searchEntries(
            List<ResourceLocation> ids, SourceTab tab) {
        List<CosmicMiningAE2ResourceList.Entry<ResourceLocation>> entries = new ArrayList<>();
        for (ResourceLocation id : ids) {
            String key;
            if (tab == SourceTab.FLUIDS) {
                Fluid fluid = BuiltInRegistries.FLUID.get(id);
                key = fluid == null || fluid == Fluids.EMPTY ? "" : fluid.getFluidType().getDescriptionId();
            } else if (tab == SourceTab.MINED_ITEMS && PlanetaryLightning.Tier.byId(id) != null) {
                key = PlanetaryLightning.Tier.byId(id).descriptionId();
            } else {
                ItemStack stack = DCPUiTheme.resolveItemStack(id);
                key = stack.isEmpty() ? "" : stack.getDescriptionId();
            }
            entries.add(new CosmicMiningAE2ResourceList.Entry<>(id, sourceName(id, tab).getString(),
                    englishNames.getOrDefault(key, ""), chineseNames.getOrDefault(key, "")));
        }
        return entries;
    }

    private void loadSearchNames(String language, Map<String, String> names) {
        names.clear();
        var resources = Minecraft.getInstance().getResourceManager();
        for (String namespace : resources.getNamespaces()) {
            for (var resource : resources.getResourceStack(new ResourceLocation(
                    namespace, "lang/" + language + ".json"))) {
                try (var reader = resource.openAsReader()) {
                    var translations = JsonParser.parseReader(reader).getAsJsonObject();
                    translations.entrySet().forEach(entry -> {
                        if (entry.getValue().isJsonPrimitive()) names.put(entry.getKey(), entry.getValue().getAsString());
                    });
                } catch (IOException | RuntimeException ignored) {
                }
            }
        }
    }

    private static void addRuleIds(List<ResourceLocation> ids, Map<ResourceLocation, Rule> rules) {
        for (ResourceLocation id : rules.keySet()) if (!ids.contains(id)) ids.add(id);
    }

    private void drawFitted(GuiGraphics graphics, Component label, CosmicMiningAE2Layout.Bounds bounds, int color) {
        drawFitted(graphics, label, bounds.x(), bounds.y(), bounds.width(), color);
    }

    private void drawFitted(GuiGraphics graphics, Component label, int x, int y, int width, int color) {
        String value = label.getString();
        if (font.width(value) > width) value = font.plainSubstrByWidth(value,
                Math.max(1, width - font.width("…"))) + "…";
        graphics.drawString(font, value, x, y, color, false);
    }

    private void drawWrapped(GuiGraphics graphics, Component label, int x, int y, int width, int color) {
        for (var line : font.split(label, width)) {
            graphics.drawString(font, line, x, y, color, false);
            y += font.lineHeight + 2;
        }
    }

    private Map<ResourceLocation, Rule> selectedRules() {
        return switch (sourceTab) {
            case MINED_ITEMS -> itemRules;
            case PROCESSED_ITEMS -> processedItemRules;
            case FLUIDS -> fluidRules;
        };
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int width, int height,
                            Component label, int color) {
        graphics.fill(x, y, x + width, y + height, 0xFF20292F);
        graphics.renderOutline(x, y, width, height, color);
        drawFitted(graphics, label, x + 5, y + 6, width - 10, color);
    }

    private void drawButton(GuiGraphics graphics, CosmicMiningAE2Layout.Bounds bounds, Component label, int color) {
        drawButton(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), label, color);
    }

    private void drawButton(GuiGraphics graphics, CosmicMiningAE2CellPickerLayout.Bounds bounds,
                            Component label, int color) {
        drawButton(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), label, color);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        updateLayout();
        int mx = localX(mouseX);
        int my = localY(mouseY);
        ResourceLocation selected = selected();
        if (button == 0 && inside(mx, my, 376, 7, 70, 22)) {
            if (choosingCell) {
                choosingCell = false;
                setFocused(null);
                return true;
            }
            returnToParent();
            return true;
        }
        if (choosingCell) {
            var auto = CosmicMiningAE2CellPickerLayout.AUTO;
            if (button == 0 && auto.contains(mx, my)) {
                selectCell(new CosmicMiningAE2CellPicker.Selection(
                        CosmicMiningAE2CellPicker.actionFor(resourceKind()), ""));
                return true;
            }
            var clear = CosmicMiningAE2CellPickerLayout.CLEAR;
            if (button == 0 && clear.contains(mx, my)) {
                cellSearchBox.setValue("");
                setFocused(cellSearchBox);
                cellSearchBox.setFocused(true);
                return true;
            }
            if (button == 0 && beginCellPickerDrag(mx, my)) return true;
            for (int index = 0; button == 0 && index < CosmicMiningAE2CellPicker.VISIBLE_ROWS; index++) {
                if (inside(mx, my, CosmicMiningAE2CellPickerLayout.LIST.x(),
                        CosmicMiningAE2CellPickerLayout.rowY(index),
                        CosmicMiningAE2CellPickerLayout.LIST.width(),
                        CosmicMiningAE2CellPickerLayout.ROW_HEIGHT)) {
                    CosmicMiningAE2CellPicker.Selection selection = cellPicker.selectionAt(index, resourceKind());
                    if (selection != null) selectCell(selection);
                    return true;
                }
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (button == 0 && selected != null && inside(mx, my, 14, 81, 158, 22)) {
            choosingCell = true;
            amountBox.setFocused(false);
            setFocused(cellSearchBox);
            cellSearchBox.setFocused(true);
            return true;
        }
        if (button == 0 && beginScrollbarDrag(mx, my, instructionScroll, 14, 48, 432)) return true;
        if (button == 0 && beginScrollbarDrag(mx, my, connectionScroll, 14, 121, 432)) return true;
        if (button == 0 && selected != null
                && beginScrollbarDrag(mx, my, cellTargetScroll, 14, 75, 432)) return true;
        if (button == 0 && CosmicMiningAE2Layout.LIST_TRACK.contains(mx, my)
                && resourceList().maxOffset() > 0) {
            draggingResourceList = true;
            scrollResourceListFromTrack(my);
            return true;
        }
        var nameBounds = CosmicMiningAE2Layout.NAME;
        if (button == 0 && selected != null && beginScrollbarDrag(mx, my, resourceNameScroll,
                nameBounds.x(), nameBounds.y() + nameBounds.height() - 2, nameBounds.width())) return true;
        var idBounds = CosmicMiningAE2Layout.ID;
        if (button == 0 && selected != null && beginScrollbarDrag(mx, my, resourceIdScroll,
                idBounds.x(), idBounds.y() + idBounds.height() - 2, idBounds.width())) return true;
        if (button == 0 && packet.ae2LegacyTargetConflicts > 0
                && inside(mx, my, 348, 82, 98, 22)) {
            send("ae2_combine_legacy_conflicts", "", -1, "");
            return true;
        }
        if (button == 0 && CosmicMiningAE2Layout.TAB_ITEMS.contains(mx, my)) {
            changeTab(SourceTab.MINED_ITEMS);
            return true;
        }
        if (button == 0 && CosmicMiningAE2Layout.TAB_PROCESSED.contains(mx, my)) {
            changeTab(SourceTab.PROCESSED_ITEMS);
            return true;
        }
        if (button == 0 && CosmicMiningAE2Layout.TAB_FLUIDS.contains(mx, my)) {
            changeTab(SourceTab.FLUIDS);
            return true;
        }
        if (button == 0) {
            if (CosmicMiningAE2Layout.CLEAR.contains(mx, my)) {
                searchBox.setValue("");
                setFocused(searchBox);
                searchBox.setFocused(true);
                return true;
            }
            List<ResourceLocation> ids = resourceList().filtered();
            int scroll = resourceList().offset();
            for (int index = 0; index < CosmicMiningAE2Layout.VISIBLE_ROWS && scroll + index < ids.size(); index++) {
                if (inside(mx, my, 14, CosmicMiningAE2Layout.rowY(index), 204, 20)) {
                    resourceList().select(ids.get(scroll + index));
                    selectionChanged(selected);
                    return true;
                }
            }
            if (selected != null && CosmicMiningAE2Layout.ENABLED.contains(mx, my)) {
                Rule rule = selectedRule();
                saveRule(!rule.enabled());
                return true;
            }
            if (selected != null && CosmicMiningAE2Layout.SAVE.contains(mx, my)) {
                saveRule(selectedRule().enabled());
                return true;
            }
            if (selected != null && CosmicMiningAE2Layout.APPLY_ALL.contains(mx, my)) {
                if (validInput()) send(sourceTab == SourceTab.FLUIDS ? "ae2_all_fluid_rules" : "ae2_all_item_rules",
                        "", selectedRule().enabled() ? 1 : 0, amountBox.getValue());
                return true;
            }
            if (selected != null && CosmicMiningAE2Layout.RESET.contains(mx, my)) {
                String action = switch (sourceTab) {
                    case MINED_ITEMS -> "ae2_reset_item";
                    case PROCESSED_ITEMS -> "ae2_reset_processed_item";
                    case FLUIDS -> "ae2_reset_fluid";
                };
                send(action, selected.toString(), -1, "");
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaY) {
        updateLayout();
        int mouseLocalX = localX(mouseX);
        int mouseLocalY = localY(mouseY);
        if (choosingCell) {
            if (deltaY != 0 && (CosmicMiningAE2CellPickerLayout.LIST.contains(mouseLocalX, mouseLocalY)
                    || CosmicMiningAE2CellPickerLayout.TRACK.contains(mouseLocalX, mouseLocalY))) {
                cellPicker.scroll(deltaY > 0 ? -1 : 1);
                return true;
            }
            return super.mouseScrolled(mouseX, mouseY, deltaY);
        }
        if (deltaY != 0 && selected() != null
                && inside(mouseLocalX, mouseLocalY, 14, 55, 432, 22)) {
            scrollLine(cellTargetScroll, deltaY);
            return true;
        }
        if (deltaY != 0 && inside(mouseLocalX, mouseLocalY, 14, 30, 432, 22)) {
            scrollLine(instructionScroll, deltaY);
            return true;
        }
        if (deltaY != 0 && inside(mouseLocalX, mouseLocalY, 14, 105, 432, 18)) {
            scrollLine(connectionScroll, deltaY);
            return true;
        }
        if (deltaY != 0 && selected() != null
                && CosmicMiningAE2Layout.NAME.contains(mouseLocalX, mouseLocalY)) {
            scrollLine(resourceNameScroll, deltaY);
            return true;
        }
        if (deltaY != 0 && selected() != null
                && CosmicMiningAE2Layout.ID.contains(mouseLocalX, mouseLocalY)) {
            scrollLine(resourceIdScroll, deltaY);
            return true;
        }
        if (deltaY != 0 && (CosmicMiningAE2Layout.LIST.contains(mouseLocalX, mouseLocalY)
                || CosmicMiningAE2Layout.LIST_TRACK.contains(mouseLocalX, mouseLocalY))) {
            resourceList().scroll(deltaY > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingCellPicker) {
            scrollCellPickerFromTrack(localY(mouseY));
            return true;
        }
        if (button == 0 && draggingResourceList) {
            scrollResourceListFromTrack(localY(mouseY));
            return true;
        }
        if (button == 0 && draggingScroll != null) {
            updateScrollbar(localX(mouseX), draggingScroll);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingCellPicker) {
            draggingCellPicker = false;
            return true;
        }
        if (button == 0 && draggingResourceList) {
            draggingResourceList = false;
            return true;
        }
        if (button == 0 && draggingScroll != null) {
            draggingScroll = null;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean beginScrollbarDrag(int mouseX, int mouseY, ScrollLine state,
                                       int trackX, int trackY, int trackWidth) {
        if (state.maximum <= 0 || !inside(mouseX, mouseY, trackX, trackY, trackWidth, 5)) return false;
        draggingScroll = state;
        int thumbWidth = scrollbarThumbWidth(trackWidth, state.contentWidth, trackWidth - 10);
        int thumbX = trackX + Math.round((trackWidth - thumbWidth) * (state.offset / (float) state.maximum));
        draggingGrabOffset = mouseX >= thumbX && mouseX < thumbX + thumbWidth
                ? mouseX - thumbX : thumbWidth / 2;
        updateScrollbar(mouseX, state);
        return true;
    }

    private void updateScrollbar(int mouseX, ScrollLine state) {
        int trackX = state.trackX;
        int trackWidth = state.trackWidth;
        int thumbWidth = scrollbarThumbWidth(trackWidth, state.contentWidth, trackWidth - 10);
        int travel = Math.max(1, trackWidth - thumbWidth);
        float progress = Math.max(0.0F, Math.min(1.0F,
                (mouseX - trackX - draggingGrabOffset) / (float) travel));
        state.offset = Math.round(progress * state.maximum);
    }

    private void scrollLine(ScrollLine state, double deltaY) {
        state.offset = Mth.clamp(state.offset + (deltaY > 0 ? -24 : 24), 0, state.maximum);
    }

    private void syncAmount() {
        if (amountBox == null) return;
        syncingAmount = true;
        amountBox.setValue(selectedRule().limit());
        syncingAmount = false;
    }

    private Rule selectedRule() {
        return selectedRules().getOrDefault(selected(), new Rule(false, "", "0", ""));
    }

    private void drawCellPicker(GuiGraphics graphics) {
        DCPUiTheme.drawCrispString(graphics, font, text("choose_cell"), 14, 13, DCPUiTheme.CYAN, false);
        drawButton(graphics, 376, 7, 70, 22, text("back"), DCPUiTheme.CYAN);
        drawButton(graphics, CosmicMiningAE2CellPickerLayout.CLEAR, text("clear_search"), DCPUiTheme.CYAN);
        drawButton(graphics, CosmicMiningAE2CellPickerLayout.AUTO, text("cell_auto"), DCPUiTheme.GREEN);
        DCPUiTheme.drawCrispString(graphics, font, text("cell_picker_help"), 14, 85,
                DCPUiTheme.TEXT_MUTED, false);
        for (int index = 0; index < CosmicMiningAE2CellPicker.VISIBLE_ROWS; index++) {
            AE2StorageCellTarget target = cellPicker.targetAt(index);
            if (target == null) break;
            int rowY = CosmicMiningAE2CellPickerLayout.rowY(index);
            DCPUiTheme.drawSidebarItem(graphics, CosmicMiningAE2CellPickerLayout.LIST.x(), rowY,
                    CosmicMiningAE2CellPickerLayout.LIST.width(), CosmicMiningAE2CellPickerLayout.ROW_HEIGHT,
                    target.encode().equals(selectedRule().cellTarget()), DCPUiTheme.CYAN);
            var itemId = ResourceLocation.tryParse(target.itemId());
            ItemStack stack = DCPUiTheme.resolveItemStack(itemId);
            DCPUiTheme.drawItemIcon(graphics, font, stack, 19, rowY + 4);
            DCPUiTheme.drawClippedString(graphics, font,
                    stack.isEmpty() ? Component.literal(target.itemId()) : stack.getHoverName(),
                    40, rowY + 3, 390, 13, DCPUiTheme.TEXT);
            DCPUiTheme.drawClippedString(graphics, font, cellLocation(target),
                    40, rowY + 14, 390, 12, DCPUiTheme.TEXT_MUTED);
        }
        if (cellPicker.filteredCount() == 0) DCPUiTheme.drawCrispWordWrap(graphics, font,
                text(cellPicker.total() == 0 ? "cell_none" : "no_results"),
                14, CosmicMiningAE2CellPickerLayout.LIST.y() + 8,
                CosmicMiningAE2CellPickerLayout.LIST.width(), DCPUiTheme.GOLD);
        drawCellPickerScrollbar(graphics);
        DCPUiTheme.drawCrispString(graphics, font,
                text("filtered_count", cellPicker.filteredCount(), cellPicker.total()),
                CosmicMiningAE2CellPickerLayout.COUNT.x(), CosmicMiningAE2CellPickerLayout.COUNT.y(),
                DCPUiTheme.TEXT_MUTED, false);
    }

    private Component cellLabel(String encoded) {
        if (encoded == null || encoded.isEmpty()) return text("cell_auto");
        AE2StorageCellTarget target = AE2StorageCellTarget.decode(encoded);
        if (target == null) return text("cell_unavailable");
        Component label = cellLocation(target);
        return storageCells.contains(target) ? label
                : label.copy().append(" ").append(text("cell_unavailable"));
    }

    private static Component cellLocation(AE2StorageCellTarget target) {
        BlockPos pos = BlockPos.of(target.position());
        return text("cell_location", target.dimension(), pos.getX(), pos.getY(), pos.getZ(), target.slot() + 1);
    }

    private void selectCell(CosmicMiningAE2CellPicker.Selection selection) {
        ResourceLocation selected = selected();
        if (selected == null) return;
        send(selection.action(), selected.toString(), -1, selection.encodedTarget());
        choosingCell = false;
        setFocused(null);
        cellTargetScroll.offset = 0;
    }

    private CosmicMiningAE2CellPicker.ResourceKind resourceKind() {
        return switch (sourceTab) {
            case MINED_ITEMS -> CosmicMiningAE2CellPicker.ResourceKind.MINED_ITEM;
            case PROCESSED_ITEMS -> CosmicMiningAE2CellPicker.ResourceKind.PROCESSED_ITEM;
            case FLUIDS -> CosmicMiningAE2CellPicker.ResourceKind.FLUID;
        };
    }

    private void drawCellPickerScrollbar(GuiGraphics graphics) {
        var track = CosmicMiningAE2CellPickerLayout.TRACK;
        int thumbHeight = CosmicMiningAE2CellPickerLayout.thumbHeight(cellPicker.filteredCount());
        int thumbY = CosmicMiningAE2CellPickerLayout.thumbY(cellPicker.offset(),
                cellPicker.maxOffset(), thumbHeight);
        graphics.fill(track.x(), track.y(), track.x() + track.width(), track.y() + track.height(), 0xFF111820);
        graphics.renderOutline(track.x(), track.y(), track.width(), track.height(), DCPUiTheme.BORDER);
        graphics.fill(track.x() + 1, thumbY, track.x() + track.width() - 1,
                thumbY + thumbHeight, cellPicker.maxOffset() == 0 ? DCPUiTheme.BORDER : DCPUiTheme.CYAN);
    }

    private boolean beginCellPickerDrag(int mouseX, int mouseY) {
        var track = CosmicMiningAE2CellPickerLayout.TRACK;
        if (cellPicker.maxOffset() <= 0 || !track.contains(mouseX, mouseY)) return false;
        draggingCellPicker = true;
        scrollCellPickerFromTrack(mouseY);
        return true;
    }

    private void scrollCellPickerFromTrack(int mouseY) {
        var track = CosmicMiningAE2CellPickerLayout.TRACK;
        int thumbHeight = CosmicMiningAE2CellPickerLayout.thumbHeight(cellPicker.filteredCount());
        int travel = Math.max(0, track.height() - thumbHeight);
        double fraction = travel == 0 ? 0.0D
                : (mouseY - track.y() - thumbHeight / 2.0D) / travel;
        cellPicker.scrollToFraction(fraction);
    }

    private Component sourceName(ResourceLocation id) {
        return sourceName(id, sourceTab);
    }

    private Component sourceName(ResourceLocation id, SourceTab tab) {
        if (tab == SourceTab.FLUIDS) {
            Fluid fluid = BuiltInRegistries.FLUID.get(id);
            return fluid == null || fluid == Fluids.EMPTY
                    ? Component.literal(id.toString())
                    : Component.translatable(fluid.getFluidType().getDescriptionId());
        }
        PlanetaryLightning.Tier lightning = PlanetaryLightning.Tier.byId(id);
        if (tab == SourceTab.MINED_ITEMS && lightning != null) return lightning.displayName();
        ItemStack stack = DCPUiTheme.resolveItemStack(id);
        return stack.isEmpty() ? Component.literal(id.toString()) : stack.getHoverName();
    }

    private void drawSourceIcon(GuiGraphics graphics, ResourceLocation id, int x, int y) {
        if (sourceTab != SourceTab.FLUIDS) {
            PlanetaryLightning.Tier lightning = PlanetaryLightning.Tier.byId(id);
            if (sourceTab == SourceTab.MINED_ITEMS && lightning != null) {
                CosmicMiningHubScreen.renderLightningIcon(graphics, lightning, x, y);
            } else {
                DCPUiTheme.drawItemIcon(graphics, font, DCPUiTheme.resolveItemStack(id), x, y);
            }
            return;
        }
        Fluid fluid = BuiltInRegistries.FLUID.get(id);
        if (fluid == null || fluid == Fluids.EMPTY) return;
        try {
            IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(fluid);
            ResourceLocation texture = extensions.getStillTexture();
            if (texture != null) {
                TextureAtlasSprite sprite = Minecraft.getInstance()
                        .getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
                int tint = extensions.getTintColor();
                graphics.setColor(((tint >>> 16) & 0xFF) / 255.0F,
                        ((tint >>> 8) & 0xFF) / 255.0F, (tint & 0xFF) / 255.0F,
                        ((tint >>> 24) & 0xFF) == 0 ? 1.0F : ((tint >>> 24) & 0xFF) / 255.0F);
                graphics.blit(x, y, 0, 16, 16, sprite);
                graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                return;
            }
        } catch (RuntimeException ignored) {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        net.minecraft.world.item.ItemStack bucket = new net.minecraft.world.item.ItemStack(fluid.getBucket());
        DCPUiTheme.drawItemIcon(graphics, font, bucket, x, y);
    }

    private void saveRule(boolean enabled) {
        ResourceLocation selected = selected();
        if (selected == null || !validInput()) return;
        String action = switch (sourceTab) {
            case MINED_ITEMS -> "ae2_mined_item_rule";
            case PROCESSED_ITEMS -> "ae2_processed_item_rule";
            case FLUIDS -> "ae2_fluid_rule";
        };
        Rule current = selectedRule();
        selectedRules().put(selected, new Rule(enabled, amountBox.getValue(), current.transferred(), current.cellTarget()));
        send(action, selected.toString(),
                enabled ? 1 : 0, amountBox.getValue());
    }

    private boolean validInput() {
        if (amountBox == null) return false;
        String value = amountBox.getValue();
        if (value.isEmpty() || OreProcessingExportSettings.parseIntegerAmount(value) != null) return true;
        if (minecraft != null && minecraft.player != null) minecraft.player.displayClientMessage(text("invalid_limit"), true);
        return false;
    }

    private static void addIds(List<ResourceLocation> target, String encoded) {
        if (encoded == null || encoded.isBlank()) return;
        for (String value : encoded.split(";")) {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id != null && !target.contains(id)) target.add(id);
        }
    }

    private static void readRules(String encoded, Map<ResourceLocation, Rule> target) {
        if (encoded == null || encoded.isBlank()) return;
        for (String value : encoded.split(";")) {
            String[] parts = value.split(",", -1);
            if (parts.length < 4 || parts.length > 5) continue;
            ResourceLocation id = ResourceLocation.tryParse(parts[0]);
            if (id == null) continue;
            target.put(id, new Rule(Boolean.parseBoolean(parts[1]), parts[2], parts[3],
                    parts.length == 5 ? parts[4] : ""));
        }
    }

    private void send(String action, String value, int slot, String amount) {
        if (returnTracker.isPending()) return;
        long requestId = "refresh".equals(action)
                ? snapshotState.refreshRequest() : snapshotState.beginRequest();
        send(action, value, slot, amount, requestId);
    }

    private void send(String action, String value, int slot, String amount, long requestId) {
        DysonCubeProject.sendToServer(
                new ServerboundCosmicMiningHubPacket(blockPos, action, value, slot, amount, requestId));
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("gui.dysoncubeproject.cosmic_mining.ae2." + key, arguments);
    }

    private static boolean inside(int mx, int my, int x, int y, int width, int height) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private void returnToParent() {
        if (returnTracker.isPending()) return;
        sendReturnRefresh();
    }

    private void sendReturnRefresh() {
        long requestId = returnTracker.isPending()
                ? returnTracker.currentRequestId()
                : returnTracker.begin(CosmicMiningHubSnapshotClientState.requestIds());
        snapshotState.expectRequest(requestId);
        send("refresh", "", -1, "", requestId);
    }

    @Override
    public void onClose() {
        if (choosingCell) choosingCell = false;
        else returnToParent();
    }
    @Override
    public boolean isPauseScreen() { return false; }

    private enum SourceTab { MINED_ITEMS, PROCESSED_ITEMS, FLUIDS }

    private static final class ScrollLine {
        private int offset;
        private int maximum;
        private int contentWidth;
        private int trackX;
        private int trackWidth;
    }

    private record Rule(boolean enabled, String limit, String transferred, String cellTarget) { }
}
