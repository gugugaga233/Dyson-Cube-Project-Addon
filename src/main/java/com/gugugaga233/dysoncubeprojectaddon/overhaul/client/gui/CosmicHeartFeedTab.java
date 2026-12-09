package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.StarData;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** Read-only Cosmic Heart structure progress. Materials arrive through rail ejectors. */
public class CosmicHeartFeedTab extends Screen {

    private static final int GUI_WIDTH = 620;
    private static final int GUI_HEIGHT = 340;
    private static final int LORE_X = 14;
    private static final int LORE_Y = 42;
    private static final int LORE_WIDTH = 362;
    private static final int LORE_HEIGHT = 286;
    private static final int INFO_X = 390;
    private static final int INFO_WIDTH = 216;
    private StarData starData = StarData.SUN;
    private double progress;
    private boolean active;
    private boolean complete;
    private String beamProgress = "0 / 0";
    private String sailProgress = "0 / 0";
    private int loreScroll;
    private int loreLineCount;
    private Boolean previousModernUiSdf;
    @Nullable
    private ResourceLocation starTexture;

    protected CosmicHeartFeedTab() {
        super(Component.translatable("gui.dysoncubeproject.cosmic_heart.feed.title"));
    }

    public void updateData(StarData star, double progress, boolean active, boolean complete,
                           String beamProgress, String sailProgress,
                           @Nullable ResourceLocation texture) {
        this.starData = star == null ? StarData.SUN : star;
        this.progress = Math.max(0.0D, Math.min(100.0D, progress));
        this.active = active;
        this.complete = complete;
        this.beamProgress = beamProgress == null ? "0 / 0" : beamProgress;
        this.sailProgress = sailProgress == null ? "0 / 0" : sailProgress;
        this.starTexture = texture;
    }

