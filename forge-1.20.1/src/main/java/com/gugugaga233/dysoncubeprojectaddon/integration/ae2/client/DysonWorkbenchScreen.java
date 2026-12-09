package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.client.gui.AESubScreen;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchItemIdentity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchMenuData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class DysonWorkbenchScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    private static final int TEXT = 0x303030;
    private static final int ROW_TOP = 76;
    private static final int ROW_HEIGHT = 22;
    private final List<Button> rowButtons = new ArrayList<>();
    private final String initialAction;
    private DysonBatchMenuData data;
    private EditBox query;
    private Button previous;
    private Button next;
    private Button cancel;
    private Button resume;
    private int selectedOrder = -1;
    private int ticks;
    private int waitingAt = -1;
    private boolean requested;

    DysonWorkbenchScreen(DysonAETerminalScreen parent, String initialAction) {
        super(parent, "/screens/dysoncubeproject_workbench.json");
        this.initialAction = initialAction;
    }

    @Override
    protected void init() {
        super.init();
        int left = getGuiLeft();
        int top = getGuiTop();
        String previousQuery = query == null ? "" : query.getValue();
        if (initialAction.startsWith("catalog|")) {
            query = new EditBox(font, left + 10, top + 22, 210, 18, text("search"));
            query.setMaxLength(64);
            query.setValue(previousQuery);
            addRenderableWidget(query);
            button(226, 22, 84, "search", () -> catalog(0));
            setInitialFocus(query);
        }
        rowButtons.clear();
        for (int index = 0; index < 5; index++) {
            int row = index;
            rowButtons.add(button(248, ROW_TOP + index * ROW_HEIGHT, 62, "select", () -> choose(row)));
        }
        previous = button(10, 190, 26, "previous", () -> changePage(-1));
        next = button(70, 190, 26, "next", () -> changePage(1));
        button(104, 190, 80, "orders", () -> send("orders|0"));
        resume = button(190, 190, 57, "resume", () -> send("resume|" + data.snapshot() + "|" + selectedOrder));
        cancel = button(253, 190, 57, "cancel", () -> send("cancel|" + data.snapshot() + "|" + selectedOrder));
        button(10, 212, 86, "back", this::returnToParent);
        updateControls();
    }

    private Button button(int x, int y, int width, String name, Runnable action) {
        return addRenderableWidget(Button.builder(text(name), ignored -> action.run())
                .bounds(getGuiLeft() + x, getGuiTop() + y, width, 18).build());
    }

    private void catalog(int page) {
        send("catalog|" + page + "|" + query.getValue().strip());
    }

    private void send(String action) {
        if (waitingAt >= 0) return;
        waitingAt = ticks;
        getMenu().sendWorkbenchAction(action);
        updateControls();
    }

    private void choose(int row) {
        if (data == null || row >= data.rows().size()) return;
        if (data.view().equals("catalog")) {
            var target = data.rows().get(row).item();
            var output = BatchItemIdentity.resolve(ResourceLocation.tryParse(target));
            if (output != null) {
                switchToScreen(new DysonBatchRequestScreen(getParent(), output, target));
            }
        } else if (data.view().equals("orders")) {
            selectedOrder = row;
            updateControls();
        }
    }

    private void changePage(int delta) {
        int page = data.page() + delta;
        switch (data.view()) {
            case "catalog" -> catalog(page);
            case "orders" -> send("orders|" + page);
        }
    }

    @Override
    public void containerTick() {
        super.containerTick();
        ticks++;
        if (!requested) {
            requested = true;
            data = getMenu().getWorkbenchData();
            send(initialAction);
        }
        var reply = getMenu().getWorkbenchData();
        if (reply != null && (data == null || !reply.snapshot().equals(data.snapshot()))) {
            data = reply;
            waitingAt = -1;
            selectedOrder = -1;
            updateControls();
        } else if (waitingAt >= 0 && ticks - waitingAt > 100) {
            waitingAt = -1;
            updateControls();
        }
    }

    private void updateControls() {
        if (cancel == null) return;
        String view = data == null ? "" : data.view();
        boolean idle = waitingAt < 0;
        boolean showOrders = view.equals("orders");
        cancel.visible = showOrders && selectedOrder >= 0;
        cancel.active = idle;
        resume.visible = cancel.visible;
        resume.active = idle;
        previous.active = idle && data != null && data.page() > 0;
        next.active = idle && data != null && data.page() + 1 < data.pages();
        for (int index = 0; index < rowButtons.size(); index++) {
            var button = rowButtons.get(index);
            button.visible = data != null && index < data.rows().size() && (view.equals("catalog") || showOrders);
            button.active = idle;
            button.setMessage(text(showOrders && selectedOrder == index ? "selected" : "select"));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = getGuiLeft();
        int top = getGuiTop();
        graphics.drawString(font, text(initialAction.startsWith("catalog|") ? "catalog" : "orders"),
                left + 10, top + 8, TEXT, false);
        if (data == null) return;
        String view = data.view();
        if (data.pages() > 1) {
            graphics.drawCenteredString(font, (data.page() + 1) + "/" + data.pages(), left + 53, top + 195, TEXT);
        }
        var status = text(waitingAt >= 0 ? "calculating" : data.status());
        graphics.drawString(font, font.plainSubstrByWidth(status.getString(), 204), left + 100, top + 217, TEXT, false);
        for (int index = 0; index < data.rows().size(); index++) {
            var row = data.rows().get(index);
            int y = top + ROW_TOP + index * ROW_HEIGHT;
            var key = BatchItemIdentity.resolve(ResourceLocation.tryParse(row.item()));
            if (key != null) {
                AEKeyRendering.drawInGui(minecraft, graphics, left + 10, y, key);
                int width = view.equals("catalog") || view.equals("orders") ? 208 : 275;
                graphics.drawString(font, font.plainSubstrByWidth(key.getDisplayName().getString(), width),
                        left + 31, y + (row.text().isEmpty() ? 5 : 1), TEXT, false);
                if (!row.text().isEmpty() && mouseX >= left + 10 && mouseX < left + 239
                        && mouseY >= y && mouseY < y + ROW_HEIGHT) {
                    graphics.renderComponentTooltip(font, List.of(key.getDisplayName(), Component.literal(row.text())),
                            mouseX, mouseY);
                }
            }
            if (!row.text().isEmpty()) {
                graphics.drawString(font, font.plainSubstrByWidth(row.text(), 208), left + 31, y + 11, TEXT, false);
            }
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == 257 && query != null && query.isFocused()) {
            catalog(0);
            return true;
        }
        if (key == 257 && selectedOrder >= 0 && data != null && data.view().equals("orders")) {
            send("resume|" + data.snapshot() + "|" + selectedOrder);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    static Component text(String name) {
        return Component.translatable("gui.dysoncubeproject.workbench." + name);
    }
}
