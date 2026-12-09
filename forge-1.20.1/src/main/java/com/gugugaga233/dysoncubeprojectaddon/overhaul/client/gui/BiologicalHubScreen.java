package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

public final class BiologicalHubScreen extends Screen {
    private static final int GUI_WIDTH = 540;
    private static final int GUI_HEIGHT = 448;
    private static final int JOINT_GUI_HEIGHT = 608;
    private static final int LIST_X = 18;
    private static final int LIST_Y = 48;
    private static final int LIST_WIDTH = 238;
    private static final int LIST_HEIGHT = 218;
    private static final int ROW_HEIGHT = 24;
    private static final int VISIBLE_ROWS = 8;
    private static final AtomicLong REQUEST_SEQUENCE = new AtomicLong();

    private final long blockPos;
    private boolean processing;
    private CompoundTag jointData = new CompoundTag();
    private ClientboundOpenBiologicalHubPacket jointPacket;
    private final List<ResourceLocation> targets = new ArrayList<>();
    private final List<OutputOption> outputOptions = new ArrayList<>();
    private ClientboundOpenBiologicalHubPacket latestPacket;
    private Button toggleButton;
    private Button ascensionButton;
    private Button nextButton;
    private Button takeOutputButton;
    private Button captureTabButton;
    private Button processingTabButton;
    private Button assembleButton;
    private Button disassembleButton;
    private Button discoverProcessingButton;
    private Button clearCaptureButton;
    private Button clearProcessingButton;
    private Button jointToggleButton;
    private Button captureToggleButton;
    private Button processingToggleButton;
    private Button leaveJointButton;
    private Button parallelUpgradeButton;
    private Button outputUpgradeButton;
    private Button energyUpgradeButton;
    private int scroll;
    private int refreshTicks;
    private long requestId;
    private float uiScale = 1.0F;
    private int panelLeft;
    private int panelTop;
    private int viewportWidth;
    private int viewportHeight;

    public BiologicalHubScreen(long blockPos, boolean processing) {
        super(Component.translatable(processing
                ? "gui.dysoncubeproject.biological_processing.title"
                : "gui.dysoncubeproject.biological_catch.title"));
        this.blockPos = blockPos;
        this.processing = processing;
    }

    public long getBlockPos() {
        return blockPos;
    }

    public void acceptResponse(ClientboundOpenBiologicalHubPacket packet) {
        if (packet.blockPos == blockPos && packet.requestId != 0 && packet.requestId == requestId) {
            updateData(packet);
        }
    }

    public void updateData(ClientboundOpenBiologicalHubPacket packet) {
        if (packet.jointData != null && packet.jointData.getBoolean("controller")) {
            jointPacket = packet;
            jointData = packet.jointData.copy();
            String page = processing ? "processing" : "capture";
            packet = ClientboundOpenBiologicalHubPacket.fromSnapshotTag(blockPos, jointData.getCompound(page));
            if (!jointData.contains(page, Tag.TAG_COMPOUND)) packet.status = "inactive";
        }
        latestPacket = packet;
        targets.clear();
        outputOptions.clear();
        if (packet.targetIds != null && !packet.targetIds.isBlank()) {
            for (String encoded : packet.targetIds.split(";")) {
                ResourceLocation id = ResourceLocation.tryParse(encoded);
                if (id != null) targets.add(id);
            }
        }
        if (processing && packet.outputOptions != null
                && packet.outputOptions.contains("options", Tag.TAG_LIST)
                && Minecraft.getInstance().level != null) {
            ListTag options = packet.outputOptions.getList("options", Tag.TAG_COMPOUND);
            for (int i = 0; i < options.size(); i++) {
                CompoundTag option = options.getCompound(i);
                ItemStack stack = option.contains("stack", Tag.TAG_COMPOUND)
                        ? ItemStack.of(option.getCompound("stack")) : ItemStack.EMPTY;
                if (!stack.isEmpty()) outputOptions.add(new OutputOption(stack,
                        option.getString("amount")));
            }
        }
        clampScroll();
        updateButtonLabels();
    }

