package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundPrimordialQiChoicePacket;
import com.hrznstudio.titanium.network.Message;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * 鸿蒙之气道痕烙印选择界面
 * <p>
 * 每 10 次触发鸿蒙之气时弹出，玩家选择道痕烙印方向。
 * 三个选项：
 * <ul>
 *   <li>根源共鸣 — 基数 ×10（当前实现：统一应用）</li>
 *   <li>法则刻印 — 物理常数修改（简化实现）</li>
 *   <li>道脉共鸣 — 输出 ×10（当前实现：统一应用）</li>
 * </ul>
 */
public class PrimordialQiChoiceScreen extends Screen {

    private static final int GUI_WIDTH = 620;
    private static final int GUI_HEIGHT = 340;
    private static final int LORE_X = 16;
    private static final int LORE_Y = 48;
    private static final int LORE_WIDTH = 366;
    private static final int LORE_HEIGHT = 270;
    private static final int OPTION_X = 400;
    private static final int OPTION_WIDTH = 200;

    private final String qiCount;
    private int loreScroll;
    private int loreLineCount;
    private Boolean previousModernUiSdf;
    @Nullable
    private Button rootButton;
    @Nullable
    private Button lawButton;
    @Nullable
    private Button veinButton;

    public PrimordialQiChoiceScreen(String qiCount) {
        super(Component.translatable("gui.dysoncubeproject.primordial_qi.title"));
        this.qiCount = qiCount;
    }

    @Override
    protected void init() {
        if (this.previousModernUiSdf == null) {
            this.previousModernUiSdf = DCPUiTheme.disableModernUiSdf();
        }
        int guiLeft = (this.width - GUI_WIDTH) / 2;
        int guiTop = (this.height - GUI_HEIGHT) / 2;

        this.rootButton = DCPButton.create(guiLeft + OPTION_X, guiTop + 104, OPTION_WIDTH, 30,
                Component.translatable("gui.dysoncubeproject.primordial_qi.choice_root"),
                btn -> onSelect(0), DCPUiTheme.CYAN);
        this.addRenderableWidget(this.rootButton);

        this.lawButton = DCPButton.create(guiLeft + OPTION_X, guiTop + 146, OPTION_WIDTH, 30,
                Component.translatable("gui.dysoncubeproject.primordial_qi.choice_law"),
                btn -> onSelect(1), DCPUiTheme.GOLD);
        this.addRenderableWidget(this.lawButton);

        this.veinButton = DCPButton.create(guiLeft + OPTION_X, guiTop + 188, OPTION_WIDTH, 30,
                Component.translatable("gui.dysoncubeproject.primordial_qi.choice_vein"),
                btn -> onSelect(2), DCPUiTheme.PURPLE);
        this.addRenderableWidget(this.veinButton);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(0, 0, this.width, this.height, 0xB0080D13);
        guiGraphics.flush();

        int guiLeft = (this.width - GUI_WIDTH) / 2;
        int guiTop = (this.height - GUI_HEIGHT) / 2;

        guiGraphics.fill(guiLeft, guiTop, guiLeft + GUI_WIDTH, guiTop + GUI_HEIGHT, 0xCC111111);
        guiGraphics.renderOutline(guiLeft, guiTop, GUI_WIDTH, GUI_HEIGHT, 0xFFFFAA00);

        Component title = Component.translatable("gui.dysoncubeproject.primordial_qi.title")
                .append(Component.translatable("gui.dysoncubeproject.primordial_qi.layer", qiCount));
        DCPUiTheme.drawCrispString(guiGraphics, this.font, title,
                guiLeft + (GUI_WIDTH - this.font.width(title)) / 2, guiTop + 10,
                0xFFFFAA00, false);

        guiGraphics.fill(guiLeft + LORE_X, guiTop + LORE_Y,
                guiLeft + LORE_X + LORE_WIDTH, guiTop + LORE_Y + LORE_HEIGHT, 0xE60B1218);
        guiGraphics.renderOutline(guiLeft + LORE_X, guiTop + LORE_Y,
                LORE_WIDTH, LORE_HEIGHT, 0xFF8B6CFF);
        DCPUiTheme.drawCrispString(guiGraphics, this.font,
                Component.translatable("gui.dysoncubeproject.primordial_qi.lore_heading"),
                guiLeft + LORE_X + 12, guiTop + LORE_Y + 8, 0xFFBDA6FF, false);

        List<FormattedCharSequence> lines = this.font.split(primordialQiLore(), LORE_WIDTH - 24);
        this.loreLineCount = lines.size();
        int visibleLines = Math.max(1, (LORE_HEIGHT - 30) / this.font.lineHeight);
        int maxScroll = Math.max(0, (lines.size() - visibleLines) * this.font.lineHeight);
        this.loreScroll = Math.max(0, Math.min(this.loreScroll, maxScroll));
        guiGraphics.enableScissor(guiLeft + LORE_X + 1, guiTop + LORE_Y + 24,
                guiLeft + LORE_X + LORE_WIDTH - 1, guiTop + LORE_Y + LORE_HEIGHT - 5);
        int textY = guiTop + LORE_Y + 27 - this.loreScroll;
        for (FormattedCharSequence line : lines) {
            DCPUiTheme.drawCrispString(guiGraphics, this.font, line,
                    guiLeft + LORE_X + 12, textY,
                    0xFFE0E4E8, false);
            textY += this.font.lineHeight;
        }
        guiGraphics.disableScissor();
        drawScrollbar(guiGraphics, guiLeft, guiTop, visibleLines, maxScroll);

        guiGraphics.fill(guiLeft + OPTION_X - 10, guiTop + LORE_Y,
                guiLeft + OPTION_X + OPTION_WIDTH + 10, guiTop + LORE_Y + LORE_HEIGHT, 0xB8182028);
        guiGraphics.renderOutline(guiLeft + OPTION_X - 10, guiTop + LORE_Y,
                OPTION_WIDTH + 20, LORE_HEIGHT, 0xFF526575);
        DCPUiTheme.drawCrispWordWrap(guiGraphics, this.font,
                Component.translatable("gui.dysoncubeproject.primordial_qi.desc"),
                guiLeft + OPTION_X, guiTop + 57, OPTION_WIDTH, 0xFFCDD5DB);

        DCPUiTheme.drawCrispString(guiGraphics, this.font,
                Component.translatable("gui.dysoncubeproject.close_esc"),
                guiLeft + GUI_WIDTH - OPTION_WIDTH - 10, guiTop + GUI_HEIGHT - 22,
                0xFF888888, false);
        guiGraphics.flush();
    }

