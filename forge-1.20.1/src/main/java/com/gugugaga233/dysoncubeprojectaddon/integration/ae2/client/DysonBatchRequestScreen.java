package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.style.BackgroundGenerator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchItemIdentity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAlephSymbol;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchMenuData;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class DysonBatchRequestScreen extends AESubScreen<DysonAETerminalMenu, DysonAETerminalScreen> {
    private static final int TEXT = 0x303030;
    private static final int MATERIAL_TOP = 94;
    private static final int SLOT = 18;
    private final AEItemKey output;
    private final String target;
    private EditBox amount;
    private Button submit;
    private Button refresh;
    private Button previous;
    private Button next;
    private Button orders;
    private DysonBatchMenuData data;
    private List<AEItemKey> materialKeys = List.of();
    private String seenSnapshot;
    private String problem;
    private int ticks;
    private int sentAt = -1;
    private int autoPreviewAt = -1;
    private int materialIndex;
    private int detailScroll;
    private boolean opened;
    private boolean selected;
    private boolean submitted;
    private boolean validAmount;

    DysonBatchRequestScreen(DysonAETerminalScreen parent, AEItemKey output, String target) {
        super(parent, "/screens/dysoncubeproject_batch_request.json");
        this.output = output;
        this.target = target;
    }

    @Override
    protected void init() {
        imageWidth = Math.min(320, Math.max(176, width - 12));
        imageHeight = Math.min(272, Math.max(196, height - 12));
        super.init();
        String prior = amount == null ? "1" : amount.getValue();
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        int innerWidth = imageWidth - 24;
        amount = addRenderableWidget(new EditBox(font, left + 3, top + 63, innerWidth - 84, 12, text("amount")));
        amount.setBordered(false);
        amount.setMaxLength(BatchQuantityInput.MAX_LENGTH);
        amount.setValue(prior);
        amount.setTooltip(Tooltip.create(Component.literal("64 / 1e100 / 1e(1e11)")));
        amount.setResponder(value -> {
            validAmount = isValid(value);
            submitted = false;
            problem = null;
            autoPreviewAt = ticks + 10;
            updateControls();
        });
        validAmount = isValid(prior);
        refresh = button(innerWidth - 72, 57, 72, 20, "preview", this::refreshPlan);
        previous = button(innerWidth - 58, 79, 16, 13, "previous", () -> page(-1));
        next = button(innerWidth - 16, 79, 16, 13, "next", () -> page(1));
        orders = button(0, imageHeight - 47, innerWidth, 18, "orders",
                () -> switchToScreen(new DysonWorkbenchScreen(getParent(), "orders|0")));
        int half = (innerWidth - 6) / 2;
        submit = button(0, imageHeight - 26, half, 18, "submit", this::confirm);
        button(half + 6, imageHeight - 26, innerWidth - half - 6, 18, "back", this::returnToParent);
        setInitialFocus(amount);
        updateControls();
    }

    private Button button(int x, int y, int width, int height, String label, Runnable action) {
        return addRenderableWidget(Button.builder(text(label), button -> action.run())
                .bounds(getGuiLeft() + 12 + x, getGuiTop() + y, width, height).build());
    }

    private static boolean isValid(String value) {
        try {
            BatchQuantityInput.parse(value.strip());
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private void send(String action) {
        sentAt = ticks;
        problem = null;
        getMenu().sendWorkbenchAction(action);
        updateControls();
    }

    private void refreshPlan() {
        if (!validAmount || sentAt >= 0) return;
        if (!selected) {
            send("target|" + target);
            return;
        }
        submitted = false;
        autoPreviewAt = -1;
        send("preview|" + amount.getValue().strip());
    }

    private void page(int delta) {
        if (!matchesCurrentInput() || sentAt >= 0) return;
        int page = data.page() + delta;
        if (page >= 0 && page < data.pages()) send("materials|" + data.snapshot() + "|" + page);
    }

    private void confirm() {
        if (!submit.active) return;
        submitted = true;
        send("submit|" + data.snapshot());
    }

    private boolean matchesCurrentInput() {
        return data != null && data.request() != null && target.equals(data.request().output())
                && amount.getValue().strip().equals(data.request().amount());
    }

    @Override
    public void containerTick() {
        super.containerTick();
        ticks++;
        var reply = getMenu().getWorkbenchData();
        if (!opened) {
            opened = true;
            seenSnapshot = reply == null ? null : reply.snapshot();
            send("target|" + target);
        } else if (reply != null && !reply.snapshot().equals(seenSnapshot)) {
            seenSnapshot = reply.snapshot();
            sentAt = -1;
            data = reply;
            materialIndex = 0;
            detailScroll = 0;
            materialKeys = reply.request() == null ? List.of() : reply.rows().stream().map(row ->
                    BatchItemIdentity.resolve(ResourceLocation.tryParse(row.item()))).toList();
            if (!selected && reply.view().equals("selection") && !reply.rows().isEmpty()
                    && target.equals(reply.rows().get(0).item())) {
                selected = true;
                autoPreviewAt = ticks + 10;
            }
        } else if (sentAt >= 0 && ticks - sentAt >= 100) {
            sentAt = -1;
            problem = "network";
            data = null;
            autoPreviewAt = -1;
        }
        if (selected && validAmount && !submitted && sentAt < 0 && autoPreviewAt >= 0 && ticks >= autoPreviewAt) {
            refreshPlan();
        }
        updateControls();
    }

    private void updateControls() {
        if (submit == null) return;
        boolean idle = sentAt < 0;
        boolean preview = matchesCurrentInput();
        amount.setEditable(idle || !submitted);
        amount.setTextColor(validAmount ? TEXT : 0xA02020);
        refresh.active = idle && validAmount;
        submit.active = idle && !submitted && validAmount && preview && data.ready();
        previous.active = idle && preview && data.page() > 0;
        next.active = idle && preview && data.page() + 1 < data.pages();
        orders.active = idle;
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == 257 || key == 335) && submit.active) {
            confirm();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void drawBG(GuiGraphics graphics, int left, int top, int mouseX, int mouseY, float partialTick) {
        BackgroundGenerator.draw(imageWidth, imageHeight, graphics, left, top);
        inset(graphics, left + 12, top + 24, imageWidth - 24, 20);
        inset(graphics, left + 12, top + 57, imageWidth - 106, 20);
        inset(graphics, left + 12, top + MATERIAL_TOP + 23, imageWidth - 24, imageHeight - 179);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = getGuiLeft() + 12;
        int top = getGuiTop();
        int innerWidth = imageWidth - 24;
        graphics.drawString(font, text("title"), left, top + 8, TEXT, false);
        graphics.drawString(font, DysonAlephSymbol.create(), left + innerWidth - 16, top + 8, TEXT, false);
        AEKeyRendering.drawInGui(minecraft, graphics, left + 2, top + 26, output);
        drawClipped(graphics, output.toStack().getHoverName(), left + 24, top + 30, innerWidth - 27);
        graphics.drawString(font, text("amount"), left, top + 47, TEXT, false);
        graphics.drawString(font, text("material_plan"), left, top + 81, TEXT, false);
        boolean preview = matchesCurrentInput();
        if (preview) graphics.drawCenteredString(font, (data.page() + 1) + "/" + data.pages(),
                left + innerWidth - 29, top + 81, TEXT);
        List<Component> tooltip = List.of();
        if (mouseX >= left && mouseX < left + innerWidth && mouseY >= top + 24 && mouseY < top + 44) {
            tooltip = AEKeyRendering.getTooltip(output);
        }
        for (int index = 0; index < innerWidth / SLOT; index++) {
            int x = left + index * SLOT;
            int y = top + MATERIAL_TOP;
            inset(graphics, x, y, SLOT, SLOT);
            if (!preview || index >= materialKeys.size()) continue;
            var material = data.rows().get(index).material();
            var key = materialKeys.get(index);
            if (key != null) AEKeyRendering.drawInGui(minecraft, graphics, x + 1, y + 1, key);
            if (material != null) {
                graphics.fill(x + 13, y + 13, x + 17, y + 17, material.shortage() ? 0xFFB72F2F : 0xFF477C43);
            }
            if (mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT) {
                if (materialIndex != index) {
                    materialIndex = index;
                    detailScroll = 0;
                }
                tooltip = materialLines(key, material);
            }
        }
        if (preview && materialIndex < materialKeys.size()) {
            var lines = materialLines(materialKeys.get(materialIndex), data.rows().get(materialIndex).material());
            int detailTop = top + MATERIAL_TOP + 25;
            int detailBottom = top + imageHeight - 62;
            int y = detailTop;
            for (int index = detailScroll; index < lines.size(); index++) {
                if (y + font.lineHeight > detailBottom) break;
                drawClipped(graphics, lines.get(index), left + 3, y, innerWidth - 6);
                y += font.lineHeight + 1;
            }
            if (mouseX >= left && mouseX < left + innerWidth && mouseY >= detailTop && mouseY < detailBottom) {
                tooltip = lines;
            }
        }
        var status = !validAmount ? "invalid" : sentAt >= 0 || autoPreviewAt >= 0 ? "calculating"
                : problem != null ? problem : data == null ? "calculating" : data.status();
        drawClipped(graphics, text(status), left, top + imageHeight - 59, innerWidth);
        if (!tooltip.isEmpty()) graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        double localY = mouseY - getGuiTop();
        if (delta != 0 && matchesCurrentInput() && materialIndex < materialKeys.size()
                && mouseX >= getGuiLeft() + 12 && mouseX < getGuiLeft() + imageWidth - 12
                && localY >= MATERIAL_TOP + 23 && localY < imageHeight - 62) {
            var material = data.rows().get(materialIndex).material();
            int lines = materialLines(materialKeys.get(materialIndex), material).size();
            int visible = Math.max(1, (imageHeight - 62 - MATERIAL_TOP - 25 + 1) / (font.lineHeight + 1));
            detailScroll = Math.max(0, Math.min(lines - visible, detailScroll + (delta < 0 ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private static List<Component> materialLines(AEItemKey key, DysonBatchMenuData.Material material) {
        if (key == null || material == null) return List.of();
        return List.of(key.toStack().getHoverName(), metric("needed", material.needed()),
                metric("available", material.available()), metric("missing", material.missing()),
                metric("craftable", material.craftable()));
    }

    private static Component metric(String kind, String amount) {
        return Component.translatable("gui.dysoncubeproject.workbench.material_" + kind, amount);
    }

    private void drawClipped(GuiGraphics graphics, Component text, int x, int y, int width) {
        graphics.enableScissor(x, y, x + width, y + font.lineHeight);
        graphics.drawString(font, text, x, y, TEXT, false);
        graphics.disableScissor();
    }

    private static void inset(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xFFFFFFFF);
        graphics.fill(x, y, x + width - 1, y + height - 1, 0xFF555555);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFFE7E7E7);
    }

    private static Component text(String key) {
        return DysonWorkbenchScreen.text(key);
    }
}
