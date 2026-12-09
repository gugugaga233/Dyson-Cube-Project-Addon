package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundCosmicHeartRewardPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeart;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeartRewardCount;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeartRewardPlanCodec;
import com.hrznstudio.titanium.network.Message;
import java.math.BigInteger;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Settles the current Cosmic Heart batch and optionally keeps a manual plan for later batches. */
public class CosmicHeartRewardScreen extends Screen {
    private static final int GUI_WIDTH = 560;
    private static final int GUI_HEIGHT = 330;
    private static final int ROW_HEIGHT = 29;

    private final String[] appliedCounts = new String[CosmicHeart.RuleModification.values().length];
    private final String requiredChoices;
    private final boolean requiredCountValid;
    private final EditBox[] countInputs = new EditBox[CosmicHeart.RuleModification.values().length];
    private final Button[] minusButtons = new Button[CosmicHeart.RuleModification.values().length];
    private final Button[] maxButtons = new Button[CosmicHeart.RuleModification.values().length];
    private final Button[] plusButtons = new Button[CosmicHeart.RuleModification.values().length];
    private Button confirmButton;
    private Button waitingButton;
    private boolean hasSent;
    private boolean updatingInputs;
    private int maximumIndex = -1;
    private float uiScale = 1.0F;
    private int panelLeft;
    private int panelTop;
    private int viewportWidth;
    private int viewportHeight;

    public CosmicHeartRewardScreen(String serializedAppliedCounts) {
        this(serializedAppliedCounts, "1");
    }

