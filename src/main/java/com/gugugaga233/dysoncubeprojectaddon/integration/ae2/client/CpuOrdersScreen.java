package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.client.gui.AESubScreen;
import appeng.client.gui.style.BackgroundGenerator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CpuOrderPage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class CpuOrdersScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    static final String STYLE_PATH = "/screens/dysoncubeproject_cpu_orders.json";
    private static final int TEXT = 0x303030;
    private static final int RESPONSE_TIMEOUT = 100;
    private static final int REQUEST_COOLDOWN = 10;
    private final CpuOrderSelectionState selection = new CpuOrderSelectionState();
    private final List<OrderRowButton> rowButtons = new ArrayList<>();
    private BatchOrdersLayout layout;
    private Button previous;
    private Button next;
    private Button refresh;
    private Button pauseResume;
    private Button cancel;
    private List<FormattedCharSequence> detailLines = List.of();
    private List<Component> detailTooltips = List.of();
    private String lastJson;
    private String previousActionResult;
    private String actionMessage = "";
    private int requestedPage;
    private int listScroll;
    private int detailScroll;
    private int ticks;
    private int lastRequestTick = -REQUEST_COOLDOWN;
    private int actionTick = -REQUEST_COOLDOWN;
    private boolean polling;
    private boolean refreshAfterAction;

    CpuOrdersScreen(DysonAETerminalScreen parent) {
        super(parent, STYLE_PATH);
    }

    @Override
    protected void init() {
        layout = BatchOrdersLayout.fit(width, height, font.lineHeight);
        imageWidth = layout.width();
        imageHeight = layout.height();
        super.init();
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        int contentWidth = imageWidth - 24;
        int navigation = top + layout.navigationTop();
        previous = button(left, navigation, 24, "previous", "<", ignored -> loadPage(requestedPage - 1));
        next = button(left + 28, navigation, 24, "next", ">", ignored -> loadPage(requestedPage + 1));
        refresh = button(left + contentWidth - 82, navigation, 82, "refresh", "刷新订单",
                ignored -> loadPage(requestedPage));
        rowButtons.clear();
        for (int index = 0; index < layout.visibleRows(); index++) {
            rowButtons.add(addRenderableWidget(new OrderRowButton(index, left,
                    top + layout.listTop() + index * layout.rowHeight(), contentWidth - 5, layout.rowHeight() - 1)));
        }
        int half = (contentWidth - 4) / 2;
        pauseResume = button(left, top + layout.actionsTop(), half, "pause", "暂停所选订单", ignored -> {
            synchronizePage();
            var row = selection.selected();
            if (row != null) act(row.suspended() ? "resume" : "pause");
        });
        cancel = button(left + half + 4, top + layout.actionsTop(), contentWidth - half - 4,
                "cancel", "取消所选订单", ignored -> act("cancel"));
        cancel.setTooltip(Tooltip.create(text("cancel_help", "仅在所选订单允许取消时可用；不会取消其他订单。")));
        button(left, top + layout.backTop(), contentWidth, "back", "返回终端", ignored -> returnToParent());
        if (!polling) {
            polling = true;
            requestPage(requestedPage);
        } else {
            selection.clearSelection();
            updateDetails();
            updateButtons();
        }
    }

    private Button button(int left, int top, int width, String key, String fallback, Button.OnPress action) {
        return addRenderableWidget(new OrderButton(left, top, width, text(key, fallback), action));
    }

    private void loadPage(int page) {
        if (page < 0 || selection.awaitingAction || selection.awaitingPage || refreshAfterAction
                || !cooledDown()) return;
        requestPage(page);
    }

    private void requestPage(int page) {
        requestedPage = page;
        selection.requestPage(CpuOrderPage.decode(getMenu().cpuOrdersJson));
        listScroll = 0;
        detailScroll = 0;
        lastJson = getMenu().cpuOrdersJson;
        lastRequestTick = ticks;
        getMenu().requestCpuOrders(page);
        updateDetails();
        updateButtons();
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (!polling) return;
        ticks++;
        if (!getMenu().getLinkStatus().connected()) {
            invalidate("network");
            return;
        }
        if (selection.awaitingAction && !Objects.equals(previousActionResult, getMenu().cpuOrderActionStatus)
                && !getMenu().getCpuOrderActionStatus().isBlank()) {
            actionMessage = getMenu().getCpuOrderActionStatus();
            selection.unavailable();
            refreshAfterAction = true;
            updateDetails();
        }
        if (refreshAfterAction && cooledDown()) {
            refreshAfterAction = false;
            requestPage(requestedPage);
        }
        synchronizePage();
        if ((selection.awaitingPage && ticks - lastRequestTick >= RESPONSE_TIMEOUT)
                || (selection.awaitingAction && ticks - actionTick >= RESPONSE_TIMEOUT)) {
            invalidate("timeout");
        }
        updateButtons();
    }

    private void synchronizePage() {
        String json = getMenu().cpuOrdersJson;
        if (Objects.equals(lastJson, json)) return;
        lastJson = json;
        var response = CpuOrderPage.decode(json);
        if (response == null) {
            if (json != null && !json.isBlank() || !selection.awaitingPage) {
                invalidate(json == null || json.isBlank() ? "stale_order" : "invalid");
            }
            return;
        }
        if (selection.receive(response)) {
            if (response.status().equals("ready")) requestedPage = response.page();
            listScroll = 0;
            detailScroll = 0;
            updateDetails();
            updateButtons();
        }
    }

    private void invalidate(String status) {
        selection.unavailable();
        refreshAfterAction = false;
        actionMessage = status;
        listScroll = 0;
        detailScroll = 0;
        updateDetails();
        updateButtons();
    }

    private void updateButtons() {
        if (refresh == null) return;
        boolean connected = getMenu().getLinkStatus().connected();
        boolean idle = !selection.awaitingPage && !selection.awaitingAction && !refreshAfterAction;
        boolean cooledDown = cooledDown();
        boolean ready = selection.page != null && selection.page.status().equals("ready");
        refresh.active = connected && idle && cooledDown;
        previous.active = connected && idle && cooledDown && ready && requestedPage > 0;
        next.active = connected && idle && cooledDown && ready && requestedPage + 1 < selection.page.pages();
        var selected = selection.selected();
        boolean suspended = selected != null && selected.suspended();
        pauseResume.setMessage(suspended ? text("resume", "继续所选订单") : text("pause", "暂停所选订单"));
        pauseResume.active = connected && cooledDown && selection.canAct(suspended ? "resume" : "pause");
        cancel.active = connected && cooledDown && selection.canAct("cancel");
        for (OrderRowButton button : rowButtons) {
            var row = visibleRow(button.slot);
            button.active = connected && idle && ready && row != null;
            button.setMessage(row == null ? Component.empty() : Component.literal(row.itemName()));
        }
    }

    private void select(int slot) {
        synchronizePage();
        if (!getMenu().getLinkStatus().connected()) {
            invalidate("network");
            return;
        }
        var row = visibleRow(slot);
        if (row == null || !selection.select(row.cpu(), row.id())) return;
        detailScroll = 0;
        actionMessage = "";
        updateDetails();
        updateButtons();
    }

    private void act(String action) {
        synchronizePage();
        if (!getMenu().getLinkStatus().connected()) {
            invalidate("network");
            return;
        }
        if (!cooledDown()) return;
        var command = selection.beginAction(action);
        if (command == null) return;
        previousActionResult = getMenu().cpuOrderActionStatus;
        actionMessage = "";
        actionTick = ticks;
        getMenu().sendCpuOrderAction(command.snapshotId(), command.cpuId(), command.requestId(), command.action());
        updateDetails();
        updateButtons();
    }

    private boolean cooledDown() {
        return CpuOrderUiText.cooledDown(ticks, lastRequestTick, actionTick);
    }

    private CpuOrderPage.Row visibleRow(int slot) {
        int index = listScroll + slot;
        return selection.page == null || index < 0 || index >= selection.page.rows().size()
                ? null : selection.page.rows().get(index);
    }

    private static Component stateText(CpuOrderPage.Row row) {
        return (row.suspended() ? text("suspended", "已暂停") : text("running", "未暂停"))
                .copy().withStyle(row.suspended() ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.DARK_GREEN);
    }

    private void updateDetails() {
        var row = selection.selected();
        var details = row == null ? List.of(text("select", "选择一单查看完整产品、CPU、数量及可用操作。"),
                text("scope", "仅管理戴森 CPU 多订单；独立请求订单请使用终端的另一个订单按钮。"))
                : CpuOrderUiText.rowDetails(row);
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Component> tooltips = new ArrayList<>();
        for (Component detail : details) {
            var wrapped = font.split(detail, imageWidth - 36);
            lines.addAll(wrapped);
            for (int index = 0; index < wrapped.size(); index++) tooltips.add(detail);
        }
        detailLines = List.copyOf(lines);
        detailTooltips = List.copyOf(tooltips);
        detailScroll = Math.clamp(detailScroll, 0, Math.max(0, detailLines.size() - layout.detailRows()));
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    protected void onReturnToParent() {
        stopPolling();
    }

    @Override
    public void removed() {
        stopPolling();
        super.removed();
    }

    private void stopPolling() {
        selection.unavailable();
        refreshAfterAction = false;
        detailLines = List.of();
        detailTooltips = List.of();
        listScroll = 0;
        detailScroll = 0;
        if (!polling) return;
        polling = false;
        getMenu().closeCpuOrders();
    }

    @Override
    public void drawBG(GuiGraphics graphics, int left, int top, int mouseX, int mouseY, float partialTick) {
        BackgroundGenerator.draw(imageWidth, imageHeight, graphics, left, top);
        graphics.fill(left + 11, top + layout.detailTop() - 1, left + imageWidth - 11,
                top + layout.detailBottom() + 1, 0xFF777777);
        graphics.fill(left + 12, top + layout.detailTop(), left + imageWidth - 12,
                top + layout.detailBottom(), 0xFFE7E7E7);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        clippedText(graphics, text("title", "CPU多单管理"), left, top + 8, imageWidth - 24);
        Component pageLabel = selection.page == null || !selection.page.status().equals("ready")
                ? Component.literal("—")
                : text("page", "%s/%s · %s 单", requestedPage + 1, selection.page.pages(), selection.page.total());
        clippedText(graphics, pageLabel, left + 59, top + layout.navigationTop() + 4, imageWidth - 171);
        if (selection.page != null && selection.page.status().equals("ready") && selection.page.rows().isEmpty()) {
            clippedText(graphics, text("empty", "当前网络没有可管理的戴森 CPU 多订单。"),
                    left + 3, top + layout.listTop() + 5, imageWidth - 30);
        }
        int detailTop = top + layout.detailTop() + 3;
        graphics.enableScissor(left + 3, detailTop, left + imageWidth - 32, top + layout.detailBottom() - 2);
        try {
            for (int index = 0; index < layout.detailRows() && detailScroll + index < detailLines.size(); index++) {
                graphics.drawString(font, detailLines.get(detailScroll + index), left + 3,
                        detailTop + index * (font.lineHeight + 2), TEXT, false);
            }
        } finally {
            graphics.disableScissor();
        }
        scrollbar(graphics, left + imageWidth - 27, top + layout.detailTop() + 2,
                layout.detailBottom() - layout.detailTop() - 4, detailScroll, layout.detailRows(), detailLines.size());
        if (selection.page != null) {
            scrollbar(graphics, left + imageWidth - 27, top + layout.listTop(),
                    layout.listBottom() - layout.listTop(), listScroll, layout.visibleRows(), selection.page.rows().size());
        }
        Component message = statusText();
        clippedText(graphics, message, left, top + layout.statusTop(), imageWidth - 24);
        double localX = mouseX - getGuiLeft();
        double localY = mouseY - top;
        if (layout.inDetails(localX, localY) && selection.selected() != null) {
            int line = detailScroll + Math.max(0, (mouseY - detailTop) / (font.lineHeight + 2));
            if (line < detailTooltips.size()) showTooltip(graphics, mouseX, mouseY, List.of(detailTooltips.get(line)));
        } else if (layout.inList(localX, localY)) {
            var row = visibleRow((int) (localY - layout.listTop()) / layout.rowHeight());
            if (row != null) showTooltip(graphics, mouseX, mouseY, CpuOrderUiText.rowDetails(row));
        } else if (localX >= 12 && localX < imageWidth - 12
                && localY >= layout.statusTop() && localY < layout.statusTop() + font.lineHeight) {
            showTooltip(graphics, mouseX, mouseY, List.of(message));
        } else if (localX >= 71 && localX < imageWidth - 100 && localY >= layout.navigationTop()
                && localY < layout.navigationTop() + 18) {
            showTooltip(graphics, mouseX, mouseY, List.of(pageLabel));
        }
    }

    private void showTooltip(GuiGraphics graphics, int mouseX, int mouseY, List<Component> lines) {
        drawTooltip(graphics, mouseX, mouseY, AE2ExactAmountTooltip.wrapLines(lines, font, width));
    }

    private void clippedText(GuiGraphics graphics, Component text, int left, int top, int width) {
        graphics.enableScissor(left, top, left + width, top + font.lineHeight);
        try {
            graphics.drawString(font, text, left, top, TEXT, false);
        } finally {
            graphics.disableScissor();
        }
    }

    private static void scrollbar(GuiGraphics graphics, int left, int top, int height,
                                  int offset, int visible, int total) {
        if (total <= visible) return;
        graphics.fill(left, top, left + 3, top + height, 0xFFBBBBBB);
        int thumb = Math.max(5, height * visible / total);
        int position = top + (height - thumb) * offset / (total - visible);
        graphics.fill(left, position, left + 3, position + thumb, 0xFF555555);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int direction = vertical > 0 ? -1 : vertical < 0 ? 1 : 0;
        double localX = mouseX - getGuiLeft();
        double localY = mouseY - getGuiTop();
        if (layout.inDetails(localX, localY)) {
            detailScroll = Math.clamp(detailScroll + direction, 0, Math.max(0, detailLines.size() - layout.detailRows()));
            return true;
        }
        if (layout.inList(localX, localY) && selection.page != null) {
            listScroll = Math.clamp(listScroll + direction, 0,
                    Math.max(0, selection.page.rows().size() - layout.visibleRows()));
            updateButtons();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    private Component statusText() {
        if (selection.awaitingAction) return text("sending", "正在处理所选 CPU 订单，请等待响应。");
        if (selection.awaitingPage || refreshAfterAction) return text("loading", "正在获取当前网络的戴森 CPU 多订单。");
        String status = selection.page != null && !selection.page.status().equals("ready")
                ? selection.page.status() : actionMessage;
        return switch (status) {
            case "updated" -> text("updated", "所选 CPU 订单已更新；后续操作请重新选择。");
            case "stale_order" -> text("stale_order", "订单或网络已变化，请刷新后重新选择。");
            case "network" -> text("network", "网络不可访问或没有操作权限；请刷新。");
            case "busy" -> text("busy", "操作过快，请稍后刷新并重新选择。");
            case "limit" -> text("limit", "CPU 订单超过显示预算；本页未显示完整列表，请稍后刷新。");
            case "timeout" -> text("timeout", "尚未收到响应；请刷新核对订单，勿重复操作。");
            case "invalid" -> text("invalid", "CPU 订单数据无效，请刷新。");
            default -> text("select", "选择一单查看完整产品、CPU、数量及可用操作。");
        };
    }

    private static Component text(String key, String fallback, Object... arguments) {
        return Component.translatableWithFallback("gui.dysoncubeproject.ae2.cpu_orders." + key, fallback, arguments);
    }

    private final class OrderRowButton extends Button {
        private final int slot;

        OrderRowButton(int slot, int left, int top, int width, int height) {
            super(left, top, width, height, Component.empty(), ignored -> CpuOrdersScreen.this.select(slot), DEFAULT_NARRATION);
            this.slot = slot;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            var row = visibleRow(slot);
            if (row == null) return;
            boolean selected = row.cpu().equals(selection.selectedCpu) && row.id().equals(selection.selectedId);
            int color = selected ? 0xFFBED3E5 : isHoveredOrFocused() ? 0xFFE5E5ED : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF777777);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            renderScrollingString(graphics, font, getMessage(), getX() + 4, getY() + 1,
                    getX() + getWidth() - 4, getY() + 1 + font.lineHeight, TEXT);
            Component summary = text("row", "CPU：%s · 数量：%s · %s",
                    Component.literal(row.cpuName()), Component.literal(row.amount()), stateText(row));
            renderScrollingString(graphics, font, summary, getX() + 4, getY() + font.lineHeight + 3,
                    getX() + getWidth() - 4, getY() + font.lineHeight * 2 + 3, TEXT);
        }
    }

    private static final class OrderButton extends Button {
        OrderButton(int left, int top, int width, Component message, OnPress onPress) {
            super(left, top, width, 18, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int color = !active ? 0xFFC3C3C3 : isHoveredOrFocused() ? 0xFFE8E8F0 : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF555555);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            renderScrollingString(graphics, Minecraft.getInstance().font, getMessage(), getX() + 3, getY(),
                    getX() + getWidth() - 3, getY() + getHeight(), active ? TEXT : 0x777777);
        }
    }
}
