package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.style.BackgroundGenerator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchOrderPage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class BatchOrdersScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    static final String STYLE_PATH = "/screens/dysoncubeproject_batch_orders.json";
    private static final int TEXT = 0x303030;
    private static final int RESPONSE_TIMEOUT = 100;
    private final Selection selection = new Selection();
    private final List<OrderRowButton> rowButtons = new ArrayList<>();
    private BatchOrdersLayout layout;
    private Button previous;
    private Button next;
    private Button refresh;
    private Button resume;
    private Button cancel;
    private Button review;
    private List<AEItemKey> rowKeys = List.of();
    private List<Component> details = List.of();
    private List<Component> detailTooltips = List.of();
    private List<FormattedCharSequence> detailLines = List.of();
    private String lastJson = "";
    private String previousActionResult = "";
    private String actionMessage = "";
    private int requestedPage;
    private int listScroll;
    private int detailScroll;
    private int ticks;
    private int lastRequestTick = -100;
    private int actionTick;
    private boolean polling;

    BatchOrdersScreen(DysonAETerminalScreen parent) {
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
            var row = new OrderRowButton(index, left, top + layout.listTop() + index * layout.rowHeight(),
                    contentWidth - 5, layout.rowHeight() - 1);
            rowButtons.add(addRenderableWidget(row));
        }
        int third = (contentWidth - 8) / 3;
        resume = button(left, top + layout.actionsTop(), third, "resume", "继续交付", ignored -> act("resume"));
        cancel = button(left + third + 4, top + layout.actionsTop(), third, "cancel", "取消并退款",
                ignored -> act("cancel"));
        review = button(left + (third + 4) * 2, top + layout.actionsTop(), contentWidth - (third + 4) * 2,
                "review", "人工核对", ignored -> act("review"));
        cancel.setTooltip(Tooltip.create(text("cancel_help", "仅取消选中的未完成扣料订单；开始交付产物后不能取消或退款。")));
        review.setTooltip(Tooltip.create(text("review_help", "请先人工核对，再点击两次确认。只清除异常标记，不退款、不补发。")));
        button(left, top + layout.backTop(), contentWidth, "back", "返回终端", ignored -> returnToParent());
        if (!polling) loadPage(requestedPage);
        else updateDetails();
        updateButtons();
    }

    private Button button(int left, int top, int width, String key, String fallback, Button.OnPress action) {
        return addRenderableWidget(new OrderButton(left, top, width, 18, text(key, fallback), action));
    }

    private void loadPage(int page) {
        if (page < 0 || selection.awaitingAction || ticks - lastRequestTick < 10) return;
        requestedPage = page;
        selection.requestPage();
        rowKeys = List.of();
        listScroll = 0;
        detailScroll = 0;
        lastJson = getMenu().batchOrdersJson;
        lastRequestTick = ticks;
        polling = true;
        getMenu().requestBatchOrders(page);
        updateDetails();
        updateButtons();
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (!polling) return;
        ticks++;
        if (selection.awaitingAction && !previousActionResult.equals(getMenu().batchActionStatus)
                && !getMenu().getBatchActionStatus().isBlank()) {
            actionMessage = getMenu().getBatchActionStatus();
            selection.awaitingAction = false;
            loadPage(requestedPage);
        }
        synchronizePage();
        if (!getMenu().getLinkStatus().connected() && !selection.awaitingAction) {
            selection.unavailable();
            actionMessage = "network";
            updateDetails();
        }
        if ((selection.awaitingPage && ticks - lastRequestTick >= RESPONSE_TIMEOUT)
                || (selection.awaitingAction && ticks - actionTick >= RESPONSE_TIMEOUT)) {
            selection.awaitingAction = false;
            selection.unavailable();
            actionMessage = "timeout";
            updateDetails();
        }
        updateButtons();
    }

    private void synchronizePage() {
        String json = getMenu().batchOrdersJson;
        if (!lastJson.equals(json)) {
            lastJson = json;
            var response = BatchOrderPage.decode(json);
            if (response != null && selection.receive(response)) {
                if (response.status().equals("ready")) requestedPage = response.page();
                rowKeys = response.rows().stream().map(BatchOrderPage.Row::key).toList();
                listScroll = 0;
                detailScroll = 0;
                updateDetails();
            } else if (response == null && ((json != null && !json.isBlank()) || !selection.awaitingPage)) {
                selection.unavailable();
                actionMessage = json == null || json.isBlank() ? "stale_order" : "invalid";
                updateDetails();
            }
        }
    }

    private void updateButtons() {
        if (refresh == null) return;
        boolean idle = !selection.awaitingPage && !selection.awaitingAction;
        boolean cooledDown = ticks - lastRequestTick >= 10;
        boolean ready = selection.page != null && selection.page.status().equals("ready");
        refresh.active = idle && cooledDown;
        previous.active = idle && cooledDown && ready && requestedPage > 0;
        next.active = idle && cooledDown && ready && requestedPage + 1 < selection.page.pages();
        resume.active = cooledDown && selection.canAct("resume");
        cancel.active = cooledDown && selection.canAct("cancel");
        review.active = cooledDown && selection.canAct("review");
        var selected = selection.selected();
        resume.setMessage(selected != null && selected.state().equals("REFUND_PENDING")
                ? text("resume_refund", "继续退款") : text("resume", "继续交付"));
        review.setMessage(selection.reviewArmed ? text("review_confirm", "再次点击确认") : text("review", "人工核对"));
        for (OrderRowButton button : rowButtons) {
            var row = visibleRow(button.slot);
            button.active = idle && row != null && selection.page.status().equals("ready");
            button.setMessage(row == null ? Component.empty() : itemName(row));
        }
    }

    private void select(int slot) {
        synchronizePage();
        var row = visibleRow(slot);
        if (row == null || !selection.select(row.id())) return;
        detailScroll = 0;
        actionMessage = "";
        updateDetails();
        updateButtons();
    }

    private void act(String action) {
        synchronizePage();
        if (!getMenu().getLinkStatus().connected()) {
            selection.unavailable();
            actionMessage = "network";
            updateDetails();
            updateButtons();
            return;
        }
        if (!selection.canAct(action) || ticks - lastRequestTick < 10) return;
        if (action.equals("review") && !selection.confirmReview()) {
            detailScroll = 0;
            updateDetails();
            updateButtons();
            return;
        }
        var row = selection.selected();
        String snapshotId = selection.page.id();
        previousActionResult = getMenu().batchActionStatus;
        actionMessage = "";
        actionTick = ticks;
        selection.beginAction();
        getMenu().sendBatchOrderAction(snapshotId, row.id(), action);
        updateDetails();
        updateButtons();
    }

    private BatchOrderPage.Row visibleRow(int slot) {
        int index = listScroll + slot;
        return selection.page == null || index >= selection.page.rows().size()
                ? null : selection.page.rows().get(index);
    }

    private Component itemName(BatchOrderPage.Row row) {
        int index = selection.page.rows().indexOf(row);
        AEItemKey key = index >= 0 && index < rowKeys.size() ? rowKeys.get(index) : null;
        return key == null ? Component.literal(row.item()) : key.toStack().getHoverName();
    }

    private List<Component> rowDetails(BatchOrderPage.Row row) {
        List<Component> lines = new ArrayList<>();
        if (row.state().equals("NEEDS_REVIEW")) {
            lines.add(text("review_warning", "人工确认只清除异常标记：不退款、不补发。"));
            if (selection.reviewArmed && row.id().equals(selection.selectedId)) {
                lines.add(text("review_armed", "已选择人工确认；核对无误后再次点击确认。"));
            }
        } else if (row.state().equals("OUTPUT_PENDING")) {
            lines.add(text("delivery_warning", "已进入产物交付，只能继续交付，不能取消或退款。"));
        } else if (row.state().equals("REFUND_PENDING")) {
            lines.add(text("refund_warning", "原料正在退回；“继续退款”只处理这一单的剩余退款。"));
        }
        lines.add(itemName(row));
        lines.add(text("state", "状态：%s", stateText(row.state())));
        lines.add(text("amount", "请求数量：%s", row.amount()));
        lines.add(text("remaining", "目标产物未交付：%s", row.remaining()));
        lines.add(text("output_kinds", "待交付物品种类：%s", row.outputKinds()));
        lines.add(text("refund_kinds", "托管原料种类：%s", row.refundKinds()));
        lines.add(text("request_id", "订单编号：%s", row.id()));
        lines.add(text("item_id", "物品标识：%s", row.item()));
        lines.add(text("scroll_hint", "滚轮浏览订单或完整详情；悬浮查看完整文本。"));
        return List.copyOf(lines);
    }

    private void updateDetails() {
        var row = selection.selected();
        details = row == null ? List.of(text("select", "点击一单查看完整数量和可用操作。")) : rowDetails(row);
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
        if (!polling) return;
        polling = false;
        selection.awaitingAction = false;
        selection.unavailable();
        getMenu().closeBatchOrders();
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
        clippedText(graphics, text("title", "当前终端订单"), left, top + 8, imageWidth - 24);
        Component pageLabel = selection.page == null || !selection.page.status().equals("ready") ? Component.literal("—")
                : text("page", "%s/%s · %s 单", requestedPage + 1, selection.page.pages(), selection.page.total());
        clippedText(graphics, pageLabel, left + 59, top + layout.navigationTop() + 4, imageWidth - 171);
        if (selection.page != null && selection.page.status().equals("ready") && selection.page.rows().isEmpty()) {
            clippedText(graphics, text("empty", "当前终端没有待处理订单。"), left + 3,
                    top + layout.listTop() + 5, imageWidth - 30);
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
        if (selection.page != null) scrollbar(graphics, left + imageWidth - 27, top + layout.listTop(),
                layout.listBottom() - layout.listTop(), listScroll, layout.visibleRows(), selection.page.rows().size());
        Component message = statusText();
        clippedText(graphics, message, left, top + layout.statusTop(), imageWidth - 24);
        double localX = mouseX - getGuiLeft();
        double localY = mouseY - top;
        if (layout.inDetails(localX, localY) && selection.selected() != null) {
            int line = detailScroll + Math.max(0, (mouseY - detailTop) / (font.lineHeight + 2));
            if (line < detailTooltips.size()) drawTooltip(graphics, mouseX, mouseY,
                    AE2ExactAmountTooltip.wrapLines(List.of(detailTooltips.get(line)), font, width));
        } else if (layout.inList(localX, localY)) {
            var row = visibleRow((int) (localY - layout.listTop()) / layout.rowHeight());
            if (row != null) drawTooltip(graphics, mouseX, mouseY,
                    AE2ExactAmountTooltip.wrapLines(rowDetails(row), font, width));
        } else if (localX >= 12 && localX < imageWidth - 12
                && localY >= layout.statusTop() && localY < layout.statusTop() + font.lineHeight) {
            drawTooltip(graphics, mouseX, mouseY, AE2ExactAmountTooltip.wrapLines(List.of(message), font, width));
        } else if (localX >= 71 && localX < imageWidth - 100 && localY >= layout.navigationTop()
                && localY < layout.navigationTop() + 18) {
            drawTooltip(graphics, mouseX, mouseY, AE2ExactAmountTooltip.wrapLines(List.of(pageLabel), font, width));
        }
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
        if (selection.awaitingAction) return text("sending", "正在处理所选订单，请等待响应。");
        if (selection.awaitingPage) return text("loading", "正在获取当前终端的订单。");
        if (selection.page != null && !selection.page.status().equals("ready")) {
            return switch (selection.page.status()) {
                case "busy" -> text("busy", "操作过快，请稍后刷新并重新选择。");
                case "invalid" -> text("invalid", "订单数据无效，请刷新。");
                default -> text("network", "网络不可访问或没有操作权限；请刷新。");
            };
        }
        return switch (actionMessage) {
            case "committed" -> text("committed", "所选订单交付完成。");
            case "pending" -> text("pending", "所选订单仍有产物等待交付。");
            case "refund_pending" -> text("refund_pending", "所选订单仍有原料等待退回。");
            case "refunded" -> text("refunded", "所选订单原料已退回。");
            case "review", "needs_review" -> text("needs_review", "所选订单需要人工核对。");
            case "review_resolved" -> text("review_resolved", "已确认人工核对；没有退款或补发。");
            case "stale_order" -> text("stale_order", "订单或网络已变化，请刷新后重新选择。");
            case "network" -> text("network", "网络不可访问或没有操作权限；请刷新。");
            case "power" -> text("power", "网络能源不足；补充能源后重新选择。");
            case "units" -> text("units", "网络缺少戴森合成与并行元件。");
            case "busy" -> text("busy", "操作过快，请稍后刷新并重新选择。");
            case "timeout" -> text("timeout", "尚未收到响应；请刷新核对订单，勿重复操作。");
            case "invalid" -> text("invalid", "订单数据无效，请刷新。");
            case "no_pending" -> text("empty", "当前终端没有待处理订单。");
            default -> text("select", "点击一单查看完整数量和可用操作。");
        };
    }

    private static Component stateText(String state) {
        return switch (state) {
            case "PREPARED" -> text("state.prepared", "已准备");
            case "EXTRACTING" -> text("state.extracting", "扣料待恢复");
            case "OUTPUT_PENDING" -> text("state.output_pending", "等待交付");
            case "REFUND_PENDING" -> text("state.refund_pending", "等待退款");
            case "NEEDS_REVIEW" -> text("state.needs_review", "需要人工核对");
            default -> Component.literal(state);
        };
    }

    private static Component text(String key, String fallback, Object... arguments) {
        return Component.translatableWithFallback("gui.dysoncubeproject.ae2.batch.orders." + key, fallback, arguments);
    }

    static final class Selection {
        private BatchOrderPage.Response page;
        private String selectedId = "";
        private String previousSnapshot = "";
        private boolean awaitingPage = true;
        private boolean awaitingAction;
        private boolean reviewArmed;

        void requestPage() {
            if (page != null) previousSnapshot = page.id();
            unavailable();
            awaitingPage = true;
        }

        boolean receive(BatchOrderPage.Response response) {
            if (response == null || awaitingPage && response.status().equals("ready")
                    && response.id().equals(previousSnapshot)) return false;
            if (response.equals(page)) return false;
            page = response;
            selectedId = "";
            reviewArmed = false;
            awaitingPage = false;
            return true;
        }

        boolean select(String id) {
            if (awaitingPage || awaitingAction || page == null || !page.status().equals("ready")
                    || page.rows().stream().noneMatch(row -> row.id().equals(id))) return false;
            selectedId = id;
            reviewArmed = false;
            return true;
        }

        BatchOrderPage.Row selected() {
            return page == null ? null : page.rows().stream()
                    .filter(row -> row.id().equals(selectedId)).findFirst().orElse(null);
        }

        boolean canAct(String action) {
            var row = selected();
            if (awaitingPage || awaitingAction || row == null || !page.status().equals("ready")) return false;
            return switch (action) {
                case "resume" -> List.of("PREPARED", "EXTRACTING", "OUTPUT_PENDING", "REFUND_PENDING").contains(row.state());
                case "cancel" -> row.state().equals("PREPARED") || row.state().equals("EXTRACTING");
                case "review" -> row.state().equals("NEEDS_REVIEW");
                default -> false;
            };
        }

        boolean confirmReview() {
            if (!canAct("review")) return false;
            if (reviewArmed) return true;
            reviewArmed = true;
            return false;
        }

        void beginAction() {
            awaitingAction = true;
            selectedId = "";
            reviewArmed = false;
        }

        void unavailable() {
            page = null;
            selectedId = "";
            reviewArmed = false;
            awaitingPage = false;
        }
    }

    private final class OrderRowButton extends Button {
        private final int slot;

        OrderRowButton(int slot, int left, int top, int width, int height) {
            super(left, top, width, height, Component.empty(), ignored -> BatchOrdersScreen.this.select(slot), DEFAULT_NARRATION);
            this.slot = slot;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            var row = visibleRow(slot);
            if (row == null) return;
            boolean selected = row.id().equals(selection.selectedId);
            int color = selected ? 0xFFBED3E5 : isHoveredOrFocused() ? 0xFFE5E5ED : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF777777);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            AEItemKey key = rowKeys.get(listScroll + slot);
            if (key != null) AEKeyRendering.drawInGui(minecraft, graphics, getX() + 3, getY() + (getHeight() - 16) / 2, key);
            renderScrollingString(graphics, font, getMessage(), getX() + 24, getY() + 1,
                    getX() + getWidth() - 4, getY() + 1 + font.lineHeight, TEXT);
            renderScrollingString(graphics, font, stateText(row.state()), getX() + 24, getY() + font.lineHeight + 3,
                    getX() + getWidth() - 4, getY() + font.lineHeight * 2 + 3, TEXT);
        }
    }

    private static final class OrderButton extends Button {
        OrderButton(int left, int top, int width, int height, Component message, OnPress onPress) {
            super(left, top, width, height, message, onPress, DEFAULT_NARRATION);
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
