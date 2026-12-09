package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class DysonGuideScreen extends Screen {
    private static final int GUI_WIDTH = 730;
    private static final int GUI_HEIGHT = 430;
    private static final int SIDEBAR_WIDTH = 174;
    private static final int CONTENT_X = 190;
    private static final int CONTENT_WIDTH = 520;
    private static final int BODY_TOP = 82;
    private static final int BODY_BOTTOM = 386;

    private int page;
    private int bodyScroll;
    private int bodyLineCount;
    private float uiScale = 1.0F;
    private int panelLeft;
    private int panelTop;
    private int viewportWidth;
    private int viewportHeight;
    private final List<Button> navigationButtons = new ArrayList<>();
    private Button unitButton;
    private Button previousButton;
    private Button nextButton;
    private Button closeButton;
    private boolean draggingBodyScroll;
    private double bodyDragStartMouseY;
    private int bodyDragStartScroll;

    public DysonGuideScreen() {
        super(Component.translatable("guide.dysoncubeproject.title"));
    }

    @Override
    protected void init() {
        updateLayout();
        navigationButtons.clear();
        unitButton = addRenderableWidget(DCPButton.create(scaledX(12), scaledY(43),
                scaledSize(SIDEBAR_WIDTH - 24), scaledSize(17),
                NumberUtils.getDisplayModeLabel(), ignored -> {
                    NumberUtils.toggleDisplayMode();
                    unitButton.setMessage(NumberUtils.getDisplayModeLabel());
                }, DCPUiTheme.GOLD));
        for (int index = 0; index < DysonGuidePages.PAGE_COUNT; index++) {
            int targetPage = index;
            Button button = DCPButton.create(scaledX(12), scaledY(64 + index * 18),
                    scaledSize(SIDEBAR_WIDTH - 24), scaledSize(17),
                    Component.translatable(DysonGuidePages.titleKey(index)),
                    ignored -> selectPage(targetPage));
            navigationButtons.add(addRenderableWidget(button));
        }
        previousButton = addRenderableWidget(DCPButton.create(scaledX(CONTENT_X),
                scaledY(GUI_HEIGHT - 32), scaledSize(100), scaledSize(20),
                Component.translatable("guide.dysoncubeproject.previous"), ignored -> selectPage(page - 1)));
        nextButton = addRenderableWidget(DCPButton.create(scaledX(CONTENT_X + 108),
                scaledY(GUI_HEIGHT - 32), scaledSize(100), scaledSize(20),
                Component.translatable("guide.dysoncubeproject.next"), ignored -> selectPage(page + 1)));
        closeButton = addRenderableWidget(DCPButton.create(scaledX(GUI_WIDTH - 112), scaledY(GUI_HEIGHT - 32),
                scaledSize(100), scaledSize(20), Component.translatable("guide.dysoncubeproject.close"),
                ignored -> onClose()));
        updateButtons();
    }

    private void updateLayout() {
        int nextViewportWidth = DCPUiScale.guiScaledWidth(width);
        int nextViewportHeight = DCPUiScale.guiScaledHeight(height);
        float widthScale = Math.max(0.1F, (nextViewportWidth - 12.0F) / GUI_WIDTH);
        float heightScale = Math.max(0.1F, (nextViewportHeight - 12.0F) / GUI_HEIGHT);
        float nextUiScale = DCPUiScale.responsiveScale(Math.min(widthScale, heightScale));
        if (!Float.isFinite(nextUiScale) || nextUiScale <= 0.0F) nextUiScale = 0.1F;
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
        setBounds(unitButton, 12, 43, SIDEBAR_WIDTH - 24, 17);
        for (int index = 0; index < navigationButtons.size(); index++) {
            setBounds(navigationButtons.get(index), 12, 64 + index * 18,
                    SIDEBAR_WIDTH - 24, 17);
        }
        setBounds(previousButton, CONTENT_X, GUI_HEIGHT - 32, 100, 20);
        setBounds(nextButton, CONTENT_X + 108, GUI_HEIGHT - 32, 100, 20);
        setBounds(closeButton, GUI_WIDTH - 112, GUI_HEIGHT - 32, 100, 20);
    }

    private void setBounds(@org.jetbrains.annotations.Nullable Button button, int x, int y,
                           int buttonWidth, int buttonHeight) {
        if (button == null) return;
        button.setPosition(scaledX(x), scaledY(y));
        button.setSize(scaledSize(buttonWidth), scaledSize(buttonHeight));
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

    private float guideTextScale() {
        float alignedScale = DCPUiScale.pixelAlignedScale(1.0F);
        return alignedScale > 0.0F ? alignedScale : 1.0F;
    }

    private void drawGuideText(GuiGraphics graphics, Component text, float x, float y,
                               int color, boolean shadow) {
        float textScale = guideTextScale();
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(textScale / uiScale, textScale / uiScale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, shadow);
        graphics.pose().popPose();
    }

    private void drawGuideText(GuiGraphics graphics, FormattedCharSequence text, float x, float y,
                               int color, boolean shadow) {
        float textScale = guideTextScale();
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(textScale / uiScale, textScale / uiScale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, shadow);
        graphics.pose().popPose();
    }

    private int guideTextWidth(Component text) {
        return Math.round(font.width(text) * guideTextScale() / uiScale);
    }

    private int bodyLineHeightLocal() {
        return Math.max(1, Math.round(12.0F / Math.max(0.1F, uiScale)));
    }

    private int bodyMaxScroll() {
        int lineHeight = bodyLineHeightLocal();
        int visibleLines = Math.max(1, (BODY_BOTTOM - BODY_TOP) / lineHeight);
        return Math.max(0, (bodyLineCount - visibleLines) * lineHeight);
    }

    private int bodyScrollBarHeightLocal() {
        int visibleLines = Math.max(1, (BODY_BOTTOM - BODY_TOP) / bodyLineHeightLocal());
        return Math.max(12, (BODY_BOTTOM - BODY_TOP) * visibleLines / Math.max(1, bodyLineCount));
    }

    private int bodyScrollBarTopLocal() {
        int maxScroll = bodyMaxScroll();
        if (maxScroll <= 0) return BODY_TOP;
        int travel = BODY_BOTTOM - BODY_TOP - bodyScrollBarHeightLocal();
        return BODY_TOP + travel * bodyScroll / maxScroll;
    }

    private boolean isMouseOverBodyScrollBar(double mouseX, double mouseY) {
        if (bodyMaxScroll() <= 0) return false;
        updateLayout();
        int barX = scaledX(CONTENT_X + CONTENT_WIDTH - 8);
        int barWidth = Math.max(6, scaledSize(8));
        int barY = scaledY(bodyScrollBarTopLocal());
        int barHeight = scaledSize(bodyScrollBarHeightLocal());
        return mouseX >= barX && mouseX < barX + barWidth
                && mouseY >= barY && mouseY < barY + barHeight;
    }

    private boolean isMouseOverBodyScrollTrack(double mouseX, double mouseY) {
        if (bodyMaxScroll() <= 0) return false;
        updateLayout();
        int trackX = scaledX(CONTENT_X + CONTENT_WIDTH - 10);
        int trackWidth = Math.max(8, scaledSize(10));
        int trackY = scaledY(BODY_TOP);
        int trackHeight = scaledSize(BODY_BOTTOM - BODY_TOP);
        return mouseX >= trackX && mouseX < trackX + trackWidth
                && mouseY >= trackY && mouseY < trackY + trackHeight;
    }

    private void selectPage(int targetPage) {
        int nextPage = DysonGuidePages.clampPage(targetPage);
        if (nextPage != page) bodyScroll = 0;
        page = nextPage;
        updateButtons();
    }

    private void updateButtons() {
        if (previousButton != null) previousButton.active = page > 0;
        if (nextButton != null) nextButton.active = page < DysonGuidePages.PAGE_COUNT - 1;
        for (int index = 0; index < navigationButtons.size(); index++) {
            navigationButtons.get(index).active = index != page;
        }
    }

    @Override
    protected void repositionElements() {
        updateLayout();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        updateLayout();
        DCPUiTheme.drawBackdrop(graphics, viewportWidth, viewportHeight);
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(panelLeft, panelTop, 0.0F);
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        DCPUiTheme.drawPanel(graphics, 0, 0, GUI_WIDTH, GUI_HEIGHT, DCPUiTheme.CYAN);
        graphics.fill(1, 1, SIDEBAR_WIDTH, GUI_HEIGHT - 1, 0xF00D151D);
        graphics.fill(SIDEBAR_WIDTH, 1, SIDEBAR_WIDTH + 1,
                GUI_HEIGHT - 1, DCPUiTheme.BORDER);

        Component title = Component.translatable("guide.dysoncubeproject.title");
        drawGuideText(graphics, title, 18, 14, DCPUiTheme.TEXT, false);
        drawGuideText(graphics, Component.translatable("guide.dysoncubeproject.navigation"),
                18, 31, DCPUiTheme.TEXT_MUTED, false);

        for (int index = 0; index < navigationButtons.size(); index++) {
            DCPUiTheme.drawSidebarItem(graphics, 12, 64 + index * 18,
                    SIDEBAR_WIDTH - 24, 17, index == page, DCPUiTheme.CYAN);
        }

        int contentLeft = CONTENT_X;
        int contentTop = 14;
        DCPUiTheme.drawCard(graphics, contentLeft, contentTop, CONTENT_WIDTH, 52, DCPUiTheme.BLUE);
        Component pageTitle = Component.translatable(DysonGuidePages.titleKey(page));
        drawGuideText(graphics, pageTitle, contentLeft + 16, contentTop + 12,
                DCPUiTheme.TEXT, false);
        Component pageNumber = Component.translatable("guide.dysoncubeproject.page_number",
                page + 1, DysonGuidePages.PAGE_COUNT);
        drawGuideText(graphics, pageNumber,
                contentLeft + CONTENT_WIDTH - guideTextWidth(pageNumber) - 16,
                contentTop + 13, DCPUiTheme.TEXT_MUTED, false);
        drawGuideText(graphics, Component.translatable("guide.dysoncubeproject.scroll_hint"),
                contentLeft + 16, contentTop + 32, DCPUiTheme.TEXT_MUTED, false);

        List<FormattedCharSequence> lines = font.split(
                Component.translatable(DysonGuidePages.bodyKey(page)),
                Math.max(1, Math.round((CONTENT_WIDTH - 32) * uiScale / guideTextScale())));
        boolean showSuffixTable = DysonGuidePages.showsFluxSuffixTable(page);
        String[][] suffixRows = showSuffixTable
                ? DysonGuidePages.fluxSuffixTableRows() : new String[0][];
        bodyLineCount = lines.size() + (showSuffixTable ? suffixRows.length + 1 : 0);
        int visibleLines = Math.max(1, (BODY_BOTTOM - BODY_TOP) / bodyLineHeightLocal());
        int maxScroll = bodyMaxScroll();
        bodyScroll = Math.max(0, Math.min(bodyScroll, maxScroll));
        graphics.fill(contentLeft, BODY_TOP - 6, contentLeft + CONTENT_WIDTH,
                BODY_BOTTOM + 4, 0xE60B1218);
        graphics.renderOutline(contentLeft, BODY_TOP - 6, CONTENT_WIDTH,
                BODY_BOTTOM - BODY_TOP + 10, DCPUiTheme.BORDER);
        graphics.enableScissor(scaledX(contentLeft + 1), scaledY(BODY_TOP - 5),
                scaledX(contentLeft + CONTENT_WIDTH - 1), scaledY(BODY_BOTTOM + 3));
        int textY = BODY_TOP - bodyScroll;
        for (FormattedCharSequence line : lines) {
            drawGuideText(graphics, line, contentLeft + 16, textY, DCPUiTheme.TEXT, false);
            textY += bodyLineHeightLocal();
        }
        if (showSuffixTable) {
            int rowHeight = bodyLineHeightLocal();
            graphics.fill(contentLeft + 8, textY - 1, contentLeft + CONTENT_WIDTH - 12,
                    textY + rowHeight - 1, 0xD0223542);
            drawGuideText(graphics,
                    Component.translatable("guide.dysoncubeproject.suffix_table.suffix"),
                    contentLeft + 16, textY, DCPUiTheme.CYAN, false);
            drawGuideText(graphics,
                    Component.translatable("guide.dysoncubeproject.suffix_table.exponent"),
                    contentLeft + 150, textY, DCPUiTheme.CYAN, false);
            drawGuideText(graphics,
                    Component.translatable("guide.dysoncubeproject.suffix_table.example"),
                    contentLeft + 270, textY, DCPUiTheme.CYAN, false);
            textY += rowHeight;
            for (int index = 0; index < suffixRows.length; index++) {
                String[] row = suffixRows[index];
                int rowTop = textY - 1;
                if ((index & 1) == 0) {
                    graphics.fill(contentLeft + 8, rowTop, contentLeft + CONTENT_WIDTH - 12,
                            textY + rowHeight - 1, 0x50283846);
                }
                drawGuideText(graphics, Component.literal(row[0]),
                        contentLeft + 16, textY, DCPUiTheme.TEXT, false);
                drawGuideText(graphics, Component.literal("10^" + row[1]),
                        contentLeft + 150, textY, DCPUiTheme.TEXT, false);
                drawGuideText(graphics, Component.translatable(
                                "guide.dysoncubeproject.suffix_table.value", "1" + row[0], row[1]),
                        contentLeft + 270, textY, DCPUiTheme.TEXT, false);
                textY += rowHeight;
            }
        }
        graphics.disableScissor();
        if (maxScroll > 0) {
            int barHeight = bodyScrollBarHeightLocal();
            int barY = bodyScrollBarTopLocal();
            graphics.fill(contentLeft + CONTENT_WIDTH - 8, barY,
                    contentLeft + CONTENT_WIDTH - 2, barY + barHeight, DCPUiTheme.CYAN);
        }

        graphics.pose().popPose();
        for (Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        updateLayout();
        double localMouseX = (mouseX - panelLeft) / uiScale;
        if (deltaY != 0 && localMouseX >= CONTENT_X) {
            int maxScroll = bodyMaxScroll();
            bodyScroll = Math.max(0, Math.min(maxScroll,
                    bodyScroll - (int) Math.round(deltaY * bodyLineHeightLocal() * 2.0D)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && bodyMaxScroll() > 0 && isMouseOverBodyScrollTrack(mouseX, mouseY)) {
            if (isMouseOverBodyScrollBar(mouseX, mouseY)) {
                draggingBodyScroll = true;
                bodyDragStartMouseY = mouseY;
                bodyDragStartScroll = bodyScroll;
                return true;
            }
            double localY = (mouseY - panelTop) / uiScale;
            int barHeight = bodyScrollBarHeightLocal();
            int travel = BODY_BOTTOM - BODY_TOP - barHeight;
            int maxScroll = bodyMaxScroll();
            if (travel > 0) {
                bodyScroll = Math.max(0, Math.min(maxScroll,
                        (int) Math.round((localY - BODY_TOP - barHeight / 2.0D)
                                / travel * maxScroll)));
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button,
                                 double dragX, double dragY) {
        if (draggingBodyScroll && button == 0) {
            int travel = BODY_BOTTOM - BODY_TOP - bodyScrollBarHeightLocal();
            int maxScroll = bodyMaxScroll();
            if (travel > 0 && maxScroll > 0) {
                double deltaLocal = (mouseY - bodyDragStartMouseY) / uiScale;
                bodyScroll = Math.max(0, Math.min(maxScroll,
                        bodyDragStartScroll + (int) Math.round(deltaLocal / travel * maxScroll)));
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingBodyScroll) {
            draggingBodyScroll = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 263) {
            selectPage(page - 1);
            return true;
        }
        if (keyCode == 262) {
            selectPage(page + 1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
