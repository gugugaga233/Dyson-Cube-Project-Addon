package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternProviderMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

final class DysonPatternProviderScreen extends AbstractContainerScreen<DysonPatternProviderMenu> {
    private static final ResourceLocation CHEST = new ResourceLocation("textures/gui/container/generic_54.png");
    private EditBox query;
    private EditBox pageNumber;
    private Button previous;
    private Button next;
    private int seenRevision = -1;

    DysonPatternProviderScreen(DysonPatternProviderMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 188;
        inventoryLabelY = 94;
    }

    @Override
    protected void init() {
        super.init();
        var search = Component.translatable("gui.dysoncubeproject.workbench.search");
        String oldQuery = query == null ? "" : query.getValue();
        query = addRenderableWidget(new EditBox(font, leftPos + 8, topPos + 19, 138, 15, search));
        query.setHint(search);
        query.setMaxLength(64);
        query.setValue(oldQuery);
        button("⌕", 148, 18, 20, () -> menu.sendSearch(query.getValue()));
        previous = button("<", 91, 5, 18, () -> navigate(-1));
        next = button(">", 150, 5, 18, () -> navigate(1));
        pageNumber = addRenderableWidget(new EditBox(font, leftPos + 112, topPos + 6, 35, 13,
                Component.translatable("gui.dysoncubeproject.workbench.next")));
        pageNumber.setMaxLength(4);
        pageNumber.setFilter(value -> value.matches("[0-9]*"));
        pageNumber.setValue(Integer.toString(menu.page + 1));
    }

    private Button button(String label, int horizontal, int vertical, int width, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), ignored -> action.run())
                .bounds(leftPos + horizontal, topPos + vertical, width, 14).build());
    }

    private void navigate(int delta) {
        menu.sendPage(Math.max(0, Math.min(menu.pages - 1, menu.page + delta * (hasShiftDown() ? 100 : 1))));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (seenRevision != menu.revision) {
            seenRevision = menu.revision;
            pageNumber.setValue(Integer.toString(menu.page + 1));
        }
        previous.active = menu.page > 0;
        next.active = menu.page + 1 < menu.pages;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == 257 || key == 335) {
            if (query.isFocused()) {
                menu.sendSearch(query.getValue());
                return true;
            }
            if (pageNumber.isFocused() && !pageNumber.getValue().isEmpty()) {
                menu.sendPage(Integer.parseInt(pageNumber.getValue()) - 1);
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), 79), 8, 8, 0x404040, false);
        graphics.drawString(font, playerInventoryTitle, 8, inventoryLabelY, 0x404040, false);
        graphics.drawString(font, (menu.filtered ? "" : DysonPatternProviderMenu.CAPACITY + "  ·  ")
                + (menu.page + 1) + "/" + menu.pages, 90, inventoryLabelY, 0x404040, false);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(CHEST, leftPos, topPos, 0, 0, imageWidth, 17);
        graphics.fill(leftPos, topPos + 17, leftPos + imageWidth, topPos + 37, 0xFFC6C6C6);
        graphics.blit(CHEST, leftPos, topPos + 37, 0, 17, imageWidth, 55);
        graphics.blit(CHEST, leftPos, topPos + 92, 0, 126, imageWidth, 96);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