    public CosmicHeartRewardScreen(String serializedAppliedCounts, String requiredChoices) {
        super(Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.title"));
        parseCounts(serializedAppliedCounts, this.appliedCounts);
        this.requiredChoices = requiredChoices == null || requiredChoices.isBlank()
                ? "1" : requiredChoices;
        this.requiredCountValid = isPositiveDisplayCount(this.requiredChoices);
    }

    @Override
    protected void init() {
        updateLayout();

        CosmicHeart.RuleModification[] rules = CosmicHeart.RuleModification.values();
        for (int i = 0; i < rules.length; i++) {
            final int index = i;
            int baseY = 64 + i * ROW_HEIGHT;
            int y = scaledY(baseY);
            this.minusButtons[i] = addRenderableWidget(DCPButton.create(scaledX(397), y + scaledSize(3),
                    scaledSize(24), scaledSize(22),
                    Component.literal("-"), button -> changeSelection(index, -1)));
            this.maxButtons[i] = addRenderableWidget(DCPButton.create(scaledX(358), y + scaledSize(3),
                    scaledSize(35), scaledSize(22),
                    Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.max"),
                    button -> selectMaximum(index), DCPUiTheme.GOLD));
            EditBox input = new EditBox(this.font, scaledX(424), y + scaledSize(5), scaledSize(90),
                    scaledSize(18),
                    Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.count"));
            input.setMaxLength(CosmicHeartRewardCount.MAX_INPUT_CHARACTERS);
            input.setFilter(CosmicHeartRewardScreen::isPotentialCount);
            input.setValue("0");
            input.setResponder(ignored -> {
                if (this.updatingInputs) return;
                this.maximumIndex = -1;
                refreshButtons();
            });
            this.countInputs[i] = addRenderableWidget(input);
            this.plusButtons[i] = addRenderableWidget(DCPButton.create(scaledX(517), y + scaledSize(3),
                    scaledSize(24), scaledSize(22),
                    Component.literal("+"), button -> changeSelection(index, 1)));
        }

        this.confirmButton = addRenderableWidget(DCPButton.create(scaledX(158), scaledY(GUI_HEIGHT - 32),
                scaledSize(170), scaledSize(22),
                Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.confirm", 0),
                button -> submitSettlement(), DCPUiTheme.GREEN));
        waitingButton = addRenderableWidget(DCPButton.create(scaledX(336), scaledY(GUI_HEIGHT - 32),
                scaledSize(140), scaledSize(22),
                Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.choose_required"),
                button -> { }, DCPUiTheme.GOLD));
        waitingButton.active = false;
        refreshButtons();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        updateLayout();
        int guiLeft = this.panelLeft;
        int guiTop = this.panelTop;
        int panelWidth = scaledSize(GUI_WIDTH);
        int panelHeight = scaledSize(GUI_HEIGHT);

        graphics.fill(guiLeft, guiTop, guiLeft + panelWidth, guiTop + panelHeight, 0xEC111820);
        graphics.renderOutline(guiLeft, guiTop, panelWidth, panelHeight, 0xFFFFD700);

        CosmicHeart.RuleModification[] rules = CosmicHeart.RuleModification.values();
        for (int i = 0; i < rules.length; i++) {
            int y = scaledY(55 + i * ROW_HEIGHT);
            int rowWidth = Math.max(1, panelWidth - scaledSize(20));
            int rowHeight = scaledSize(28);
            graphics.fill(scaledX(10), y, scaledX(GUI_WIDTH - 10), y + rowHeight,
                    i % 2 == 0 ? 0xA8242B33 : 0xA81D242C);
            graphics.renderOutline(scaledX(10), y, rowWidth, rowHeight, 0xFF394652);
        }

        for (Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }

        Component title = Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.title");
        graphics.drawString(this.font, title,
                guiLeft + (panelWidth - this.font.width(title)) / 2, scaledY(10), 0xFFFFD700, false);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.desc"),
                scaledX(14), scaledY(31), scaledSize(GUI_WIDTH - 28), 0xFFC8D1DC);
        drawFitted(graphics, Component.translatable("gui.dysoncubeproject.cosmic_heart.reward.required",
                        this.requiredChoices), scaledX(14), scaledY(43), scaledSize(GUI_WIDTH - 28),
                0xFFFFD166);
        Component hoveredRule = null;
        for (int i = 0; i < rules.length; i++) {
            int y = scaledY(55 + i * ROW_HEIGHT);

            Component ruleName = Component.translatable(
                    "gui.dysoncubeproject.cosmic_heart.reward.rule." + i);
            int color = !rules[i].repeatable && isNonZero(this.appliedCounts[i])
                    ? 0xFF7F8A94 : 0xFFF0F3F6;
            drawFitted(graphics, ruleName, scaledX(18), y + scaledSize(6), scaledSize(330), color);
            if (mouseX >= scaledX(10) && mouseX < scaledX(390)
                    && mouseY >= y && mouseY < y + scaledSize(28)) {
                hoveredRule = ruleName;
            }
            if (isNonZero(this.appliedCounts[i])) {
                graphics.drawString(this.font, Component.translatable(
                                "gui.dysoncubeproject.cosmic_heart.reward.applied",
                                this.appliedCounts[i]),
                        scaledX(18), y + scaledSize(16), 0xFF7FD6A3, false);
            }
        }
        if (hoveredRule != null) graphics.renderTooltip(this.font, hoveredRule, mouseX, mouseY);
    }

    private void changeSelection(int index, int delta) {
        CosmicHeart.RuleModification rule = CosmicHeart.RuleModification.values()[index];
        if (!rule.repeatable && isNonZero(this.appliedCounts[index])) return;
        this.maximumIndex = -1;
        BigInteger current;
        try {
            current = parseCount(this.countInputs[index].getValue());
        } catch (IllegalArgumentException exception) {
            current = BigInteger.ZERO;
        }
        BigInteger next = current.add(BigInteger.valueOf(delta)).max(BigInteger.ZERO);
        if (!rule.repeatable && next.compareTo(BigInteger.ONE) > 0) next = BigInteger.ONE;
        if (next.toString().length() <= CosmicHeartRewardCount.MAX_DECIMAL_DIGITS) {
            this.countInputs[index].setValue(next.toString());
        }
        refreshButtons();
    }

    /** Assigns the whole current settlement to one repeatable reward. */
    private void selectMaximum(int index) {
        CosmicHeart.RuleModification rule = CosmicHeart.RuleModification.values()[index];
        boolean unavailable = !rule.repeatable && isNonZero(this.appliedCounts[index]);
        if (this.hasSent || unavailable) return;

        if (!this.requiredCountValid) return;
        this.updatingInputs = true;
        try {
            for (int i = 0; i < this.countInputs.length; i++) {
                this.countInputs[i].setValue(i == index ? this.requiredChoices : "0");
            }
        } finally {
            this.updatingInputs = false;
        }
        this.maximumIndex = index;
        refreshButtons();
    }

    private void refreshButtons() {
        CosmicHeart.RuleModification[] rules = CosmicHeart.RuleModification.values();
        BigInteger total = BigInteger.ZERO;
        boolean valid = true;
        boolean exactMaximum = this.maximumIndex >= 0 && this.maximumIndex < rules.length;
        for (int i = 0; i < rules.length; i++) {
            boolean unavailable = !rules[i].repeatable && isNonZero(this.appliedCounts[i]);
            this.countInputs[i].active = !unavailable && !exactMaximum;
            BigInteger count;
            if (exactMaximum && i == this.maximumIndex) {
                count = BigInteger.ONE;
            } else {
                try {
                    count = parseCount(this.countInputs[i].getValue());
                    if (!rules[i].repeatable && count.compareTo(BigInteger.ONE) > 0) valid = false;
                    total = total.add(count);
                } catch (IllegalArgumentException exception) {
                    count = BigInteger.ZERO;
                    valid = false;
                }
            }
            this.minusButtons[i].active = !exactMaximum && !unavailable && count.signum() > 0;
            this.maxButtons[i].active = !unavailable && rules[i].repeatable
                    && !this.hasSent && this.requiredCountValid;
            this.plusButtons[i].active = !exactMaximum && !unavailable;
        }
        this.confirmButton.active = valid && (exactMaximum || total.signum() > 0) && !this.hasSent;
        this.confirmButton.setMessage(Component.translatable(
                "gui.dysoncubeproject.cosmic_heart.reward.confirm",
                exactMaximum ? this.requiredChoices : compact(total)));
    }

    private static boolean isPositiveDisplayCount(String value) {
        if (value == null || value.isBlank() || value.stripLeading().startsWith("-")) return false;
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character >= '1' && character <= '9') return true;
        }
        return false;
    }

    private void submitSettlement() {
        if (this.hasSent || !this.confirmButton.active) return;
        this.hasSent = true;
        refreshButtons();
        StringBuilder serialized = new StringBuilder();
        for (int i = 0; i < this.countInputs.length; i++) {
            if (i > 0) serialized.append(';');
            serialized.append(i == this.maximumIndex
                    ? CosmicHeartRewardPlanCodec.EXACT_BATCH_TOKEN
                    : this.countInputs[i].getValue());
        }
        DysonCubeProject.NETWORK.sendToServer(
                (Message) new ServerboundCosmicHeartRewardPacket(serialized.toString()));
        onClose();
    }

    private static void parseCounts(String serialized, String[] destination) {
        java.util.Arrays.fill(destination, "0");
        if (serialized == null) return;
        String[] parts = serialized.split(",", -1);
        if (parts.length != destination.length) return;
        System.arraycopy(parts, 0, destination, 0, parts.length);
    }

    private static BigInteger parseCount(String input) {
        return CosmicHeartRewardCount.parseBigInteger(input);
    }

    private static boolean isPotentialCount(String value) {
        if (value == null || value.length() > CosmicHeartRewardCount.MAX_INPUT_CHARACTERS) return false;
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (!Character.isDigit(character) && character != 'e' && character != 'E'
                    && character != '+' && character != '.') return false;
        }
        return true;
    }

    private static boolean isNonZero(String value) {
        return value != null && !value.equals("0") && !value.isBlank();
    }

    private static String compact(BigInteger value) {
        String decimal = value.toString();
        if (decimal.length() <= 12) return decimal;
        return decimal.substring(0, 4) + "E" + (decimal.length() - 1);
    }

    private void updateLayout() {
        int nextViewportWidth = DCPUiScale.guiScaledWidth(this.width);
        int nextViewportHeight = DCPUiScale.guiScaledHeight(this.height);
        float widthScale = Math.max(0.1F, (nextViewportWidth - 12.0F) / GUI_WIDTH);
        float heightScale = Math.max(0.1F, (nextViewportHeight - 12.0F) / GUI_HEIGHT);
        float nextUiScale = DCPUiScale.responsiveScale(Math.min(widthScale, heightScale));
        if (!Float.isFinite(nextUiScale) || nextUiScale <= 0.0F) nextUiScale = 0.1F;
        int nextPanelLeft = (nextViewportWidth - Math.round(GUI_WIDTH * nextUiScale)) / 2;
        int nextPanelTop = (nextViewportHeight - Math.round(GUI_HEIGHT * nextUiScale)) / 2;
        boolean changed = this.viewportWidth != nextViewportWidth
                || this.viewportHeight != nextViewportHeight
                || Math.abs(this.uiScale - nextUiScale) > 1.0E-4F
                || this.panelLeft != nextPanelLeft || this.panelTop != nextPanelTop;
        this.viewportWidth = nextViewportWidth;
        this.viewportHeight = nextViewportHeight;
        this.uiScale = nextUiScale;
        this.panelLeft = nextPanelLeft;
        this.panelTop = nextPanelTop;
        if (changed) updateWidgetLayout();
    }

    private void updateWidgetLayout() {
        CosmicHeart.RuleModification[] rules = CosmicHeart.RuleModification.values();
        for (int i = 0; i < rules.length; i++) {
            int baseY = 64 + i * ROW_HEIGHT;
            setBounds(this.minusButtons[i], 397, baseY + 3, 24, 22);
            setBounds(this.maxButtons[i], 358, baseY + 3, 35, 22);
            setBounds(this.countInputs[i], 424, baseY + 5, 90, 18);
            setBounds(this.plusButtons[i], 517, baseY + 3, 24, 22);
        }
        setBounds(this.confirmButton, 158, GUI_HEIGHT - 32, 170, 22);
        setBounds(this.waitingButton, 336, GUI_HEIGHT - 32, 140, 22);
    }

    private void setBounds(@org.jetbrains.annotations.Nullable net.minecraft.client.gui.components.AbstractWidget widget,
                           int x, int y, int widgetWidth, int widgetHeight) {
        if (widget == null) return;
        widget.setPosition(scaledX(x), scaledY(y));
        widget.setSize(scaledSize(widgetWidth), scaledSize(widgetHeight));
    }

    private int scaledX(int value) {
        return this.panelLeft + Math.round(value * this.uiScale);
    }

    private int scaledY(int value) {
        return this.panelTop + Math.round(value * this.uiScale);
    }

    private int scaledSize(int value) {
        return Math.max(1, Math.round(value * this.uiScale));
    }

    private void drawFitted(GuiGraphics graphics, Component text, int x, int y,
                            int maximumWidth, int color) {
        if (maximumWidth <= 0) return;
        if (this.font.width(text) <= maximumWidth) {
            graphics.drawString(this.font, text, x, y, color, false);
            return;
        }
        String suffix = "...";
        if (maximumWidth <= this.font.width(suffix)) {
            graphics.drawString(this.font,
                    Component.literal(this.font.plainSubstrByWidth(text.getString(), maximumWidth)),
                    x, y, color, false);
            return;
        }
        String clipped = this.font.plainSubstrByWidth(
                text.getString(), maximumWidth - this.font.width(suffix));
        graphics.drawString(this.font, Component.literal(clipped + suffix),
                x, y, color, false);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // The server keeps this player protected until a valid reward is chosen.
        if (keyCode == 256) return true;
        if (keyCode == 257 && this.confirmButton.active) {
            submitSettlement();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        // In singleplayer this prevents the world from ticking behind the mandatory choice.
        // Multiplayer remains protected by the server-side selection guard.
        return true;
    }
}
