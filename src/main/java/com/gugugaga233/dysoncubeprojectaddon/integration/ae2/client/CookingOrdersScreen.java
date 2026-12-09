package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.style.BackgroundGenerator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingOrderPage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class CookingOrdersScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    private static final String STYLE_PATH = "/screens/dysoncubeproject_cooking_orders.json";
    private static final int TEXT = 0x303030;
    private static final int RESPONSE_TIMEOUT = 100;
    private final CookingOrdersSelection selection = new CookingOrdersSelection();
    private final List<OrderRowButton> rowButtons = new ArrayList<>();
    private CookingOrdersLayout layout;
    private Button previous;
    private Button next;
    private Button refresh;
    private Button resume;
    private Button cancel;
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
    private int lastActionTick = -100;
    private int actionTick;
    private int queuedPage = -1;
    private boolean opened;
    private boolean closeSent;

    CookingOrdersScreen(DysonAETerminalScreen parent) {
        super(parent, STYLE_PATH);
    }

    @Override
    protected void init() {
        layout = CookingOrdersLayout.fit(width, height, font.lineHeight);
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
            OrderRowButton row = new OrderRowButton(index, left, top + layout.listTop() + index * layout.rowHeight(),
                    contentWidth - 5, layout.rowHeight() - 1);
            rowButtons.add(addRenderableWidget(row));
        }
        int third = (contentWidth - 8) / 3;
        resume = button(left, top + layout.actionsTop(), third, "resume", "继续处理",
                ignored -> act(CookingOrdersSelection.Action.RESUME));
        cancel = button(left + third + 4, top + layout.actionsTop(), third, "cancel", "取消并退回材料",
                ignored -> act(CookingOrdersSelection.Action.CANCEL));
        button(left + (third + 4) * 2, top + layout.actionsTop(), contentWidth - (third + 4) * 2,
                "back", "返回终端", ignored -> returnToParent());
        resume.setTooltip(Tooltip.create(text("resume_help", "只继续所选订单的处理、产物交付或原料退回，不会创建新订单。")));
        cancel.setTooltip(Tooltip.create(text("cancel_help", "仅 PREPARED 和 ACQUIRING 阶段允许取消；进入提交后不能退款。")));
        if (!opened) {
            opened = true;
            loadPage(0);
        } else {
            updateDetails();
        }
        updateButtons();
    }

    private Button button(int left, int top, int width, String key, String fallback, Button.OnPress action) {
        return addRenderableWidget(new OrderButton(left, top, width, 18, text(key, fallback), action));
    }

    private void loadPage(int page) {
        loadPage(page, false);
    }

    private void loadPage(int page, boolean preserveActionMessage) {
        if (page < 0 || selection.awaitingAction()) return;
        requestedPage = page;
        selection.beginPageRequest();
        listScroll = 0;
        detailScroll = 0;
        if (!preserveActionMessage) actionMessage = "";
        if (!getMenu().getLinkStatus().connected()) {
            queuedPage = -1;
            selection.unavailable();
            actionMessage = "network";
            updateDetails();
            updateButtons();
            return;
        }
        if (ticks - lastRequestTick < 10) {
            queuedPage = page;
            updateDetails();
            updateButtons();
            return;
        }
        sendPage(page);
    }

    private void sendPage(int page) {
        queuedPage = -1;
        lastJson = getMenu().cookingOrdersJson;
        lastRequestTick = ticks;
        getMenu().requestCookingOrders(page);
        updateDetails();
        updateButtons();
    }

    @Override
    public void containerTick() {
        super.containerTick();
        ticks++;
        synchronizePage();
        String actionResult = getMenu().cookingActionStatus;
        if (selection.awaitingAction() && !Objects.equals(previousActionResult, actionResult)) {
            actionMessage = getMenu().getCookingActionStatus();
            selection.finishAction();
            loadPage(requestedPage, true);
        } else if (selection.awaitingAction() && ticks - actionTick >= RESPONSE_TIMEOUT) {
            selection.unavailable();
            actionMessage = "timeout";
            updateDetails();
        }
        if (!getMenu().getLinkStatus().connected() && !selection.awaitingAction()
                && (selection.page() != null || selection.awaitingPage())) {
            queuedPage = -1;
            selection.unavailable();
            actionMessage = "network";
            updateDetails();
        }
        if (selection.awaitingPage() && queuedPage < 0 && ticks - lastRequestTick >= RESPONSE_TIMEOUT) {
            selection.unavailable();
            actionMessage = "timeout";
            updateDetails();
        }
        if (queuedPage >= 0 && ticks - lastRequestTick >= 10 && getMenu().getLinkStatus().connected()) {
            sendPage(queuedPage);
        }
        updateButtons();
    }

    private void synchronizePage() {
        String json = getMenu().cookingOrdersJson;
        if (Objects.equals(lastJson, json)) return;
        lastJson = json;
        CookingOrderPage.Response response = CookingOrderPage.decode(json);
        if (response != null && selection.receive(response)) {
            if (response.status().equals("ready")) requestedPage = response.page();
            listScroll = 0;
            detailScroll = 0;
            if (!response.status().equals("ready")) actionMessage = response.status();
            updateDetails();
        } else if (response == null && selection.awaitingPage() && json != null && !json.isBlank()) {
            selection.unavailable();
            actionMessage = "invalid";
            updateDetails();
        }
    }

    private void updateButtons() {
        if (refresh == null) return;
        boolean connected = getMenu().getLinkStatus().connected();
        boolean idle = !selection.awaitingPage() && !selection.awaitingAction();
        CookingOrderPage.Response page = selection.page();
        boolean ready = page != null && page.status().equals("ready");
        refresh.active = connected && idle && ticks - lastRequestTick >= 10;
        previous.active = connected && idle && ready && requestedPage > 0;
        next.active = connected && idle && ready && requestedPage + 1 < page.pages();
        boolean actionCooled = ticks - lastActionTick >= 10;
        resume.active = actionCooled && selection.canAct(CookingOrdersSelection.Action.RESUME, connected);
        cancel.active = actionCooled && selection.canAct(CookingOrdersSelection.Action.CANCEL, connected);
        CookingOrderPage.Row selected = selection.selected();
        resume.setMessage(selected == null ? text("resume", "继续处理") : resumeLabel(selected.state()));
        for (OrderRowButton button : rowButtons) {
            CookingOrderPage.Row row = visibleRow(button.slot);
            button.active = idle && ready && row != null;
            button.setMessage(row == null ? Component.empty() : rowLabel(row));
        }
    }

    private void select(int slot) {
        CookingOrderPage.Row row = visibleRow(slot);
        if (row == null || !selection.select(row.id())) return;
        detailScroll = 0;
        updateDetails();
        updateButtons();
    }

    private void act(CookingOrdersSelection.Action action) {
        if (!getMenu().getLinkStatus().connected()) {
            selection.unavailable();
            actionMessage = "network";
            updateDetails();
            updateButtons();
            return;
        }
        if (ticks - lastActionTick < 10 || !selection.beginAction(action, true)) return;
        CookingOrderPage.Response page = selection.page();
        CookingOrderPage.Row row = selection.selected();
        if (page == null || row == null) {
            selection.finishAction();
            return;
        }
        previousActionResult = getMenu().cookingActionStatus;
        actionMessage = "";
        actionTick = ticks;
        lastActionTick = ticks;
        String actionName = action == CookingOrdersSelection.Action.RESUME ? "resume" : "cancel";
        getMenu().sendCookingOrderAction(page.id(), row.id(), actionName);
        updateDetails();
        updateButtons();
    }

    private CookingOrderPage.Row visibleRow(int slot) {
        int index = listScroll + slot;
        CookingOrderPage.Response page = selection.page();
        return page == null || index < 0 || index >= page.rows().size() ? null : page.rows().get(index);
    }

    private Component itemName(CookingOrderPage.Row row) {
        try {
            AEItemKey key = row.key();
            return key == null ? Component.literal(row.item()) : key.toStack().getHoverName();
        } catch (RuntimeException invalidKey) {
            return Component.literal(row.item());
        }
    }

    private Component rowLabel(CookingOrderPage.Row row) {
        return text("row", "%s  未交付：%s / %s  |  %s",
                itemName(row), row.remaining(), row.amount(), stageText(row.state()));
    }

    private List<Component> rowDetails(CookingOrderPage.Row row) {
        List<Component> lines = new ArrayList<>();
        if (row.state().equals("NEEDS_REVIEW")) {
            lines.add(text("review_warning", "此订单只提供核对说明；请保留订单与债务，不要丢弃或尝试清除。" ));
        } else if (row.state().equals("COMMITTING") || row.state().equals("OUTPUT_PENDING")) {
            lines.add(text("delivery_warning", "订单已进入提交阶段；只能继续处理或交付，不能取消退款。" ));
        } else if (row.state().equals("REFUNDING")) {
            lines.add(text("refund_warning", "原料退回尚未完成；继续操作只会处理所选订单的剩余退款。" ));
        } else if (row.state().equals("PREPARED") || row.state().equals("ACQUIRING")) {
            lines.add(text("cancel_warning", "当前阶段允许取消；取消仅作用于这一单。" ));
        }
        lines.add(itemName(row));
        lines.add(text("state", "订单阶段：%s", stageText(row.state())));
        lines.add(text("amount", "请求产物数量：%s", row.amount()));
        lines.add(text("remaining", "尚未交付产物数量：%s", row.remaining()));
        lines.add(text("machine_dimension", "处理中枢维度：%s", row.machineDimension()));
        BlockPos position = BlockPos.of(row.machinePosition());
        lines.add(text("machine_position", "处理中枢位置：%s, %s, %s",
                position.getX(), position.getY(), position.getZ()));
        lines.add(text("item_id", "产物标识：%s", row.item()));
        lines.add(text("request_id", "订单编号：%s", row.id()));
        lines.add(text("scroll_hint", "滚轮浏览订单或完整详情；长数量和标识可在此逐行查看。" ));
        return List.copyOf(lines);
    }

    private void updateDetails() {
        CookingOrderPage.Row row = selection.selected();
        if (row == null) {
            details = List.of(text("select", "选择一单查看完整数量、阶段和处理中枢位置。" ));
        } else {
            details = rowDetails(row);
        }
        List<FormattedCharSequence> wrappedLines = new ArrayList<>();
        List<Component> tooltips = new ArrayList<>();
        for (Component detail : details) {
            List<FormattedCharSequence> wrapped = font.split(detail, Math.max(24, imageWidth - 36));
            wrappedLines.addAll(wrapped);
            for (int index = 0; index < wrapped.size(); index++) tooltips.add(detail);
        }
        detailLines = List.copyOf(wrappedLines);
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
        if (closeSent) return;
        closeSent = true;
        queuedPage = -1;
        selection.unavailable();
        getMenu().closeCookingOrders();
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
        CookingOrderPage.Response page = selection.page();
        Component pageLabel = page == null || !page.status().equals("ready") ? Component.literal("—")
                : text("page", "%s/%s · %s 单", requestedPage + 1, page.pages(), page.total());
        int pageLabelWidth = Math.max(1, Math.min(110, imageWidth - 110));
        int pageLabelLeft = left + imageWidth - 24 - pageLabelWidth;
        clippedText(graphics, text("title", "处理中订单"), left, top + layout.titleTop(), pageLabelLeft - left - 4);
        clippedText(graphics, pageLabel, pageLabelLeft, top + layout.titleTop(), pageLabelWidth);
        if (page != null && page.status().equals("ready") && page.rows().isEmpty()) {
            clippedText(graphics, text("empty", "当前终端没有待处理订单。"), left + 3,
                    top + layout.listTop() + 5, imageWidth - 30);
        }
        int detailTop = top + layout.detailTop() + 3;
        int detailBottom = top + layout.detailBottom() - 2;
        graphics.enableScissor(left + 3, detailTop, left + imageWidth - 32, detailBottom);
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
        if (page != null) scrollbar(graphics, left + imageWidth - 27, top + layout.listTop(),
                layout.listBottom() - layout.listTop(), listScroll, layout.visibleRows(), page.rows().size());
        Component message = statusText();
        clippedText(graphics, message, left, top + layout.statusTop(), imageWidth - 24);
        double localX = mouseX - getGuiLeft();
        double localY = mouseY - top;
        if (layout.inDetails(localX, localY) && selection.selected() != null) {
            int line = detailScroll + Math.max(0, (mouseY - detailTop) / (font.lineHeight + 2));
            if (line < detailTooltips.size()) {
                List<Component> tooltip = AE2ExactAmountTooltip.wrapLines(
                        List.of(detailTooltips.get(line)), font, width);
                drawTooltip(graphics, mouseX, mouseY, tooltip);
            }
        } else if (layout.inList(localX, localY)) {
            CookingOrderPage.Row row = visibleRow((int) (localY - layout.listTop()) / layout.rowHeight());
            if (row != null) {
                List<Component> tooltip = AE2ExactAmountTooltip.wrapLines(List.of(
                        itemName(row),
                        text("row_tooltip", "数量：%s；未交付：%s；阶段：%s",
                                row.amount(), row.remaining(), stageText(row.state()))), font, width);
                drawTooltip(graphics, mouseX, mouseY, tooltip);
            }
        } else if (localX >= 12 && localX < imageWidth - 12
                && localY >= layout.statusTop() && localY < layout.statusTop() + font.lineHeight) {
            List<Component> tooltip = AE2ExactAmountTooltip.wrapLines(List.of(message), font, width);
            drawTooltip(graphics, mouseX, mouseY, tooltip);
        } else if (localX >= pageLabelLeft - getGuiLeft() && localX < pageLabelLeft - getGuiLeft() + pageLabelWidth
                && localY >= layout.titleTop() && localY < layout.titleTop() + font.lineHeight) {
            List<Component> tooltip = AE2ExactAmountTooltip.wrapLines(List.of(pageLabel), font, width);
            drawTooltip(graphics, mouseX, mouseY, tooltip);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int direction = vertical > 0 ? -1 : vertical < 0 ? 1 : 0;
        double localX = mouseX - getGuiLeft();
        double localY = mouseY - getGuiTop();
        if (layout.inDetails(localX, localY)) {
            detailScroll = Math.clamp(detailScroll + direction, 0,
                    Math.max(0, detailLines.size() - layout.detailRows()));
            return true;
        }
        CookingOrderPage.Response page = selection.page();
        if (layout.inList(localX, localY) && page != null) {
            listScroll = Math.clamp(listScroll + direction,
                    0, Math.max(0, page.rows().size() - layout.visibleRows()));
            updateButtons();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    private void clippedText(GuiGraphics graphics, Component value, int left, int top, int width) {
        graphics.enableScissor(left, top, left + width, top + font.lineHeight);
        try {
            graphics.drawString(font, value, left, top, TEXT, false);
        } finally {
            graphics.disableScissor();
        }
    }

    private static void scrollbar(GuiGraphics graphics, int left, int top, int height,
                                  int offset, int visible, int total) {
        if (total <= visible || height <= 0) return;
        graphics.fill(left, top, left + 3, top + height, 0xFFBBBBBB);
        int thumb = Math.max(5, height * visible / total);
        int position = top + (height - thumb) * offset / (total - visible);
        graphics.fill(left, position, left + 3, position + thumb, 0xFF555555);
    }

    private Component statusText() {
        if (selection.awaitingAction()) return text("sending", "正在处理所选订单，请等待响应。" );
        if (selection.awaitingPage()) return text("loading", "正在获取当前终端的订单。" );
        CookingOrderPage.Response page = selection.page();
        if (page != null && !page.status().equals("ready")) {
            return switch (page.status()) {
                case "busy" -> text("busy", "操作过快，请稍后刷新并重新选择。" );
                case "invalid" -> text("invalid", "订单数据无效，请刷新。" );
                default -> text("network", "网络不可访问或没有操作权限；请刷新。" );
            };
        }
        return switch (actionMessage) {
            case "committed", "delivered" -> text("committed", "所选订单处理完成。" );
            case "pending", "output_pending" -> text("pending", "所选订单仍有产物等待交付。" );
            case "refund_pending", "refunding" -> text("refund_pending", "所选订单仍有原料等待退回。" );
            case "refunded" -> text("refunded", "所选订单原料已退回。" );
            case "review", "needs_review" -> text("needs_review", "所选订单只提供人工核对说明，不可清除债务。" );
            case "stale_order" -> text("stale_order", "订单或网络已变化，请刷新后重新选择。" );
            case "network" -> text("network", "网络不可访问或没有操作权限；请刷新。" );
            case "power" -> text("power", "网络能源不足；恢复后再继续所选订单。" );
            case "units" -> text("units", "网络缺少戴森合成与并行组件。" );
            case "busy" -> text("busy", "操作过快，请稍后刷新。" );
            case "timeout" -> text("timeout", "尚未收到响应；刷新核对订单，勿重复操作。" );
            case "invalid" -> text("invalid", "订单数据无效，请刷新。" );
            case "no_pending" -> text("empty", "当前终端没有待处理订单。" );
            default -> page != null && page.status().equals("ready") && page.rows().isEmpty()
                    ? text("empty", "当前终端没有待处理订单。" )
                    : text("select", "选择一单查看完整数量、阶段和处理中枢位置。" );
        };
    }

    private Component resumeLabel(String stage) {
        return switch (stage) {
            case "OUTPUT_PENDING" -> text("resume_delivery", "继续交付");
            case "REFUNDING" -> text("resume_refund", "继续退款");
            default -> text("resume", "继续处理");
        };
    }

    private static Component stageText(String stage) {
        return switch (stage) {
            case "PREPARED" -> text("stage.prepared", "已准备，可取消");
            case "ACQUIRING" -> text("stage.acquiring", "正在获取原料，可取消");
            case "COMMITTING" -> text("stage.committing", "正在提交，不可取消退款");
            case "OUTPUT_PENDING" -> text("stage.output_pending", "等待产物交付，不可退款");
            case "REFUNDING" -> text("stage.refunding", "正在退回原料");
            case "NEEDS_REVIEW" -> text("stage.needs_review", "需要人工核对");
            default -> Component.literal(stage);
        };
    }

    private static Component text(String key, String fallback, Object... arguments) {
        return Component.translatableWithFallback("gui.dysoncubeproject.ae2.cooking.orders." + key,
                fallback, arguments);
    }

    private static final class OrderButton extends Button {
        private OrderButton(int left, int top, int width, int height, Component message, OnPress action) {
            super(left, top, width, height, message, action, DEFAULT_NARRATION);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int color = !active ? 0xFFC3C3C3 : isHoveredOrFocused() ? 0xFFE8E8F0 : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF555555);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            renderScrollingString(graphics, Minecraft.getInstance().font, getMessage(),
                    getX() + 3, getY(), getX() + getWidth() - 3, getY() + getHeight(),
                    active ? TEXT : 0x777777);
        }
    }

    private final class OrderRowButton extends Button {
        private final int slot;

        private OrderRowButton(int slot, int left, int top, int width, int height) {
            super(left, top, width, height, Component.empty(), ignored -> select(slot), DEFAULT_NARRATION);
            this.slot = slot;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int color = !active ? 0xFFC3C3C3 : isHoveredOrFocused() ? 0xFFE8E8F0 : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF555555);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            CookingOrderPage.Row row = visibleRow(slot);
            if (row != null && row.id().equals(selection.selectedId())) {
                graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xFF335C88);
            }
            if (row != null) {
                AEItemKey key = null;
                try {
                    key = row.key();
                } catch (RuntimeException ignored) {
                }
                if (key != null) AEKeyRendering.drawInGui(minecraft, graphics, getX() + 2,
                        getY() + Math.max(0, (getHeight() - 16) / 2), key);
            }
            renderScrollingString(graphics, Minecraft.getInstance().font, getMessage(),
                    getX() + 22, getY(), getX() + getWidth() - 4, getY() + getHeight(),
                    active ? TEXT : 0x777777);
        }
    }
}