    private Component primordialQiLore() {
        return Component.translatable("gui.dysoncubeproject.primordial_qi.lore",
                this.qiCount, this.qiCount, this.qiCount,
                Component.translatable("gui.dysoncubeproject.primordial_qi.awakening_pending"));
    }

    private void drawScrollbar(GuiGraphics graphics, int guiLeft, int guiTop,
                               int visibleLines, int maxScroll) {
        if (maxScroll <= 0 || this.loreLineCount <= 0) return;
        int trackTop = guiTop + LORE_Y + 27;
        int trackHeight = LORE_HEIGHT - 36;
        int barHeight = Math.max(14, trackHeight * visibleLines / this.loreLineCount);
        int barY = trackTop + (trackHeight - barHeight) * this.loreScroll / maxScroll;
        graphics.fill(guiLeft + LORE_X + LORE_WIDTH - 7, trackTop,
                guiLeft + LORE_X + LORE_WIDTH - 4, trackTop + trackHeight, 0xFF263541);
        graphics.fill(guiLeft + LORE_X + LORE_WIDTH - 8, barY,
                guiLeft + LORE_X + LORE_WIDTH - 3, barY + barHeight, 0xFFFFAA00);
    }

    private void onSelect(int choiceIndex) {
        DysonCubeProject.NETWORK.sendToServer((Message)new ServerboundPrimordialQiChoicePacket(choiceIndex));
        this.onClose();
    }

    @Override
    public void removed() {
        DCPUiTheme.restoreModernUiSdf(this.previousModernUiSdf);
        this.previousModernUiSdf = null;
        super.removed();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int guiLeft = (this.width - GUI_WIDTH) / 2;
        int guiTop = (this.height - GUI_HEIGHT) / 2;
        boolean insideLore = mouseX >= guiLeft + LORE_X && mouseX < guiLeft + LORE_X + LORE_WIDTH
                && mouseY >= guiTop + LORE_Y && mouseY < guiTop + LORE_Y + LORE_HEIGHT;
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) {
            onClose();
            return true;
        }
        if (keyCode == 257) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