    @Override
    protected void init() {
        toggleButton = addRenderableWidget(DCPButton.create(276, 292, 118, 22,
                Component.empty(), button -> send("toggle", ""), DCPUiTheme.GREEN));
        ascensionButton = addRenderableWidget(DCPButton.create(400, 292, 122, 22,
                Component.empty(), button -> send("ascension", ""), DCPUiTheme.PURPLE));
        ascensionButton.setTooltip(Tooltip.create(Component.translatable(
                "gui.dysoncubeproject.biological.ascension.description")));
        nextButton = addRenderableWidget(DCPButton.create(276, 320, 118, 22,
                Component.translatable("gui.dysoncubeproject.biological.next"), button -> send("next", ""),
                DCPUiTheme.BLUE));
        takeOutputButton = addRenderableWidget(DCPButton.create(400, 320, 122, 22,
                Component.translatableWithFallback("gui.dysoncubeproject.biological.take_output", "取出一组"),
                button -> send("take_output", ""), DCPUiTheme.CYAN));
        takeOutputButton.setTooltip(Tooltip.create(Component.translatableWithFallback(
                "gui.dysoncubeproject.biological.take_output_help",
                "取出缓存中的一组到背包，未装下的留在缓存。也可用漏斗、物品管道或 AE 输入总线抽取。连接有效 ME 后自动导出；戴森盘支持整笔大数，普通盘仍受容量限制。")));
        captureTabButton = addRenderableWidget(DCPButton.create(18, 292, 114, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.capture"),
                button -> switchPage(false), DCPUiTheme.CYAN));
        processingTabButton = addRenderableWidget(DCPButton.create(142, 292, 114, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.processing"),
                button -> switchPage(true), DCPUiTheme.PURPLE));
        assembleButton = addRenderableWidget(DCPButton.create(18, 320, 114, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.discover_capture"),
                button -> send("discover_capture", ""), DCPUiTheme.GREEN));
        assembleButton.setTooltip(Tooltip.create(Component.translatable(
                "gui.dysoncubeproject.biological.joint.build_help")));
        discoverProcessingButton = addRenderableWidget(DCPButton.create(142, 320, 114, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.discover_processing"),
                button -> send("discover_processing", ""), DCPUiTheme.PURPLE));
        discoverProcessingButton.setTooltip(Tooltip.create(Component.translatable(
                "gui.dysoncubeproject.biological.joint.discover_help")));
        disassembleButton = addRenderableWidget(DCPButton.create(142, 320, 114, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.disassemble"),
                button -> send("disassemble", ""), DCPUiTheme.BLUE));
        clearCaptureButton = addRenderableWidget(DCPButton.create(18, 376, 238, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.clear_capture"),
                button -> send("clear_capture", ""), DCPUiTheme.CYAN));
        clearProcessingButton = addRenderableWidget(DCPButton.create(276, 376, 246, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.clear_processing"),
                button -> send("clear_processing", ""), DCPUiTheme.PURPLE));
        jointToggleButton = addRenderableWidget(DCPButton.create(400, 408, 122, 22,
                Component.empty(), button -> send("joint_toggle", ""), DCPUiTheme.GREEN));
        captureToggleButton = addRenderableWidget(DCPButton.create(276, 320, 118, 22,
                Component.empty(), button -> send("capture:toggle", ""), DCPUiTheme.GREEN));
        processingToggleButton = addRenderableWidget(DCPButton.create(400, 320, 122, 22,
                Component.empty(), button -> send("processing:toggle", ""), DCPUiTheme.PURPLE));
        leaveJointButton = addRenderableWidget(DCPButton.create(18, 320, 238, 22,
                Component.translatable("gui.dysoncubeproject.biological.joint.leave"),
                button -> send("leave_joint", ""), DCPUiTheme.BLUE));
        leaveJointButton.setTooltip(Tooltip.create(Component.translatable(
                "gui.dysoncubeproject.biological.joint.leave_help")));
        parallelUpgradeButton = addRenderableWidget(DCPButton.create(28, 384, 156, 22,
                Component.empty(), button -> send("upgrade_parallel", ""), DCPUiTheme.CYAN));
        outputUpgradeButton = addRenderableWidget(DCPButton.create(194, 384, 156, 22,
                Component.empty(), button -> send("upgrade_output", ""), DCPUiTheme.PURPLE));
        energyUpgradeButton = addRenderableWidget(DCPButton.create(360, 384, 152, 22,
                Component.empty(), button -> send("upgrade_energy", ""), DCPUiTheme.GREEN));
        updateLayout();
        updateButtonLabels();
        setFocused(null);
    }

