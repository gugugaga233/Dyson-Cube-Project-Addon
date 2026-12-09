package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.style.BackgroundGenerator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchItemIdentity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingProcessingPlanPage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import java.util.List;
import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class CookingProcessingScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    private static final int TEXT = 0x303030;
    private static final int PREVIEW_TIMEOUT = 100;
    private static final int PLAN_REFRESH_AGE = 85;
    private final AEItemKey output;
    private final BatchRequestScreen requestScreen;
    private String previewId = UUID.randomUUID().toString();
    private String operationsValue = "1";
    private Button[] rows = new Button[0];
    private CookingProcessingLayout layout;
    private EditBox operations;
    private Button submit;
    private Button refresh;
    private Button previous;
    private Button next;
    private Button details;
    private List<FormattedCharSequence> detailLines = List.of();
    private CookingProcessingPlanPage.Response preview;
    private String lastJson = "";
    private String previousActionResult = "";
    private String selectedChoice;
    private String planStatus = "calculating";
    private String actionStatus = "";
    private int ticks;
    private int lastEditTick;
    private int lastSendTick = -100;
    private int planSentTick = -1;
    private int requestedPage;
    private int candidateScroll;
    private int detailScroll;
    private int actionSendTick;
    private boolean validAmount;
    private boolean awaiting;
    private boolean awaitingAction;
    private boolean uncertainSubmission;
    private boolean showingDetails;

    CookingProcessingScreen(DysonAETerminalScreen parent, AEItemKey output, BatchRequestScreen requestScreen) {
        super(parent, "/screens/dysoncubeproject_cooking_processing.json");
        if (!BatchItemIdentity.isSupportedOutput(output)) {
            throw new IllegalArgumentException("processing requests require a safe output item");
        }
        this.output = output;
        this.requestScreen = Objects.requireNonNull(requestScreen);
    }

    @Override
    protected void init() {
        if (operations != null) operationsValue = operations.getValue();
        layout = CookingProcessingLayout.fit(width, height);
        imageWidth = layout.width();
        imageHeight = layout.height();
        super.init();
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        int contentWidth = imageWidth - 24;
        int refreshWidth = layout.refreshWidth();
        operations = new EditBox(font, left + 3, top + layout.operationsTop(),
                Math.max(24, contentWidth - refreshWidth - 10), 12, text("operations", "处理次数"));
        operations.setBordered(false);
        operations.setMaxLength(BatchQuantityInput.MAX_LENGTH);
        operations.setHint(Component.literal("1 / 1e10000"));
        operations.setTooltip(Tooltip.create(text("operations_help",
                "正整数；输入处理中枢的处理次数，每次按实际产量和能耗结算。")));
        operations.setValue(operationsValue);
        addRenderableWidget(operations);
        refresh = button(left + contentWidth - refreshWidth, top + layout.operationsTop() - 4,
                refreshWidth, layout.navigationHeight(), "refresh", "刷新方案", ignored -> refreshPlan());
        previous = button(left, top + layout.navigationTop(), layout.pageButtonWidth(), layout.navigationHeight(),
                "previous", "<", ignored -> page(-1));
        int nextLeft = left + layout.pageButtonWidth() + 4;
        next = button(nextLeft, top + layout.navigationTop(), layout.pageButtonWidth(), layout.navigationHeight(),
                "next", ">", ignored -> page(1));
        details = button(left + layout.detailsLeft(), top + layout.navigationTop(), layout.detailsWidth(),
                layout.navigationHeight(), "details", "详情", ignored -> toggleDetails());
        submit = button(left + layout.submitLeft(), top + layout.navigationTop(), layout.submitWidth(),
                layout.navigationHeight(), "submit", "扣料并处理", ignored -> submit());
        rows = new Button[layout.visibleRows()];
        for (int index = 0; index < rows.length; index++) {
            int slot = index;
            int rowTop = top + layout.rowsTop() + index * layout.rowHeight();
            rows[index] = addRenderableWidget(new CandidateButton(left, rowTop, contentWidth,
                    Math.max(1, layout.rowHeight() - 1), ignored -> select(slot)));
        }
        int half = (contentWidth - 6) / 2;
        button(left, top + layout.ordersTop(), half, layout.ordersHeight(), "orders", "处理中订单",
                ignored -> switchToScreen(new CookingOrdersScreen(getParent())));
        button(left + half + 6, top + layout.ordersTop(), contentWidth - half - 6, layout.ordersHeight(),
                "back", "返回请求页", ignored -> onClose());
        operations.setResponder(ignored -> changedAmount());
        validateAmount();
        updateDetails();
        updateButtons();
        setInitialFocus(operations);
    }

    private Button button(int left, int top, int width, int height, String key,
                          String fallback, Button.OnPress action) {
        return addRenderableWidget(new CandidateButton(left, top, width, height, text(key, fallback), action));
    }

    private void changedAmount() {
        operationsValue = operations.getValue();
        rotatePlanId();
        preview = null;
        selectedChoice = null;
        awaiting = false;
        requestedPage = 0;
        candidateScroll = 0;
        detailScroll = 0;
        showingDetails = false;
        uncertainSubmission = false;
        actionStatus = "";
        lastEditTick = ticks;
        planStatus = "calculating";
        validateAmount();
        updateButtons();
    }

    private void validateAmount() {
        try {
            BatchQuantityInput.parse(operations.getValue());
            validAmount = true;
        } catch (IllegalArgumentException invalid) {
            validAmount = false;
        }
        operations.setTextColor(validAmount ? TEXT : 0xA02020);
    }

    private void refreshPlan() {
        if (!validAmount || awaitingAction) return;
        rotatePlanId();
        preview = null;
        selectedChoice = null;
        requestedPage = 0;
        candidateScroll = 0;
        detailScroll = 0;
        showingDetails = false;
        awaiting = false;
        uncertainSubmission = false;
        actionStatus = "";
        planStatus = "calculating";
        lastEditTick = ticks - 10;
        updateButtons();
    }

    private void page(int direction) {
        if (preview == null || awaiting || awaitingAction || requestedPage + direction < 0
                || requestedPage + direction >= preview.pages() || ticks - lastSendTick < 10) return;
        requestedPage += direction;
        preview = null;
        selectedChoice = null;
        candidateScroll = 0;
        sendPreview();
    }

    private void sendPreview() {
        if (!validAmount || awaitingAction || uncertainSubmission || awaiting
                || ticks - lastSendTick < 10) return;
        if (!getMenu().getLinkStatus().connected()) {
            planStatus = "network";
            preview = null;
            updateButtons();
            return;
        }
        awaiting = true;
        lastSendTick = ticks;
        if (planSentTick < 0) planSentTick = ticks;
        lastJson = getMenu().cookingPlanJson;
        getMenu().requestCookingPreview(output, operations.getValue(), previewId, requestedPage);
        updateButtons();
    }

    @Override
    public void containerTick() {
        super.containerTick();
        ticks++;
        synchronizePlan();
        String actionResult = getMenu().cookingActionStatus;
        if (awaitingAction && !Objects.equals(previousActionResult, actionResult)) {
            actionStatus = getMenu().getCookingActionStatus();
            awaitingAction = false;
            startFreshPlanAfterSubmission();
        } else if (awaitingAction && ticks - actionSendTick >= PREVIEW_TIMEOUT) {
            actionStatus = "timeout";
            awaitingAction = false;
            uncertainSubmission = true;
            rotatePlanId();
        }
        if (!awaitingAction && !getMenu().getLinkStatus().connected()) {
            awaiting = false;
            preview = null;
            selectedChoice = null;
            planStatus = "network";
        }
        if (awaiting && ticks - lastSendTick >= PREVIEW_TIMEOUT) {
            awaiting = false;
            planStatus = "timeout";
        }
        if (!awaitingAction && validAmount && ticks - lastEditTick >= 10) {
            if (preview != null && (long) ticks - planSentTick >= PLAN_REFRESH_AGE) refreshPlan();
            if (preview == null && !awaiting && !uncertainSubmission
                    && !planStatus.equals("timeout") && !planStatus.equals("network")) sendPreview();
        }
        updateButtons();
    }

    private void synchronizePlan() {
        String json = getMenu().cookingPlanJson;
        if (Objects.equals(lastJson, json)) return;
        lastJson = json;
        CookingProcessingPlanPage.Response response = CookingProcessingPlanPage.decode(json);
        if (response == null) {
            if (awaiting && json != null && !json.isBlank()) {
                awaiting = false;
                planStatus = "invalid";
            }
            return;
        }
        if (!awaiting) return;
        if (response.status().equals("ready")
                && response.id().equals(previewId)
                && response.output().equals(BatchItemIdentity.token(output).toString())
                && response.amount().equals(operations.getValue().strip())
                && response.page() == requestedPage) {
            preview = response;
            selectedChoice = response.rows().isEmpty() ? null : response.rows().getFirst().id();
            candidateScroll = 0;
            awaiting = false;
            planStatus = response.status();
            updateDetails();
            updateButtons();
        } else if (!response.status().equals("ready")) {
            awaiting = false;
            planStatus = response.status();
        }
    }

    private void startFreshPlanAfterSubmission() {
        rotatePlanId();
        preview = null;
        selectedChoice = null;
        requestedPage = 0;
        candidateScroll = 0;
        awaiting = false;
        uncertainSubmission = false;
        planStatus = "calculating";
        lastEditTick = ticks - 10;
    }

    private void rotatePlanId() {
        previewId = UUID.randomUUID().toString();
        planSentTick = -1;
    }

    private void select(int slot) {
        CookingProcessingPlanPage.Row row = visibleRow(slot);
        if (preview == null || awaiting || awaitingAction || uncertainSubmission || row == null) return;
        selectedChoice = row.id();
        detailScroll = 0;
        updateDetails();
        updateButtons();
    }

    private void toggleDetails() {
        showingDetails = !showingDetails;
        updateDetails();
        updateButtons();
    }

    private void updateDetails() {
        CookingProcessingPlanPage.Row row = selectedRow();
        List<FormattedCharSequence> lines = new ArrayList<>();
        if (row != null) {
            for (Component line : choiceDetails(row)) {
                lines.addAll(font.split(line, Math.max(24, layout.contentWidth() - 14)));
            }
        }
        detailLines = List.copyOf(lines);
        detailScroll = Math.clamp(detailScroll, 0,
                Math.max(0, detailLines.size() - layout.detailRows(font.lineHeight)));
    }

    private CookingProcessingPlanPage.Row visibleRow(int slot) {
        int index = candidateScroll + slot;
        return preview == null || index < 0 || index >= preview.rows().size() ? null : preview.rows().get(index);
    }

    private void updateButtons() {
        if (submit == null) return;
        boolean connected = getMenu().getLinkStatus().connected();
        CookingProcessingPlanPage.Row selected = selectedRow();
        boolean fresh = preview != null && planSentTick >= 0 && (long) ticks - planSentTick < PLAN_REFRESH_AGE;
        submit.active = connected && !uncertainSubmission && selected != null
                && selected.status().equals("ready") && !awaiting && !awaitingAction && fresh;
        operations.setEditable(!awaitingAction);
        refresh.active = connected && validAmount && !awaitingAction && ticks - lastSendTick >= 10;
        boolean pageCooled = ticks - lastSendTick >= 10;
        previous.active = pageCooled && !awaiting && !awaitingAction && preview != null && requestedPage > 0;
        next.active = pageCooled && !awaiting && !awaitingAction
                && preview != null && requestedPage + 1 < preview.pages();
        details.active = selected != null && !awaiting && !awaitingAction;
        details.setMessage(showingDetails ? text("list", "列表") : text("details", "详情"));
        for (int index = 0; index < rows.length; index++) {
            CookingProcessingPlanPage.Row row = visibleRow(index);
            rows[index].active = !awaiting && !awaitingAction && !uncertainSubmission && row != null;
            rows[index].setMessage(row == null ? Component.empty() : rowLabel(row));
            rows[index].visible = !showingDetails;
        }
    }

    private Component rowLabel(CookingProcessingPlanPage.Row row) {
        return text("candidate", "%s -> %s x %s | %s FE | %s",
                inputName(row), output.toStack().getHoverName(), row.outputAmount(), row.energy(), stateText(row.status()));
    }

    private List<Component> choiceDetails(CookingProcessingPlanPage.Row row) {
        return List.of(
                text("actual_input", "实际输入：%s", inputName(row)),
                text("actual_output", "实际产物：%s x %s", output.toStack().getHoverName(), row.outputAmount()),
                text("operation_count", "处理次数（不是产物数）：%s", row.operations()),
                text("recipe", "服务端配方：%s", row.recipe()),
                text("source_machine", "处理中枢来源：%s", row.machine()),
                text("input_balance", "原料可用：%s；原料缺少：%s", row.available(), row.missing()),
                text("energy", "预计能耗：%s FE；可用：%s FE；缺少：%s FE",
                        row.energy(), row.energyAvailable(), row.energyMissing()),
                text("parallel", "并行可用：%s；本次允许处理次数：%s", row.parallelAvailable(), row.permitted()),
                text("choice_status", "方案状态：%s", stateText(row.status())));
    }

    private Component inputName(CookingProcessingPlanPage.Row row) {
        try {
            AEItemKey input = row.inputKey();
            return input == null ? Component.literal(row.input()) : input.toStack().getHoverName();
        } catch (RuntimeException invalidKey) {
            return Component.literal(row.input());
        }
    }

    private CookingProcessingPlanPage.Row selectedRow() {
        if (preview == null || selectedChoice == null) return null;
        return preview.rows().stream().filter(row -> row.id().equals(selectedChoice)).findFirst().orElse(null);
    }

    private void submit() {
        CookingProcessingPlanPage.Row selected = selectedRow();
        if (selected == null || !submit.active || !getMenu().getLinkStatus().connected()) return;
        awaitingAction = true;
        actionSendTick = ticks;
        previousActionResult = getMenu().cookingActionStatus;
        actionStatus = "";
        getMenu().submitCooking(output, operations.getValue(), previewId, selected.id());
        updateButtons();
    }

    @Override
    public void onClose() {
        switchToScreen(requestScreen);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        double localX = mouseX - getGuiLeft();
        double localY = mouseY - getGuiTop();
        int direction = vertical > 0 ? -1 : vertical < 0 ? 1 : 0;
        if (localX >= 12 && localX < imageWidth - 12
                && localY >= layout.rowsTop()
                && localY < layout.rowsTop() + layout.visibleRows() * layout.rowHeight()) {
            if (showingDetails) {
                detailScroll = Math.clamp(detailScroll + direction, 0,
                        Math.max(0, detailLines.size() - layout.detailRows(font.lineHeight)));
                return true;
            }
            int maxScroll = preview == null ? 0 : Math.max(0, preview.rows().size() - rows.length);
            candidateScroll = Math.clamp(candidateScroll + direction, 0, maxScroll);
            updateButtons();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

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
        inset(graphics, left + 12, top + layout.operationsTop() - 4, Math.max(1, imageWidth - 102),
                layout.micro() ? 18 : 20);
        inset(graphics, left + 11, top + layout.rowsTop() - 3, imageWidth - 22,
                layout.visibleRows() * layout.rowHeight() + 4);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        if (!layout.micro()) graphics.drawString(font, text("title", "戴森处理中枢"), left,
                top + layout.titleTop(), TEXT, false);
        int outputTop = top + layout.outputTop();
        AEKeyRendering.drawInGui(minecraft, graphics, left + 2, outputTop, output);
        graphics.enableScissor(left + 24, outputTop + 2, left + imageWidth - 15, outputTop + 16);
        try {
            graphics.drawString(font, output.toStack().getHoverName(), left + 24, outputTop + 3, TEXT, false);
        } finally {
            graphics.disableScissor();
        }
        if (!layout.micro()) {
            graphics.drawString(font, text("operations", "处理次数"), left,
                    top + layout.operationsLabelTop(), TEXT, false);
            Component choices = showingDetails ? text("details_heading", "完整方案详情 · 滚轮浏览")
                    : preview == null ? text("choices", "可用配方与处理中枢")
                    : text("choices_page", "可用配方与处理中枢  %s/%s", requestedPage + 1, preview.pages());
            graphics.drawString(font, choices, left, top + layout.choicesTop(), TEXT, false);
        }
        for (int index = 0; index < rows.length; index++) {
            if (showingDetails) break;
            CookingProcessingPlanPage.Row row = visibleRow(index);
            if (row == null) continue;
            int rowTop = top + layout.rowsTop() + index * layout.rowHeight();
            AEItemKey input = safeInputKey(row);
            if (input != null && layout.rowHeight() >= 16) AEKeyRendering.drawInGui(minecraft, graphics, left + 3,
                    rowTop + Math.max(0, (layout.rowHeight() - 16) / 2), input);
            int markerTop = rowTop + Math.max(2, layout.rowHeight() / 2 - 2);
            graphics.fill(left + imageWidth - 17, markerTop, left + imageWidth - 12, markerTop + 5,
                    row.status().equals("ready") ? 0xFF477C43 : 0xFFB06A22);
            if (row.id().equals(selectedChoice)) {
                graphics.renderOutline(left, rowTop, imageWidth - 24, layout.rowHeight() - 1, 0xFF335C88);
            }
        }
        if (showingDetails) {
            int detailTop = top + layout.rowsTop() + 2;
            int detailHeight = layout.visibleRows() * layout.rowHeight() - 4;
            graphics.enableScissor(left + 3, detailTop, left + layout.contentWidth() - 6,
                    detailTop + detailHeight);
            try {
                for (int index = 0; index < layout.detailRows(font.lineHeight)
                        && detailScroll + index < detailLines.size(); index++) {
                    graphics.drawString(font, detailLines.get(detailScroll + index), left + 3,
                            detailTop + index * (font.lineHeight + 2), TEXT, false);
                }
            } finally {
                graphics.disableScissor();
            }
            int visible = layout.detailRows(font.lineHeight);
            if (detailLines.size() > visible && detailHeight > 0) {
                int thumb = Math.max(3, detailHeight * visible / detailLines.size());
                int offset = (detailHeight - thumb) * detailScroll / (detailLines.size() - visible);
                int barLeft = left + layout.contentWidth() - 3;
                graphics.fill(barLeft, detailTop, barLeft + 2, detailTop + detailHeight, 0xFFBBBBBB);
                graphics.fill(barLeft, detailTop + offset, barLeft + 2, detailTop + offset + thumb, 0xFF555555);
            }
        } else if (preview != null && preview.rows().isEmpty()) {
            graphics.drawString(font, text("no_candidates", "当前没有可用处理方案。"), left + 3,
                    top + layout.rowsTop() + 4, TEXT, false);
        }
        Component message = currentStatus();
        graphics.enableScissor(left, top + layout.statusTop(), left + imageWidth - 12,
                top + layout.statusTop() + font.lineHeight);
        try {
            graphics.drawString(font, text("status", "状态：%s", message),
                    left, top + layout.statusTop(), TEXT, false);
        } finally {
            graphics.disableScissor();
        }
        CookingProcessingPlanPage.Row hovered = hoveredRow(mouseX, mouseY);
        if (hovered != null) {
            List<Component> tooltip = AE2ExactAmountTooltip.wrapLines(choiceDetails(hovered), font, width);
            drawTooltip(graphics, mouseX, mouseY, tooltip);
        } else if (uncertainSubmission && mouseX >= left && mouseX < left + imageWidth - 12
                && mouseY >= top + layout.statusTop() && mouseY < top + layout.statusTop() + font.lineHeight) {
            drawTooltip(graphics, mouseX, mouseY, List.of(text("uncertain_help",
                    "提交响应未到。请先查看处理中订单，刷新只会重新读取方案，不会重复提交。")));
        }
    }

    private CookingProcessingPlanPage.Row hoveredRow(int mouseX, int mouseY) {
        if (showingDetails) return null;
        int localY = mouseY - getGuiTop() - layout.rowsTop();
        if (mouseX < getGuiLeft() + 12 || mouseX >= getGuiLeft() + imageWidth - 12 || localY < 0
                || localY >= layout.visibleRows() * layout.rowHeight()) return null;
        return visibleRow(localY / layout.rowHeight());
    }

    private static AEItemKey safeInputKey(CookingProcessingPlanPage.Row row) {
        try {
            return row.inputKey();
        } catch (RuntimeException invalidKey) {
            return null;
        }
    }

    private Component currentStatus() {
        if (awaitingAction) return text("submitting", "正在提交处理订单；请等待响应。");
        if (awaiting) return text("calculating", "正在读取服务端处理方案。");
        if (!actionStatus.isBlank()) return actionText(actionStatus);
        if (uncertainSubmission) return actionText("timeout");
        return stateText(planStatus);
    }

    private static Component actionText(String status) {
        return switch (status) {
            case "committed", "delivered" -> text("action_committed", "处理订单已提交；查看处理中订单跟踪交付。");
            case "pending", "output_pending" -> text("action_pending", "处理订单仍在运行或等待产物交付。");
            case "refund_pending", "refunding" -> text("action_refund_pending", "订单原料正在退回；可在处理中订单继续退款。");
            case "refunded" -> text("action_refunded", "订单已取消，原料已退回。");
            case "timeout" -> text("action_timeout", "未收到提交响应；先检查订单，勿重复提交。");
            default -> stateText(status);
        };
    }

    private static Component stateText(String status) {
        return switch (status) {
            case "ready" -> text("ready", "方案就绪；提交时重新校验。");
            case "deferred" -> text("deferred", "本版仅支持工作台戴森合成；处理配方瞬发将在下一版开放。");
            case "inputs" -> text("inputs", "原料不足；悬浮方案查看缺料数量。");
            case "power" -> text("power", "网络能源不足。");
            case "quota" -> text("quota", "超过处理中枢烧炼上限。");
            case "parallel" -> text("parallel", "超过当前并行额度。");
            case "stale" -> text("stale", "方案已过期，请刷新。");
            case "submitting" -> text("submitting", "正在提交处理中枢订单。");
            case "delivered" -> text("delivered", "处理完成，产物已交付网络。");
            case "output_pending" -> text("output_pending", "处理完成，产物等待交付。");
            case "refund_pending" -> text("refund_pending", "订单取消中，等待原料退款。");
            case "refunded" -> text("refunded", "订单已取消并退款。");
            case "review", "needs_review" -> text("review", "订单需要人工核对。");
            case "busy" -> text("busy", "请求过快，请稍候。");
            case "network" -> text("network", "戴森终端网络不可用。");
            case "invalid", "unknown_item" -> text("invalid", "物品或数量无效。");
            case "timeout" -> text("timeout", "请求超时；检查网络后手动刷新。");
            default -> text("calculating", "等待方案。");
        };
    }

    private static Component text(String key, String fallback, Object... args) {
        return Component.translatableWithFallback("gui.dysoncubeproject.ae2.cooking." + key, fallback, args);
    }

    private static void inset(GuiGraphics graphics, int left, int top, int width, int height) {
        graphics.fill(left, top, left + width, top + height, 0xFF555555);
        graphics.fill(left + 1, top + 1, left + width - 1, top + height - 1, 0xFFE7E7E7);
    }

    private static final class CandidateButton extends Button {
        private final int textInset;

        private CandidateButton(int left, int top, int width, int height, OnPress action) {
            this(left, top, width, height, Component.empty(), action, 24);
        }

        private CandidateButton(int left, int top, int width, int height, Component message, OnPress action) {
            this(left, top, width, height, message, action, 4);
        }

        private CandidateButton(int left, int top, int width, int height, Component message,
                                OnPress action, int textInset) {
            super(left, top, width, height, message, action, DEFAULT_NARRATION);
            this.textInset = textInset;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int color = !active ? 0xFFC3C3C3 : isHoveredOrFocused() ? 0xFFE8E8F0 : 0xFFD6D6D6;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF555555);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, color);
            renderScrollingString(graphics, Minecraft.getInstance().font, getMessage(), getX() + textInset, getY(),
                    getX() + getWidth() - 4, getY() + getHeight(), active ? TEXT : 0x777777);
        }
    }
}
