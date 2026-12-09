package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.mojang.logging.LogUtils;
import com.lowdragmc.lowdraglib2.client.LDLibClientConfig;
import com.lowdragmc.lowdraglib2.client.font.GlyphBucket;
import com.lowdragmc.lowdraglib2.client.font.LDFontManager;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.math.Size;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

/** Shared opaque backdrop for LDLib2 screens. */
abstract class DCPModularUIScreen extends ModularUIScreen {
    private static final int VIEWPORT_MARGIN = 12;
    private static final Logger LOGGER = LogUtils.getLogger();
    private final int accent;
    private LDLibClientConfig.FontRenderMode previousFontRenderMode;
    private boolean changedFontRenderMode;
    private Boolean previousModernUiSdf;

    protected DCPModularUIScreen(ModularUI modularUI, Component title, int accent) {
        super(modularUI, title);
        this.accent = accent;
        this.previousFontRenderMode = null;
        this.changedFontRenderMode = false;
    }

    @Override
    public void init() {
        prepareCrispRendering();
        super.init();
        LOGGER.debug("Dyson UI {} initialized: screen={}x{}, guiScale={}, modular={}x{}",
                getClass().getSimpleName(), width, height,
                Minecraft.getInstance().getWindow().getGuiScale(),
                Math.round(modularUI.getWidth()), Math.round(modularUI.getHeight()));
    }

    private void prepareCrispRendering() {
        this.previousFontRenderMode = LDLibClientConfig.fontRenderMode();
        if (this.previousFontRenderMode != LDLibClientConfig.FontRenderMode.VANILLA) {
            LDLibClientConfig.INSTANCE.fontRenderMode.set(
                    LDLibClientConfig.FontRenderMode.VANILLA);
            this.changedFontRenderMode = true;
            refreshLdLibFontCaches();
        }
        if (this.previousModernUiSdf == null) {
            this.previousModernUiSdf = DCPUiTheme.disableModernUiSdf();
        }
    }

    private static void refreshLdLibFontCaches() {
        GlyphBucket.reset();
        LDFontManager.INSTANCE.invalidate();
    }

    protected static ModularUI responsiveUi(UIElement canvas, int preferredWidth, int preferredHeight) {
        return responsiveUi(canvas, preferredWidth, preferredHeight, false);
    }

    protected static ModularUI responsiveUi(UIElement canvas, int preferredWidth, int preferredHeight,
                                            boolean fitAvailableViewport) {
        UIElement root = new UIElement();
        root.layout(layout -> layout.width(preferredWidth).height(preferredHeight)
                .flexDirection(FlexDirection.COLUMN).flexGrow(0).flexShrink(0));
        canvas.layout(layout -> layout.flexGrow(0).flexShrink(0));
        root.addChild(canvas);
        return ModularUI.of(UI.of(root, screenSize -> {
            int viewportMargin = fitAvailableViewport ? 0 : VIEWPORT_MARGIN;
            float scale = DCPUiScale.fitScale(screenSize.getWidth(), screenSize.getHeight(),
                    preferredWidth, preferredHeight, viewportMargin);
            int actualWidth = Math.max(1, Math.round(preferredWidth * scale));
            int actualHeight = Math.max(1, Math.round(preferredHeight * scale));
            root.layout(layout -> layout.width(actualWidth).height(actualHeight));
            canvas.layout(layout -> layout.width(preferredWidth).height(preferredHeight)
                    .flexGrow(0).flexShrink(0));
            canvas.transform(transform -> transform.pivot(0.0F, 0.0F).scale(scale));
            return Size.of(Math.max(1, actualWidth), Math.max(1, actualHeight));
        }));
    }

    protected static void installScrollbarDragFix(ScrollerView scrollerView) {
        installScrollbarDragFix(scrollerView.verticalScroller);
    }

    private static void installScrollbarDragFix(Scroller scroller) {
        scroller.addEventListener("mouseDown", event -> {
            if (event.button != 0 || event.target == scroller.scrollBar
                    || !scroller.scrollBar.isMouseOver(event.x, event.y)) {
                return;
            }
            scroller.scrollBar.startDrag(scroller.getValue(), null);
            event.stopImmediatePropagation();
        }, true);
        scroller.scrollBar.addEventListener("dragSourceUpdate", event -> {
            if (event.dragHandler == null) {
                return;
            }
            Object draggingObject = event.dragHandler.getDraggingObject();
            if (!(draggingObject instanceof Float)) {
                return;
            }
            float trackHeight = scroller.scrollContainer.getContentHeight();
            float thumbHeight = scroller.scrollBar.getSizeHeight();
            float travel = trackHeight - thumbHeight;
            float range = scroller.getMaxValue() - scroller.getMinValue();
            if (travel <= 0.0f || range <= 0.0f) {
                return;
            }
            float currentY = scroller.getLocalMouse(event.x, event.y).y;
            float startY = scroller.getLocalMouse(event.dragStartX, event.dragStartY).y;
            float deltaY = currentY - startY;
            float initialValue = ((Float) draggingObject).floatValue();
            scroller.setValue(initialValue + deltaY / travel * range);
            event.stopImmediatePropagation();
        }, true);
    }

    @Override
    public void removed() {
        if (changedFontRenderMode) {
            LDLibClientConfig.INSTANCE.fontRenderMode.set(previousFontRenderMode);
            refreshLdLibFontCaches();
        }
        DCPUiTheme.restoreModernUiSdf(previousModernUiSdf);
        previousModernUiSdf = null;
        super.removed();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        DCPUiTheme.drawBackdrop(graphics, width, height);
        int panelWidth = Math.round(modularUI.getWidth());
        int panelHeight = Math.round(modularUI.getHeight());
        if (panelWidth > 0 && panelHeight > 0) {
            DCPUiTheme.drawPanel(graphics, leftPos - 2, topPos - 2,
                    panelWidth + 4, panelHeight + 4, accent);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
        for (Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
        graphics.flush();
    }
}