    @Override
    public void tick() {
        super.tick();
        if (++refreshTicks >= 20) {
            refreshTicks = 0;
            send("refresh", "");
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, viewportWidth, viewportHeight);
        int localMouseX = localMouseX(mouseX);
        int localMouseY = localMouseY(mouseY);
        graphics.pose().pushPose();
        graphics.pose().translate(panelLeft, panelTop, 0.0F);
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        DCPUiTheme.drawPanel(graphics, 0, 0, GUI_WIDTH, panelHeight(), processing ? DCPUiTheme.PURPLE : DCPUiTheme.CYAN);
        DCPUiTheme.drawFitted(graphics, font, isJoint()
                ? Component.translatable("gui.dysoncubeproject.biological.joint.title") : getTitle(), 18, 10, GUI_WIDTH - 36,
                processing ? DCPUiTheme.PURPLE : DCPUiTheme.CYAN);
        drawTargetList(graphics, localMouseX, localMouseY);
        drawDetails(graphics);
        drawUpgrades(graphics);
        if (isJoint()) drawJointDetails(graphics);
        graphics.pose().popPose();
        graphics.flush();
        for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
        if (inside(localMouseX, localMouseY, LIST_X + 8, LIST_Y + 30,
                LIST_WIDTH - 16, VISIBLE_ROWS * ROW_HEIGHT)) {
            int index = scroll * VISIBLE_ROWS + (localMouseY - LIST_Y - 30) / ROW_HEIGHT;
            if (processing && index < outputOptions.size()) {
                graphics.renderTooltip(font, outputOptions.get(index).stack(), mouseX, mouseY);
            } else if (!processing && index < targets.size()) {
                ItemStack egg = spawnEgg(targets.get(index));
                if (!egg.isEmpty()) graphics.renderTooltip(font, egg, mouseX, mouseY);
            }
        }
    }