    @Override
    protected void init() {
        if (this.previousModernUiSdf == null) {
            this.previousModernUiSdf = DCPUiTheme.disableModernUiSdf();
        }
        super.init();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (this.width - GUI_WIDTH) / 2;
        int top = (this.height - GUI_HEIGHT) / 2;

        graphics.fill(left, top, left + GUI_WIDTH, top + GUI_HEIGHT, 0xE612151A);
        graphics.renderOutline(left, top, GUI_WIDTH, GUI_HEIGHT, 0xFFFFD45E);
        drawCentered(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.feed.title"), top + 10, 0xFFFFD45E);

        graphics.fill(left + LORE_X, top + LORE_Y,
                left + LORE_X + LORE_WIDTH, top + LORE_Y + LORE_HEIGHT, 0xE60B1218);
        graphics.renderOutline(left + LORE_X, top + LORE_Y,
                LORE_WIDTH, LORE_HEIGHT, 0xFF8B6CFF);
        DCPUiTheme.drawCrispString(graphics, this.font, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.lore_heading"),
                left + LORE_X + 12, top + LORE_Y + 8, 0xFFBDA6FF, false);
        drawLore(graphics, left, top);

        int infoTop = top + LORE_Y;
        graphics.fill(left + INFO_X, infoTop, left + INFO_X + INFO_WIDTH,
                infoTop + LORE_HEIGHT, 0xB8182028);
        graphics.renderOutline(left + INFO_X, infoTop, INFO_WIDTH, LORE_HEIGHT, 0xFF526575);
        drawFitted(graphics, Component.translatable(
                "gui.dysoncubeproject.current_star", this.starData.localizedDisplayName()),
                left + INFO_X + 10, infoTop + 12, INFO_WIDTH - 20, 0xFFF0F3F5);
        if (this.starTexture != null) {
            graphics.blit(this.starTexture, left + INFO_X + INFO_WIDTH - 62, infoTop + 30,
                    0, 0, 48, 48, 128, 128);
        }

        int barLeft = left + INFO_X + 10;
        int barTop = infoTop + 84;
        int barWidth = INFO_WIDTH - 20;
        int filled = (int) Math.round(barWidth * this.progress / 100.0D);
        DCPUiTheme.drawCrispWordWrap(graphics, this.font, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart_progress", String.format("%.6f", this.progress)),
                barLeft, infoTop + 64, barWidth, 0xFFFFB347);
        graphics.fill(barLeft, barTop, barLeft + barWidth, barTop + 10, 0xFF30363D);
        graphics.fill(barLeft, barTop, barLeft + filled, barTop + 10, 0xFFFFB347);
        graphics.renderOutline(barLeft, barTop, barWidth, 10, 0xFF7D8790);

        Component state = Component.translatable(complete
                ? "gui.dysoncubeproject.status.complete"
                : active ? "gui.dysoncubeproject.status.active"
                : "gui.dysoncubeproject.status.inactive");
        drawFitted(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart_status", state),
                barLeft, infoTop + 102, barWidth, active ? 0xFFFFD45E : 0xFF889096);
        drawFitted(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.beams", this.beamProgress),
                barLeft, infoTop + 122, barWidth, 0xFF8FDC9A);
        drawFitted(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.sails", this.sailProgress),
                barLeft, infoTop + 140, barWidth, 0xFF66D9EF);

        int helpY = infoTop + 168;
        helpY = drawWrapped(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.launcher_hint"),
                barLeft, helpY, barWidth, 0xFFC5CDD3) + 6;
        helpY = drawWrapped(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.manual_hint"),
                barLeft, helpY, barWidth, 0xFFAAB5BC) + 6;
        drawWrapped(graphics, Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.no_auto"),
                barLeft, helpY, barWidth, 0xFFFFD166);
        DCPUiTheme.drawCrispString(graphics, this.font, Component.translatable(
                "gui.dysoncubeproject.close_esc"),
                left + INFO_X + 10, top + GUI_HEIGHT - 14, 0xFF888888, false);
    }

    private void drawLore(GuiGraphics graphics, int left, int top) {
        List<FormattedCharSequence> lines = this.font.split(
                Component.translatable("gui.dysoncubeproject.cosmic_heart.lore"), LORE_WIDTH - 24);
        this.loreLineCount = lines.size();
        int visibleLines = Math.max(1, (LORE_HEIGHT - 30) / this.font.lineHeight);
        int maxScroll = Math.max(0, (lines.size() - visibleLines) * this.font.lineHeight);
        this.loreScroll = Math.max(0, Math.min(this.loreScroll, maxScroll));
        graphics.enableScissor(left + LORE_X + 1, top + LORE_Y + 24,
                left + LORE_X + LORE_WIDTH - 1, top + LORE_Y + LORE_HEIGHT - 5);
        int textY = top + LORE_Y + 27 - this.loreScroll;
        for (FormattedCharSequence line : lines) {
            DCPUiTheme.drawCrispString(graphics, this.font, line,
                    left + LORE_X + 12, textY,
                    0xFFE0E4E8, false);
            textY += this.font.lineHeight;
        }
        graphics.disableScissor();
        if (maxScroll > 0) {
            int trackTop = top + LORE_Y + 27;
            int trackHeight = LORE_HEIGHT - 36;
            int barHeight = Math.max(14, trackHeight * visibleLines / this.loreLineCount);
            int barY = trackTop + (trackHeight - barHeight) * this.loreScroll / maxScroll;
            graphics.fill(left + LORE_X + LORE_WIDTH - 7, trackTop,
                    left + LORE_X + LORE_WIDTH - 4, trackTop + trackHeight, 0xFF263541);
            graphics.fill(left + LORE_X + LORE_WIDTH - 8, barY,
                    left + LORE_X + LORE_WIDTH - 3, barY + barHeight, 0xFFFFD45E);
        }
    }

    private void drawFitted(GuiGraphics graphics, Component text, int x, int y,
                            int maximumWidth, int color) {
        if (maximumWidth <= 0) return;
        DCPUiTheme.drawFitted(graphics, this.font, text, x, y, maximumWidth, color);
    }

    private int drawWrapped(GuiGraphics graphics, Component text, int x, int y,
                            int maximumWidth, int color) {
        int lineCount = this.font.split(text, maximumWidth).size();
        DCPUiTheme.drawCrispWordWrap(graphics, this.font, text, x, y, maximumWidth, color);
        return y + this.font.lineHeight * lineCount;
    }

    private void drawCentered(GuiGraphics graphics, Component text, int y, int color) {
        DCPUiTheme.drawCrispString(graphics, this.font, text,
                (this.width - this.font.width(text)) / 2, y, color, false);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int left = (this.width - GUI_WIDTH) / 2;
        int top = (this.height - GUI_HEIGHT) / 2;
        boolean insideLore = mouseX >= left + LORE_X && mouseX < left + LORE_X + LORE_WIDTH
                && mouseY >= top + LORE_Y && mouseY < top + LORE_Y + LORE_HEIGHT;
        if (deltaY != 0.0D && insideLore) {
            int visibleLines = Math.max(1, (LORE_HEIGHT - 30) / this.font.lineHeight);
            int maxScroll = Math.max(0, (this.loreLineCount - visibleLines) * this.font.lineHeight);
            this.loreScroll = Math.max(0, Math.min(maxScroll,
                    this.loreScroll - (int) Math.round(deltaY * this.font.lineHeight * 2.0D)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        DCPUiTheme.restoreModernUiSdf(this.previousModernUiSdf);
        this.previousModernUiSdf = null;
        super.removed();
    }
}

