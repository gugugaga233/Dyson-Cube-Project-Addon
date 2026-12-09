package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AmountFormat;
import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.RepoSlot;
import appeng.client.gui.me.common.StackSizeRenderer;
import appeng.client.gui.style.ScreenStyle;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.inventory.ClickType;
import com.mojang.blaze3d.platform.InputConstants;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAlephSymbol;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonStorageCellRules;
import appeng.core.AELog;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.Tooltips;
import appeng.menu.me.common.GridInventoryEntry;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2ExactAmountDisplay;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class DysonAETerminalScreen extends MEStorageScreen<DysonAETerminalMenu> {
    static final String STYLE_PATH = "/screens/terminals/dyson_terminal.json";

    public DysonAETerminalScreen(DysonAETerminalMenu menu,
                                 Inventory playerInventory,
                                 Component title,
                                 ScreenStyle style) {
        super(menu, playerInventory, title, style);
        var batchButton = new BatchToolbarButton(
                ignored -> dcpAddon$selectingBatchOutput = !dcpAddon$selectingBatchOutput,
                () -> Component.translatable(dcpAddon$selectingBatchOutput
                        ? "gui.dysoncubeproject.ae2.batch.select_output_active"
                        : "gui.dysoncubeproject.ae2.batch.select_output"));
        addToLeftToolbar(batchButton);
        addToLeftToolbar(new OrdersToolbarButton(ignored -> {
            dcpAddon$selectingBatchOutput = false;
            switchToScreen(new BatchOrdersScreen(this));
        }));
        addToLeftToolbar(new CpuOrdersToolbarButton(ignored -> {
            dcpAddon$selectingBatchOutput = false;
            switchToScreen(new CpuOrdersScreen(this));
        }));
        addToLeftToolbar(new CookingOrdersToolbarButton(ignored -> {
            dcpAddon$selectingBatchOutput = false;
            switchToScreen(new CookingOrdersScreen(this));
        }));
    }

    private boolean dcpAddon$selectingBatchOutput;

    static final class CookingOrdersToolbarButton extends IconButton {
        CookingOrdersToolbarButton(Button.OnPress onPress) { super(onPress); }

        @Override
        protected Icon getIcon() { return Icon.VIEW_MODE_CRAFTING; }

        @Override
        public List<Component> getTooltipMessage() {
            return List.of(Component.translatableWithFallback(
                    "gui.dysoncubeproject.ae2.cooking.orders", "处理中订单"));
        }
    }

    static final class CpuOrdersToolbarButton extends IconButton {
        CpuOrdersToolbarButton(Button.OnPress onPress) {
            super(onPress);
        }

        @Override
        protected Icon getIcon() {
            return Icon.S_PROCESSOR;
        }

        @Override
        public List<Component> getTooltipMessage() {
            return List.of(Component.translatable(
                    "gui.dysoncubeproject.ae2.cpu_orders.manage"));
        }
    }

    static final class OrdersToolbarButton extends IconButton {
        OrdersToolbarButton(Button.OnPress onPress) {
            super(onPress);
        }

        @Override
        protected Icon getIcon() {
            return Icon.VIEW_MODE_CRAFTING;
        }

        @Override
        public List<Component> getTooltipMessage() {
            return List.of(Component.translatable("gui.dysoncubeproject.ae2.batchplan.manage_orders"));
        }
    }

    static final class BatchToolbarButton extends IconButton {
        private final Supplier<Component> tooltip;

        BatchToolbarButton(Button.OnPress onPress, Supplier<Component> tooltip) {
            super(onPress);
            this.tooltip = tooltip;
        }

        @Override
        protected Icon getIcon() {
            return null;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            var font = Minecraft.getInstance().font;
            Component symbol = DysonAlephSymbol.symbol();
            int x = getX() + (getWidth() - font.width(symbol)) / 2;
            int y = getY() + (getHeight() - font.lineHeight) / 2;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 4);
            graphics.drawString(font, symbol, x, y, 0xFFFFFFFF, false);
            graphics.pose().popPose();
        }

        @Override
        public List<Component> getTooltipMessage() {
            return List.of(tooltip.get());
        }
    }

    @Override
    protected void handleGridInventoryEntryMouseClick(GridInventoryEntry entry,
                                                       int mouseButton, ClickType clickType) {
        boolean plainItem = entry != null && entry.getWhat() instanceof AEItemKey item
                && com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchItemIdentity.isSupportedOutput(item);
        if (DysonBatchRequestRouting.shouldOpenSelectedOutput(dcpAddon$selectingBatchOutput, plainItem)) {
            dcpAddon$selectingBatchOutput = false;
            switchToScreen(new BatchRequestScreen(this, entry));
            return;
        }
        if (entry != null && DysonBatchRequestRouting.shouldOpen(plainItem, entry.isCraftable(),
                getMenu().getCarried().isEmpty(), isViewOnlyCraftable(), entry.getStoredAmount(),
                mouseButton, clickType, InputConstants.isKeyDown(
                        minecraft.getWindow().getWindow(), 32))) {
            switchToScreen(new BatchRequestScreen(this, entry));
            return;
        }
        super.handleGridInventoryEntryMouseClick(entry, mouseButton, clickType);
    }

    @Override
    public void renderSlot(GuiGraphics graphics, Slot slot) {
        if (!(slot instanceof RepoSlot repoSlot)) {
            super.renderSlot(graphics, slot);
            return;
        }

        GridInventoryEntry entry = repoSlot.getEntry();
        if (!getMenu().getLinkStatus().connected() || entry == null) {
            return;
        }

        try {
            AEKeyRendering.drawInGui(minecraft, graphics, slot.x, slot.y, entry.getWhat());
        } catch (Exception exception) {
            AELog.warn("[Dyson AE Terminal] Prevented crash while drawing slot: " + exception);
        }

        long storedAmount = entry.getStoredAmount();
        boolean craftable = entry.isCraftable();
        boolean largeFont = config.isUseLargeFonts();
        if (craftable && (isViewOnlyCraftable() || storedAmount <= 0)) {
            StackSizeRenderer.renderSizeLabel(graphics, font, slot.x, slot.y, "+");
            return;
        }

        AmountFormat format = largeFont ? AmountFormat.SLOT_LARGE_FONT : AmountFormat.SLOT;
        AE2ExactAmountClientCache.ExactAmount exact =
                AE2ExactAmountClientCache.get(getMenu().containerId, entry.getWhat());
        if (exact != null) {
            renderExactSizeLabel(graphics, slot.x, slot.y, exact.compact(), largeFont);
        } else if (AE2ExactAmountDisplay.isAe2AmountSaturated(storedAmount)) {
            renderExactSizeLabel(graphics, slot.x, slot.y,
                    AE2ExactAmountDisplay.AE2_SATURATED_AMOUNT_LABEL, largeFont);
        } else {
            String amount = entry.getWhat().formatAmount(storedAmount, format);
            StackSizeRenderer.renderSizeLabel(graphics, font, slot.x, slot.y, amount, largeFont);
        }
        if (craftable) {
            StackSizeRenderer.renderSizeLabel(graphics, font, slot.x - 11, slot.y - 11, "+", false);
        }
    }

    @Override
    protected void renderGridInventoryEntryTooltip(GuiGraphics graphics,
                                                    GridInventoryEntry entry,
                                                    int mouseX,
                                                    int mouseY) {
        List<Component> tooltip = new ArrayList<>(AEKeyRendering.getTooltip(entry.getWhat()));
        AE2ExactAmountClientCache.ExactAmount exact = AE2ExactAmountClientCache.get(
                getMenu().containerId, entry.getWhat());
        if (exact == null && AE2ExactAmountDisplay.isAe2AmountSaturated(entry.getStoredAmount())) {
            tooltip.add(Component.translatable("gui.dysoncubeproject.ae2.stored_amount_saturated",
                    AE2ExactAmountDisplay.AE2_SATURATED_AMOUNT_LOWER_BOUND));
        } else if (exact == null
                && Tooltips.shouldShowAmountTooltip(entry.getWhat(), entry.getStoredAmount())) {
            tooltip.add(Tooltips.getAmountTooltip(
                    ButtonToolTips.StoredAmount, entry.getWhat(), entry.getStoredAmount()));
        }

        long requestableAmount = entry.getRequestableAmount();
        if (requestableAmount > 0) {
            if (AE2ExactAmountDisplay.isAe2AmountSaturated(requestableAmount)) {
                tooltip.add(Component.translatable("gui.dysoncubeproject.ae2.requestable_amount_saturated",
                        AE2ExactAmountDisplay.AE2_SATURATED_AMOUNT_LOWER_BOUND));
            } else {
                tooltip.add(ButtonToolTips.RequestableAmount.text(
                        entry.getWhat().formatAmount(requestableAmount, AmountFormat.FULL)));
            }
        }
        if (entry.isCraftable() && !isViewOnlyCraftable() && entry.getStoredAmount() > 0) {
            tooltip.add(ButtonToolTips.Craftable.text().copy().withStyle(ChatFormatting.DARK_GRAY));
        }
        if (Minecraft.getInstance().options.advancedItemTooltips) {
            tooltip.add(ButtonToolTips.Serial.text(entry.getSerial()).withStyle(ChatFormatting.DARK_GRAY));
        }

        appendExactAmount(tooltip, exact);
        tooltip = AE2ExactAmountTooltip.wrapLines(tooltip, font, graphics.guiWidth());
        if (entry.getWhat() instanceof AEItemKey itemKey) {
            ItemStack stack = itemKey.getReadOnlyStack();
            graphics.renderTooltip(font, tooltip, stack.getTooltipImage(), stack, mouseX, mouseY);
        } else {
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    @Override
    public void removed() {
        AE2ExactAmountClientCache.clear(getMenu().containerId);
        super.removed();
    }

    private static void appendExactAmount(List<Component> tooltip,
                                          AE2ExactAmountClientCache.ExactAmount amount) {
        AE2ExactAmountTooltip.appendExactAmount(tooltip, amount);
    }

    private void renderExactSizeLabel(GuiGraphics graphics, int slotX, int slotY,
                                      String text, boolean largeFont) {
        AE2ExactAmountOverlay.render(graphics, font, slotX, slotY, text, largeFont);
    }
}