    private void drawTargetList(GuiGraphics graphics, int mouseX, int mouseY) {
        DCPUiTheme.drawCard(graphics, LIST_X, LIST_Y, LIST_WIDTH, LIST_HEIGHT, DCPUiTheme.CYAN);
        Component heading = Component.translatable(processing
                ? "gui.dysoncubeproject.biological.output_options"
                : "gui.dysoncubeproject.biological.targets", processing ? outputOptions.size() : targets.size());
        DCPUiTheme.drawFitted(graphics, font, heading, LIST_X + 10, LIST_Y + 8, LIST_WIDTH - 20,
                DCPUiTheme.TEXT);
        if (processing) {
            if (outputOptions.isEmpty()) {
                DCPUiTheme.drawCrispWordWrap(graphics, font,
                        Component.translatable("gui.dysoncubeproject.biological.no_output_options"),
                        LIST_X + 10, LIST_Y + 40, LIST_WIDTH - 20, DCPUiTheme.TEXT_MUTED);
                DCPUiTheme.drawCrispWordWrap(graphics, font,
                        Component.translatableWithFallback("gui.dysoncubeproject.biological.processing_link_help",
                                "将同所有者或同团队的有效捕捉机贴邻放置，或用管道输入刷怪蛋；再在左侧选择固定产物。未选产物或能量不足不会消耗蛋。"),
                        LIST_X + 10, LIST_Y + 72, LIST_WIDTH - 20, DCPUiTheme.TEXT_MUTED);
                return;
            }
            int first = scroll * VISIBLE_ROWS;
            for (int row = 0; row < VISIBLE_ROWS; row++) {
                int index = first + row;
                if (index >= outputOptions.size()) break;
                OutputOption option = outputOptions.get(index);
                int y = LIST_Y + 30 + row * ROW_HEIGHT;
                DCPUiTheme.drawSidebarItem(graphics, LIST_X + 8, y, LIST_WIDTH - 16, ROW_HEIGHT - 2,
                        latestPacket != null && latestPacket.selectedOutput == index, DCPUiTheme.CYAN);
                graphics.renderItem(option.stack(), LIST_X + 14, y + 3);
                Component label = Component.translatable("gui.dysoncubeproject.biological.output_option",
                        option.stack().getHoverName(), option.amount());
                DCPUiTheme.drawFitted(graphics, font, label, LIST_X + 38, y + 5,
                        LIST_WIDTH - 56, DCPUiTheme.TEXT);
            }
            int maximum = Math.max(0, (outputOptions.size() - 1) / VISIBLE_ROWS);
            if (maximum > 0) {
                Component scrollText = Component.translatable("gui.dysoncubeproject.biological.scroll",
                        scroll + 1, maximum + 1);
                DCPUiTheme.drawRightFitted(graphics, font, scrollText, LIST_X + LIST_WIDTH - 10,
                        LIST_Y + LIST_HEIGHT - 16, LIST_WIDTH - 20, DCPUiTheme.TEXT_MUTED, false);
            }
            return;
        }
        int first = scroll * VISIBLE_ROWS;
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = first + row;
            if (index >= targets.size()) break;
            ResourceLocation id = targets.get(index);
            boolean selected = latestPacket != null && id.toString().equals(latestPacket.selectedTarget);
            int y = LIST_Y + 30 + row * ROW_HEIGHT;
            DCPUiTheme.drawSidebarItem(graphics, LIST_X + 8, y, LIST_WIDTH - 16, ROW_HEIGHT - 2,
                    selected, DCPUiTheme.CYAN);
            ItemStack egg = spawnEgg(id);
            graphics.renderItem(egg, LIST_X + 14, y + 3);
            DCPUiTheme.drawFitted(graphics, font, entityName(id), LIST_X + 38, y + 5,
                    LIST_WIDTH - 56, DCPUiTheme.TEXT);
            if (inside(mouseX, mouseY, LIST_X + 8, y, LIST_WIDTH - 16, ROW_HEIGHT - 2)
                    && egg.isEmpty()) {
                DCPUiTheme.drawFitted(graphics, font, Component.literal(id.toString()),
                        LIST_X + 38, y + 5, LIST_WIDTH - 56, DCPUiTheme.GOLD);
            }
        }
        int maximum = Math.max(0, (targets.size() - 1) / VISIBLE_ROWS);
        if (maximum > 0) {
            Component scrollText = Component.translatable("gui.dysoncubeproject.biological.scroll",
                    scroll + 1, maximum + 1);
            DCPUiTheme.drawRightFitted(graphics, font, scrollText, LIST_X + LIST_WIDTH - 10,
                    LIST_Y + LIST_HEIGHT - 16, LIST_WIDTH - 20, DCPUiTheme.TEXT_MUTED, false);
        }
    }

    private void drawDetails(GuiGraphics graphics) {
        int x = 276;
        DCPUiTheme.drawCard(graphics, x, 48, 246, 210, DCPUiTheme.BLUE);
        if (latestPacket == null) {
            DCPUiTheme.drawCrispString(graphics, font,
                    Component.translatable("gui.dysoncubeproject.biological.waiting"), x + 12, 62,
                    DCPUiTheme.TEXT_MUTED, false);
            return;
        }
        ResourceLocation selectedId = ResourceLocation.tryParse(latestPacket.selectedTarget);
        ItemStack egg = selectedId == null ? ItemStack.EMPTY : spawnEgg(selectedId);
        graphics.renderItem(egg, x + 12, 62);
        DCPUiTheme.drawFitted(graphics, font, selectedId == null
                ? Component.translatable(processing
                        ? "gui.dysoncubeproject.biological.no_input"
                        : "gui.dysoncubeproject.biological.no_target")
                : entityName(selectedId), x + 36, 65, 198, DCPUiTheme.TEXT);
        drawLine(graphics, x + 12, 92, "gui.dysoncubeproject.biological.status",
                statusComponent(latestPacket.status));
        drawLine(graphics, x + 12, 110, "gui.dysoncubeproject.biological.energy", latestPacket.energy);
        drawLine(graphics, x + 12, 128, "gui.dysoncubeproject.biological.parallel_actual", latestPacket.parallelCapacity);
        drawLine(graphics, x + 12, 146, "gui.dysoncubeproject.biological.output_actual", latestPacket.outputMultiplier);
        drawLine(graphics, x + 12, 164, "gui.dysoncubeproject.biological.energy_batch", latestPacket.energyPerFullBatch);
        drawLine(graphics, x + 12, 182, "gui.dysoncubeproject.biological.output_count",
                latestPacket.outputCount);
        drawLine(graphics, x + 12, 200, "gui.dysoncubeproject.biological.ae2.status",
                Component.translatable(latestPacket.ae2Connected
                        ? "gui.dysoncubeproject.biological.ae2.local_connected"
                        : "gui.dysoncubeproject.biological.ae2.local_disconnected"));
        drawLine(graphics, x + 12, 218, "gui.dysoncubeproject.biological.ascension.name",
                Component.translatable(latestPacket.ascensionUnlocked
                        ? "gui.dysoncubeproject.biological.ascension.unlocked"
                        : "gui.dysoncubeproject.biological.ascension.locked"));
        drawLine(graphics, x + 12, 236, "gui.dysoncubeproject.biological.ascension.effects",
                Component.translatable("gui.dysoncubeproject.biological.ascension.effects.value"));
        DCPUiTheme.drawFitted(graphics, font,
                Component.translatable("gui.dysoncubeproject.biological.interval", latestPacket.intervalTicks),
                x + 12, 266, 222, DCPUiTheme.TEXT_MUTED);
    }

    private boolean isJoint() { return jointData.getBoolean("controller"); }

    private int panelHeight() { return isJoint() ? JOINT_GUI_HEIGHT : GUI_HEIGHT; }

    private void switchPage(boolean value) {
        processing = value;
        scroll = 0;
        if (jointPacket != null) updateData(jointPacket);
    }

    private void drawJointDetails(GuiGraphics graphics) {
        DCPUiTheme.drawCard(graphics, 18, 508, 504, 84, DCPUiTheme.CYAN);
        Component state = Component.translatable(jointData.getBoolean("operational")
                ? "gui.dysoncubeproject.biological.joint.formed"
                : jointData.getBoolean("assembled") ? "gui.dysoncubeproject.biological.joint.paused"
                : "gui.dysoncubeproject.biological.joint.unassembled");
        DCPUiTheme.drawFitted(graphics, font, Component.translatable(
                "gui.dysoncubeproject.biological.joint.structure", state, jointData.getInt("matched")),
                28, 518, 484, DCPUiTheme.TEXT);
        Component captureAssignment = jointData.getBoolean("hasCapturePosition")
                ? Component.translatable("gui.dysoncubeproject.biological.joint.capture_position",
                        net.minecraft.core.BlockPos.of(jointData.getLong("capturePosition")).toShortString())
                : Component.translatable("gui.dysoncubeproject.biological.joint.capture_unassigned");
        DCPUiTheme.drawFitted(graphics, font, captureAssignment, 28, 536, 238, DCPUiTheme.TEXT_MUTED);
        Component processorAssignment = jointData.getBoolean("hasProcessingPosition")
                ? Component.translatable("gui.dysoncubeproject.biological.joint.processing_position",
                        net.minecraft.core.BlockPos.of(jointData.getLong("processingPosition")).toShortString())
                : Component.translatable("gui.dysoncubeproject.biological.joint.processing_unassigned");
        DCPUiTheme.drawFitted(graphics, font, processorAssignment, 274, 536, 238, DCPUiTheme.TEXT_MUTED);
        DCPUiTheme.drawFitted(graphics, font, Component.translatable(
                "gui.dysoncubeproject.biological.joint.shared_energy", jointData.getString("energy")),
                28, 554, 484, DCPUiTheme.TEXT_MUTED);
        DCPUiTheme.drawFitted(graphics, font, Component.translatable(
                "gui.dysoncubeproject.biological.joint.cache_help"), 28, 574, 484, DCPUiTheme.TEXT_MUTED);
    }

    private void drawUpgrades(GuiGraphics graphics) {
        int top = isJoint() ? 412 : 350;
        DCPUiTheme.drawCard(graphics, 18, top, 504, 88, DCPUiTheme.BLUE);
        if (latestPacket == null) return;
        DCPUiTheme.drawFitted(graphics, font, Component.translatable(
                "gui.dysoncubeproject.biological.upgrade.cost", latestPacket.upgradeCost),
                28, top + 10, 484, DCPUiTheme.TEXT);
        DCPUiTheme.drawFitted(graphics, font, Component.translatable(
                "gui.dysoncubeproject.biological.upgrade.help"), 28, top + 31, 484, DCPUiTheme.TEXT_MUTED);
    }

    private void drawLine(GuiGraphics graphics, int x, int y, String key, String value) {
        drawLine(graphics, x, y, key, Component.literal(value == null ? "0" : value));
    }

    private void drawLine(GuiGraphics graphics, int x, int y, String key, Component value) {
        Component line = Component.translatable(key, value);
        DCPUiTheme.drawFitted(graphics, font, line, x, y, 222, DCPUiTheme.TEXT_MUTED);
    }

    private Component statusComponent(String status) {
        String safe = status == null ? "unknown" : status;
        if (safe.startsWith("prediction_unsupported:")) {
            String reason = safe.substring("prediction_unsupported:".length());
            if (reason.equals("fixed_matrix_missing") || reason.equals("fixed_matrix_empty")
                    || reason.equals("fixed_matrix_invalid")) {
                return Component.translatable("gui.dysoncubeproject.biological.status." + reason);
            }
            return Component.translatable("gui.dysoncubeproject.biological.status.prediction_unsupported");
        }
        return Component.translatable("gui.dysoncubeproject.biological.status." + safe);
    }

    private Component entityName(ResourceLocation id) {
        if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) return Component.literal("-");
        EntityType<?> entity = BuiltInRegistries.ENTITY_TYPE.get(id);
        return entity == null ? Component.literal(id.toString()) : Component.translatable(entity.getDescriptionId());
    }

    private ItemStack spawnEgg(ResourceLocation id) {
        if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) return ItemStack.EMPTY;
        EntityType<?> entity = BuiltInRegistries.ENTITY_TYPE.get(id);
        SpawnEggItem egg = entity == null ? null : net.minecraftforge.common.ForgeSpawnEggItem.fromEntityType(entity);
        return egg == null ? ItemStack.EMPTY : new ItemStack(egg);
    }

    private void updateLayout() {
        viewportWidth = DCPUiScale.guiScaledWidth(width);
        viewportHeight = DCPUiScale.guiScaledHeight(height);
        float widthScale = Math.max(1, viewportWidth - 24) / (float) GUI_WIDTH;
        float heightScale = Math.max(1, viewportHeight - 24) / (float) panelHeight();
        uiScale = DCPUiScale.responsiveScale(Math.min(1.0F, Math.min(widthScale, heightScale)));
        panelLeft = (viewportWidth - Math.round(GUI_WIDTH * uiScale)) / 2;
        panelTop = (viewportHeight - Math.round(panelHeight() * uiScale)) / 2;
        setBounds(toggleButton, 276, 292, 118, 22);
        setBounds(ascensionButton, 400, 292, 122, 22);
        setBounds(nextButton, 276, 320, 118, 22);
        setBounds(takeOutputButton, 400, 320, 122, 22);
        setBounds(captureTabButton, 18, 292, 114, 22);
        setBounds(processingTabButton, 142, 292, 114, 22);
        setBounds(assembleButton, 18, 320, 114, 22);
        setBounds(discoverProcessingButton, 142, 320, 114, 22);
        setBounds(disassembleButton, 358, 376, 164, 22);
        setBounds(clearCaptureButton, 18, 376, 160, 22);
        setBounds(clearProcessingButton, 188, 376, 160, 22);
        setBounds(jointToggleButton, 18, 348, 114, 22);
        setBounds(ascensionButton, isJoint() ? 142 : 400, isJoint() ? 348 : 292, 122, 22);
        setBounds(takeOutputButton, isJoint() ? 276 : 400, isJoint() ? 348 : 320, 122, 22);
        setBounds(captureToggleButton, 276, 320, 118, 22);
        setBounds(processingToggleButton, 400, 320, 122, 22);
        setBounds(leaveJointButton, 18, 320, 238, 22);
        int upgradeY = (isJoint() ? 412 : 350) + 54;
        setBounds(parallelUpgradeButton, 28, upgradeY, 156, 22);
        setBounds(outputUpgradeButton, 194, upgradeY, 156, 22);
        setBounds(energyUpgradeButton, 360, upgradeY, 152, 22);
    }

    private void setBounds(Button button, int x, int y, int width, int height) {
        if (button == null) return;
        button.setPosition(scaledX(x), scaledY(y));
        button.setWidth(scaledSize(width));
        button.setHeight(scaledSize(height));
    }

    private void updateButtonLabels() {
        if (latestPacket == null) return;
        boolean pageAvailable = !isJoint() || jointData.getBoolean(
                processing ? "processingAvailable" : "captureAvailable");
        updateUpgradeButton(parallelUpgradeButton, "parallel", latestPacket.parallelLevel, pageAvailable);
        updateUpgradeButton(outputUpgradeButton, "output", latestPacket.outputLevel, pageAvailable);
        updateUpgradeButton(energyUpgradeButton, "energy", latestPacket.energyLevel, pageAvailable);
        if (toggleButton != null) toggleButton.setMessage(Component.translatable(latestPacket.running
                ? "gui.dysoncubeproject.biological.stop" : "gui.dysoncubeproject.biological.start"));
        if (ascensionButton != null) {
            ascensionButton.active = pageAvailable && latestPacket.ascensionUnlocked;
            ascensionButton.setMessage(Component.translatable(latestPacket.ascension
                    ? "gui.dysoncubeproject.biological.ascension_on"
                    : latestPacket.ascensionUnlocked
                    ? "gui.dysoncubeproject.biological.ascension_off"
                    : "gui.dysoncubeproject.biological.ascension_locked"));
        }
        if (nextButton != null) nextButton.visible = !processing;
        for (Button button : new Button[]{captureTabButton, processingTabButton, assembleButton,
                discoverProcessingButton, disassembleButton, clearCaptureButton, clearProcessingButton,
                jointToggleButton, captureToggleButton, processingToggleButton}) {
            if (button != null) button.visible = isJoint();
        }
        if (captureTabButton != null) captureTabButton.active = jointData.getBoolean("captureAvailable");
        if (processingTabButton != null) processingTabButton.active = jointData.getBoolean("processingAvailable");
        if (toggleButton != null) toggleButton.visible = !isJoint();
        if (nextButton != null) nextButton.visible = !isJoint() && !processing;
        if (ascensionButton != null) ascensionButton.visible = true;
        if (takeOutputButton != null) {
            takeOutputButton.visible = true;
            takeOutputButton.active = pageAvailable;
        }
        if (disassembleButton != null) disassembleButton.visible = isJoint()
                && jointData.getBoolean("linked");
        if (assembleButton != null) assembleButton.visible = isJoint();
        if (discoverProcessingButton != null) discoverProcessingButton.visible = isJoint();
        if (clearCaptureButton != null) clearCaptureButton.visible = isJoint()
                && jointData.getBoolean("hasCapturePosition");
        if (clearProcessingButton != null) clearProcessingButton.visible = isJoint()
                && jointData.getBoolean("hasProcessingPosition");
        if (leaveJointButton != null) leaveJointButton.visible = !isJoint() && latestPacket.jointBound;
        if (assembleButton != null) assembleButton.active = jointData.getBoolean("controllerActive");
        if (discoverProcessingButton != null) discoverProcessingButton.active = jointData.getBoolean("controllerActive");
        if (disassembleButton != null) disassembleButton.active = true;
        if (jointToggleButton != null) jointToggleButton.active = jointData.getBoolean("controllerActive")
                && jointData.getBoolean("assemblyReady");
        if (captureToggleButton != null) captureToggleButton.active = jointData.getBoolean("captureAvailable");
        if (processingToggleButton != null) processingToggleButton.active = jointData.getBoolean("processingAvailable");
        if (jointToggleButton != null) jointToggleButton.setMessage(Component.translatable(
                jointData.getBoolean("running") ? "gui.dysoncubeproject.biological.joint.stop"
                        : "gui.dysoncubeproject.biological.joint.start"));
        if (captureToggleButton != null) captureToggleButton.setMessage(Component.translatable(
                jointData.getCompound("capture").getBoolean("running")
                        ? "gui.dysoncubeproject.biological.joint.capture_stop" : "gui.dysoncubeproject.biological.joint.capture_start"));
        if (processingToggleButton != null) processingToggleButton.setMessage(Component.translatable(
                jointData.getCompound("processing").getBoolean("running")
                        ? "gui.dysoncubeproject.biological.joint.processing_stop" : "gui.dysoncubeproject.biological.joint.processing_start"));
    }

    private void updateUpgradeButton(Button button, String kind, String level, boolean pageAvailable) {
        if (button == null) return;
        button.active = pageAvailable && latestPacket.upgradeAffordable;
        button.setMessage(Component.translatable("gui.dysoncubeproject.biological.upgrade." + kind,
                NumberUtils.getDisplayAmount(level)));
        button.setTooltip(Tooltip.create(Component.translatable(
                "gui.dysoncubeproject.biological.upgrade." + kind + ".help")));
    }

    private void send(String action, String targetId) {
        requestId = REQUEST_SEQUENCE.incrementAndGet();
        DysonCubeProject.sendToServer(new ServerboundBiologicalHubPacket(
                blockPos, jointAction(action), targetId, requestId));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        updateLayout();
        int localX = localMouseX(mouseX);
        int localY = localMouseY(mouseY);
        if (processing && button == 0 && inside(localX, localY, LIST_X + 8, LIST_Y + 30,
                LIST_WIDTH - 16, VISIBLE_ROWS * ROW_HEIGHT)) {
            int row = (localY - LIST_Y - 30) / ROW_HEIGHT;
            int index = scroll * VISIBLE_ROWS + row;
            if (row >= 0 && row < VISIBLE_ROWS && index >= 0 && index < outputOptions.size()) {
                if (latestPacket != null) send("select_output", latestPacket.selectedTarget, index);
                return true;
            }
        }
        if (!processing && button == 0 && inside(localX, localY, LIST_X + 8, LIST_Y + 30,
                LIST_WIDTH - 16, VISIBLE_ROWS * ROW_HEIGHT)) {
            int row = (localY - LIST_Y - 30) / ROW_HEIGHT;
            int index = scroll * VISIBLE_ROWS + row;
            if (row >= 0 && row < VISIBLE_ROWS && index >= 0 && index < targets.size()) {
                send("select", targets.get(index).toString());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaY) {
        updateLayout();
        int localX = localMouseX(mouseX);
        int localY = localMouseY(mouseY);
        if (inside(localX, localY, LIST_X, LIST_Y, LIST_WIDTH, LIST_HEIGHT)
                && deltaY != 0) {
            scroll += deltaY > 0 ? -1 : 1;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaY);
    }

    private void clampScroll() {
        int size = processing ? outputOptions.size() : targets.size();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, (size - 1) / VISIBLE_ROWS)));
    }

    private int scaledX(int value) { return panelLeft + Math.round(value * uiScale); }
    private int scaledY(int value) { return panelTop + Math.round(value * uiScale); }
    private int scaledSize(int value) { return Math.max(1, Math.round(value * uiScale)); }
    private int localMouseX(double mouseX) { return Math.round((float) ((mouseX - panelLeft) / uiScale)); }
    private int localMouseY(double mouseY) { return Math.round((float) ((mouseY - panelTop) / uiScale)); }

    private static boolean inside(int x, int y, int left, int top, int width, int height) {
        return x >= left && y >= top && x < left + width && y < top + height;
    }

    private void send(String action, String targetId, int selectionIndex) {
        requestId = REQUEST_SEQUENCE.incrementAndGet();
        DysonCubeProject.sendToServer(new ServerboundBiologicalHubPacket(
                blockPos, jointAction(action), targetId, requestId, selectionIndex));
    }

    private String jointAction(String action) {
        return !isJoint() || action.contains(":") || "refresh".equals(action) || action.startsWith("discover_")
                || action.startsWith("clear_") || "disassemble".equals(action) || "joint_toggle".equals(action) ? action
                : (processing ? "processing:" : "capture:") + action;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record OutputOption(ItemStack stack, String amount) { }
}
