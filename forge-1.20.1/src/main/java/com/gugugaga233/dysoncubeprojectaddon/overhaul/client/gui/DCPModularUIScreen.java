package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ModularUI;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ScrollerView;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.UIElement;
import java.lang.reflect.Field;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

/** Renders the original modular page trees on the Forge 1.20.1 GUI backend. */
abstract class DCPModularUIScreen extends Screen {
    protected final ModularUI modularUI;
    private final int accent;
    private Field modernUiSdfField;
    private Boolean previousModernUiSdf;

    protected DCPModularUIScreen(ModularUI ui, Component title, int accent) {
        super(title);
        modularUI = ui;
        this.accent = accent;
    }

    @Override
    protected void init() {
        disableModernUiSdfForThisScreen();
        modularUI.arrange(width, height);
    }

    private void disableModernUiSdfForThisScreen() {
        if (modernUiSdfField != null || !ModList.get().isLoaded("modernui")) return;
        try {
            Class<?> renderer = Class.forName("icyllis.modernui.mc.text.ModernTextRenderer");
            Field field;
            try {
                field = renderer.getField("sAllowSDFTextIn2D");
            } catch (NoSuchFieldException exception) {
                field = renderer.getDeclaredField("sAllowSDFTextIn2D");
                field.setAccessible(true);
            }
            if (field.getType() != boolean.class) return;
            previousModernUiSdf = field.getBoolean(null);
            modernUiSdfField = field;
            field.setBoolean(null, false);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            modernUiSdfField = null;
            previousModernUiSdf = null;
        }
    }

    protected static ModularUI responsiveUi(UIElement canvas, int width, int height) {
        return responsiveUi(canvas, width, height, false);
    }

    protected static ModularUI responsiveUi(UIElement canvas, int width, int height, boolean fitViewport) {
        return new ModularUI(canvas, width, height, fitViewport);
    }

    protected static void installScrollbarDragFix(ScrollerView scroller) {
        // The Forge backend implements thumb and track dragging directly.
    }

    @Override
    public void removed() {
        modularUI.release();
        if (modernUiSdfField != null && previousModernUiSdf != null) {
            try {
                modernUiSdfField.setBoolean(null, previousModernUiSdf);
            } catch (IllegalAccessException | RuntimeException ignored) {
            }
        }
        modernUiSdfField = null;
        previousModernUiSdf = null;
        super.removed();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        DCPUiTheme.drawBackdrop(graphics, width, height);
        modularUI.arrange(width, height);
        DCPUiTheme.drawPanel(graphics, (width - modularUI.getWidth()) / 2 - 2,
                (height - modularUI.getHeight()) / 2 - 2,
                modularUI.getWidth() + 4, modularUI.getHeight() + 4, accent);
        modularUI.render(graphics, mouseX, mouseY);
        graphics.flush();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return modularUI.click(x, y, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        return modularUI.wheel(x, y, amount) || super.mouseScrolled(x, y, amount);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return modularUI.drag(x, y, button) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        modularUI.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
