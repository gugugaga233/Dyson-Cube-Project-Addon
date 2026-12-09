package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.style.BackgroundGenerator;
import appeng.menu.me.common.GridInventoryEntry;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchItemIdentity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchPlanPreview;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class BatchRequestScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    private static final int TEXT = 0x303030;
    private final AEItemKey output;
    private EditBox amount;
    private Button submit;
    private Button refresh;
    private Button previousPage;
    private Button nextPage;
    private Button manageOrders;
    private BatchRequestLayout layout;
    private BatchPlanPreview.Response preview;
    private List<AEItemKey> materialKeys = List.of();
    private List<FormattedCharSequence> detailLines = List.of();
    private String previewId = UUID.randomUUID().toString();
    private String lastJson = "";
    private String previousActionResult = "";
    private String status = "calculating";
    private int ticks;
    private int lastEditTick;
    private int lastSendTick = -100;
    private int receivedTick;
    private int requestedPage;
    private int selectedMaterial;
    private int gridScroll;
    private int detailScroll;
    private int actionSendTick;
    private boolean awaiting;
    private boolean submitted;
    private boolean waitingForAction;
    private boolean validAmount;

    BatchRequestScreen(DysonAETerminalScreen parent, GridInventoryEntry selected) {
        super(parent, "/screens/dysoncubeproject_batch_request.json");
        if (selected == null || !(selected.getWhat() instanceof AEItemKey item)
                || !BatchItemIdentity.isSupportedOutput(item)) {
            throw new IllegalArgumentException("batch requests require a safe selected network item");
        }
        output = item;
    }

    @Override
    protected void init() {
        layout = BatchRequestLayout.fit(width, height);
        imageWidth = layout.width();
        imageHeight = layout.height();
        super.init();
        String previousAmount = amount == null ? "1" : amount.getValue();
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        int contentWidth = imageWidth - 24;
        amount = new EditBox(font, left + 3, top + 61, contentWidth - 82, 12, text("amount", "本次数量"));
        amount.setBordered(false);
        amount.setMaxLength(BatchQuantityInput.MAX_LENGTH);
        amount.setHint(Component.literal("64 / 1e10000"));
        amount.setTooltip(Tooltip.create(text("amount_help", "正整数或科学计数：64 / 1e100 / 1e10000 / 1e(1e11)")));
        amount.setValue(previousAmount);
        addRenderableWidget(amount);
        refresh = button(left + contentWidth - 72, top + 57, 72, 20, "refresh", "刷新计划", ignored -> refreshPlan());
        previousPage = button(left + contentWidth - 56, top + 80, 18, 12, "previous", "<", ignored -> page(-1));
        nextPage = button(left + contentWidth - 18, top + 80, 18, 12, "next", ">", ignored -> page(1));
        manageOrders = button(left, top + layout.recoveryTop(), contentWidth, 18,
                "manage_orders", "管理当前终端订单", ignored -> switchToScreen(new BatchOrdersScreen(getParent())));
        int half = (contentWidth - 6) / 2;
        submit = button(left, top + layout.actionsTop(), half, 18, "submit", "提交戴森请求", ignored -> submit());
        button(left + half + 6, top + layout.actionsTop(), contentWidth - half - 6, 18,
                "back", "返回终端", ignored -> returnToParent());
        amount.setResponder(ignored -> changedAmount());
        validateAmount();
        updateDetails();
        updateButtons();
        setInitialFocus(amount);
    }

    private Button button(int left, int top, int width, int height, String key,
                           String fallback, Button.OnPress action) {
        return addRenderableWidget(new RequestButton(left, top, width, height, text(key, fallback), action));
    }

    private void changedAmount() {
        previewId = UUID.randomUUID().toString();
        preview = null;
        materialKeys = List.of();
        detailLines = List.of();
        gridScroll = 0;
        detailScroll = 0;
        requestedPage = 0;
        awaiting = false;
        submitted = false;
        lastEditTick = ticks;
        status = "calculating";
        validateAmount();
        updateButtons();
    }

    private void validateAmount() {
        try {
            BatchQuantityInput.parse(amount.getValue());
            BatchItemIdentity.token(output);
            validAmount = true;
        } catch (IllegalArgumentException invalid) {
            validAmount = false;
        }
        amount.setTextColor(validAmount ? TEXT : 0xA02020);
    }

    private void refreshPlan() {
        changedAmount();
        lastEditTick = ticks - 10;
    }

    private void page(int direction) {
        if (preview == null || awaiting || requestedPage + direction < 0
                || requestedPage + direction >= preview.pages() || ticks - lastSendTick < 10) return;
        requestedPage += direction;
        sendPreview();
    }

    private void sendPreview() {
        if (!validAmount || waitingForAction || ticks - lastSendTick < 10) return;
        awaiting = true;
        lastSendTick = ticks;
        getMenu().requestBatchPreview(output, amount.getValue(), previewId, requestedPage);
    }

    @Override
    public void containerTick() {
        super.containerTick();
        ticks++;
        String json = getMenu().batchPlanJson;
        if (!lastJson.equals(json)) {
            lastJson = json;
            var response = BatchPlanPreview.decode(json);
            if (!submitted && response != null && validAmount && response.id().equals(previewId)
                    && response.output().equals(BatchItemIdentity.token(output).toString())
                    && response.amount().equals(amount.getValue().strip())
                    && (response.page() == requestedPage || response.rows().isEmpty())) {
                requestedPage = response.page();
                preview = response;
                materialKeys = response.rows().stream().map(BatchPlanPreview.Material::key).toList();
                selectedMaterial = 0;
                gridScroll = 0;
                detailScroll = 0;
                status = response.status();
                receivedTick = ticks;
                awaiting = false;
                updateDetails();
                if (status.equals("stale")) refreshPlan();
            }
        }
        if (waitingForAction && !previousActionResult.equals(getMenu().batchActionStatus)
                && !getMenu().getBatchActionStatus().isBlank()) {
            status = getMenu().getBatchActionStatus();
            waitingForAction = false;
        }
        if (waitingForAction && ticks - actionSendTick >= 100) {
            status = "network";
            waitingForAction = false;
        }
        if (!submitted && validAmount && ticks - lastEditTick >= 10) {
            if (!awaiting && preview != null && ticks - receivedTick >= 80) refreshPlan();
            if ((!awaiting && (preview == null || status.equals("busy")))
                    || awaiting && ticks - lastSendTick >= 40) sendPreview();
        }
        updateButtons();
    }

    private void updateButtons() {
        if (submit == null) return;
        submit.active = validAmount && !submitted && !awaiting && preview != null
                && preview.status().equals("ready") && ticks - receivedTick <= 80;
        amount.setEditable(!waitingForAction);
        refresh.active = validAmount && !waitingForAction && ticks - lastSendTick >= 10;
        previousPage.active = !awaiting && preview != null && requestedPage > 0;
        nextPage.active = !awaiting && preview != null && requestedPage + 1 < preview.pages();
        manageOrders.active = !waitingForAction;
    }

    private void submit() {
        validateAmount();
        updateButtons();
        if (!submit.active) return;
        beginAction();
        getMenu().sendBatchRequest(output, amount.getValue(), previewId);
        updateButtons();
    }

    private void beginAction() {
        submitted = true;
        waitingForAction = true;
        awaiting = false;
        actionSendTick = ticks;
        previousActionResult = getMenu().batchActionStatus;
        status = "submitting";
    }

    @Override
    public void onClose() { returnToParent(); }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == 257 || keyCode == 335) && submit.active) {
            submit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void drawBG(GuiGraphics graphics, int left, int top, int mouseX, int mouseY, float partialTick) {
        BackgroundGenerator.draw(imageWidth, imageHeight, graphics, left, top);
        inset(graphics, left + 12, top + 24, imageWidth - 24, 20);
        inset(graphics, left + 12, top + 57, imageWidth - 102, 20);
        inset(graphics, left + 11, top + layout.detailTop() - 1, imageWidth - 22,
                layout.detailBottom() - layout.detailTop() + 2);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        graphics.drawString(font, text("title", "戴森合成请求"), left, top + 8, TEXT, false);
        AEKeyRendering.drawInGui(minecraft, graphics, left + 2, top + 26, output);
        clippedName(graphics, output, left + 24, top + 30, imageWidth - 50);
        graphics.drawString(font, text("amount", "本次数量"), left, top + 47, TEXT, false);
        graphics.drawString(font, text("materials", "材料计划（只读）"), left, top + 81, TEXT, false);
        if (preview != null) graphics.drawCenteredString(font, (requestedPage + 1) + "/" + preview.pages(),
                left + imageWidth - 61, top + 81, TEXT);
        int hovered = renderMaterials(graphics, mouseX, mouseY);
        if (hovered >= 0 && hovered != selectedMaterial) {
            selectedMaterial = hovered;
            detailScroll = 0;
            updateDetails();
        }
        if (preview != null && !preview.rows().isEmpty() && selectedMaterial < materialKeys.size()) {
            AEItemKey selected = materialKeys.get(selectedMaterial);
            if (selected != null) clippedName(graphics, selected, left + 3,
                    top + layout.detailTop() + 2, imageWidth - 30);
        }
        int detailTop = top + layout.detailTop() + 14;
        int detailBottom = top + layout.detailBottom();
        graphics.enableScissor(left + 2, detailTop, left + imageWidth - 26, detailBottom);
        for (int index = detailScroll; index < detailLines.size(); index++) {
            int lineY = detailTop + (index - detailScroll) * (font.lineHeight + 1);
            if (lineY + font.lineHeight > detailBottom) break;
            graphics.drawString(font, detailLines.get(index), left + 3, lineY, TEXT, false);
        }
        graphics.disableScissor();
        Component message = !validAmount ? statusText("invalid") : awaiting ? statusText("calculating") : statusText(status);
        graphics.drawString(font, message, left, top + layout.statusTop(), TEXT, false);
        if (mouseY >= top + 24 && mouseY < top + 44 && mouseX >= left && mouseX < left + imageWidth - 24) {
            drawTooltip(graphics, mouseX, mouseY, itemTooltip(output));
        } else if (hovered >= 0) {
            drawTooltip(graphics, mouseX, mouseY, materialTooltip(hovered));
        } else if (mouseY >= top + layout.detailTop() && mouseY <= detailBottom
                && mouseX >= left && mouseX < left + imageWidth - 24 && preview != null && !preview.rows().isEmpty()) {
            drawTooltip(graphics, mouseX, mouseY, materialTooltip(selectedMaterial));
        }
    }

    private int renderMaterials(GuiGraphics graphics, int mouseX, int mouseY) {
        int hovered = -1;
        int left = getGuiLeft() + 12;
        int top = getGuiTop() + layout.gridTop();
        int first = gridScroll * layout.columns();
        for (int slot = 0; slot < layout.columns() * layout.gridRows(); slot++) {
            int index = first + slot;
            int slotLeft = left + slot % layout.columns() * 18;
            int slotTop = top + slot / layout.columns() * 18;
            inset(graphics, slotLeft, slotTop, 18, 18);
            if (preview == null || index >= preview.rows().size()) continue;
            var material = preview.rows().get(index);
            AEItemKey key = materialKeys.get(index);
            if (key != null) AEKeyRendering.drawInGui(minecraft, graphics, slotLeft + 1, slotTop + 1, key);
            int marker = !material.missing().equals("0") ? 0xFFB72F2F
                    : !material.craftable().equals("0") ? 0xFF3977A8 : 0xFF477C43;
            graphics.fill(slotLeft + 13, slotTop + 13, slotLeft + 17, slotTop + 17, marker);
            if (index == selectedMaterial) graphics.renderOutline(slotLeft, slotTop, 18, 18, 0xFF335C88);
            if (mouseX >= slotLeft && mouseX < slotLeft + 18 && mouseY >= slotTop && mouseY < slotTop + 18) hovered = index;
        }
        return hovered;
    }

    private void updateDetails() {
        if (preview == null || preview.rows().isEmpty()) {
            detailLines = List.of();
            return;
        }
        List<FormattedCharSequence> lines = new ArrayList<>();
        AEItemKey selected = materialKeys.get(selectedMaterial);
        if (selected != null && selected.getItem() instanceof CompressedItem) {
            lines.addAll(font.split(compressionLevel(selected), imageWidth - 34));
        }
        for (Component line : amounts(preview.rows().get(selectedMaterial))) lines.addAll(font.split(line, imageWidth - 34));
        detailLines = List.copyOf(lines);
    }

    private List<Component> materialTooltip(int index) {
        List<Component> lines = new ArrayList<>();
        AEItemKey key = materialKeys.get(index);
        if (key != null) lines.addAll(itemTooltip(key));
        lines.addAll(amounts(preview.rows().get(index)));
        lines.add(text("scroll_hint", "滚轮浏览材料与计划详情；预览不会扣料。"));
        return lines;
    }

    private static List<Component> itemTooltip(AEItemKey key) {
        List<Component> lines = new ArrayList<>(AEKeyRendering.getTooltip(key));
        if (key.getItem() instanceof CompressedItem) lines.add(compressionLevel(key));
        return lines;
    }

    private static Component compressionLevel(AEItemKey key) {
        return text("compression_level", "完整压缩等级：%s", CompressedItem.getLevel(key.toStack()).toString());
    }

    private static List<Component> amounts(BatchPlanPreview.Material material) {
        return List.of(text("needed", "本次需要：%s", material.needed()),
                text("available", "当前可用：%s", material.available()),
                text("missing", "仍然缺少：%s", material.missing()),
                text("craftable", "计划合成：%s", material.craftable()));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (preview != null && mouseX >= getGuiLeft() + 12 && mouseX < getGuiLeft() + imageWidth - 12) {
            int direction = vertical > 0 ? -1 : vertical < 0 ? 1 : 0;
            double localY = mouseY - getGuiTop();
            if (localY >= layout.gridTop() && localY < layout.detailTop()) {
                int maxRow = Math.max(0, (preview.rows().size() + layout.columns() - 1)
                        / layout.columns() - layout.gridRows());
                int next = Math.clamp(gridScroll + direction, 0, maxRow);
                if (next != gridScroll) gridScroll = next;
                else if (direction != 0) page(direction);
                return true;
            }
            if (localY >= layout.detailTop() && localY < layout.detailBottom()) {
                int visible = Math.max(1, (layout.detailBottom() - layout.detailTop() - 14) / (font.lineHeight + 1));
                detailScroll = Math.clamp(detailScroll + direction, 0, Math.max(0, detailLines.size() - visible));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    private void clippedName(GuiGraphics graphics, AEItemKey key, int left, int top, int width) {
        graphics.enableScissor(left, top, left + width, top + font.lineHeight);
        graphics.drawString(font, key.toStack().getHoverName(), left, top, TEXT, false);
        graphics.disableScissor();
    }

    private static void inset(GuiGraphics graphics, int left, int top, int width, int height) {
        graphics.fill(left, top, left + width, top + height, 0xFF8B8B8B);
        graphics.fill(left + 1, top + 1, left + width - 1, top + height - 1, 0xFFE7E7E7);
        graphics.hLine(left, left + width - 1, top, 0xFF555555);
        graphics.vLine(left, top, top + height - 1, 0xFF555555);
        graphics.hLine(left + 1, left + width - 1, top + height - 1, 0xFFFFFFFF);
        graphics.vLine(left + width - 1, top + 1, top + height - 1, 0xFFFFFFFF);
    }

    private static Component text(String key, String fallback, Object... arguments) {
        return Component.translatableWithFallback("gui.dysoncubeproject.ae2.batchplan." + key, fallback, arguments);
    }

    private static Component statusText(String status) {
        return switch (status) {
            case "ready" -> text("ready", "计划就绪；提交时重新校验");
            case "inputs" -> text("inputs", "材料不足；查看红色材料格");
            case "units" -> text("units", "网络缺少戴森合成与并行组件");
            case "power" -> text("power", "网络能源不足");
            case "network" -> text("network", "网络不可访问或无操作权限");
            case "recipe" -> text("recipe", "没有安全可用的合成样板");
            case "busy" -> text("busy", "请求过快，稍后重试");
            case "stale" -> text("stale", "预览已过期，请刷新计划");
            case "submitting" -> text("submitting", "正在提交服务端请求");
            case "committed" -> text("committed", "已完成，产物已存入网络");
            case "pending" -> text("pending", "产物等待交付，可继续交付");
            case "refund_pending" -> text("refund_pending", "原料等待退回网络");
            case "refunded" -> text("refunded", "请求已取消，原料已退回");
            case "review" -> text("review_status", "异常订单需要人工核对");
            case "review_resolved" -> text("review_resolved", "已确认人工核对");
            case "no_pending" -> text("no_pending", "没有待恢复订单");
            case "invalid", "unknown_item" -> text("invalid", "物品或数量无效");
            default -> text("calculating", "正在获取服务端材料计划");
        };
    }

    private static final class RequestButton extends Button {
        private RequestButton(int left, int top, int width, int height, Component message, OnPress onPress) {
            super(left, top, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int color = !active ? 0xFFC3C3C3 : isHoveredOrFocused() ? 0xFFE8E8F0 : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF555555);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            graphics.hLine(getX() + 1, getX() + getWidth() - 2, getY() + 1, 0xFFFFFFFF);
            var font = Minecraft.getInstance().font;
            renderScrollingString(graphics, font, getMessage(), getX() + 3, getY(),
                    getX() + getWidth() - 3, getY() + getHeight(), active ? TEXT : 0x777777);
        }
    }
}
