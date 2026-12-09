package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.client.Point;
import appeng.client.gui.Icon;
import appeng.client.gui.widgets.VerticalButtonBar;
import com.google.gson.JsonParser;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CpuOrderPage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CpuOrdersLayoutTest {
    @ParameterizedTest
    @CsvSource({"320,240,9", "427,240,9", "640,360,9", "854,480,9", "1920,1080,9",
            "320,240,12", "320,240,14", "320,240,18", "640,360,18"})
    void sharedLayoutSeparatesFullTextRowsDetailsStatusAndActions(int width, int height, int lineHeight) {
        var layout = BatchOrdersLayout.fit(width, height, lineHeight);

        assertTrue(layout.width() <= width - 12);
        assertTrue(layout.height() <= height - 12);
        assertTrue(layout.visibleRows() >= 1 && layout.visibleRows() <= CpuOrderPage.PAGE_SIZE);
        assertTrue(layout.rowHeight() >= lineHeight * 2 + 4);
        assertTrue(layout.navigationTop() + 18 < layout.listTop());
        assertTrue(layout.listBottom() < layout.detailTop());
        assertTrue(layout.detailRows() >= 2);
        assertTrue(layout.detailTop() + 3 + layout.detailRows() * (lineHeight + 2) <= layout.detailBottom() - 2);
        assertTrue(layout.detailBottom() < layout.statusTop());
        assertTrue(layout.statusTop() + lineHeight < layout.actionsTop());
        assertTrue(layout.actionsTop() + 18 < layout.backTop());
        assertTrue(layout.backTop() + 18 < layout.height());
        assertTrue(layout.inList(12, layout.listTop()));
        assertFalse(layout.inList(12, layout.detailTop()));
        assertTrue(layout.inDetails(12, layout.detailTop()));
        assertFalse(layout.inDetails(12, layout.actionsTop()));
        assertFalse(layout.inDetails(layout.width() - 12, layout.detailTop()));
    }

    @Test
    void cpuAndIndependentOrdersUseDifferentButtonsAndOpeningNeedsNoProductSelection() {
        boolean[] opened = {false};
        var button = new DysonAETerminalScreen.CpuOrdersToolbarButton(ignored -> opened[0] = true);
        var independent = new DysonAETerminalScreen.OrdersToolbarButton(ignored -> {});

        assertEquals(Icon.S_PROCESSOR, button.getIcon());
        assertNotEquals(independent.getIcon(), button.getIcon());
        assertEquals(16, button.getWidth());
        assertEquals(16, button.getHeight());
        assertEquals("gui.dysoncubeproject.ae2.cpu_orders.manage", assertInstanceOf(TranslatableContents.class,
                button.getTooltipMessage().getFirst().getContents()).getKey());
        button.onPress();
        assertTrue(opened[0]);

        var toolbar = new VerticalButtonBar();
        toolbar.add(independent);
        toolbar.add(button);
        toolbar.setPosition(new Point(3, 1));
        List<AbstractWidget> widgets = new ArrayList<>();
        toolbar.populateScreen(widgets::add, new Rect2i(100, 50, 220, 180), null);
        toolbar.updateBeforeRender();

        assertEquals(List.of(independent, button), widgets);
        assertEquals(independent.getX(), button.getX());
        assertEquals(independent.getY() + 22, button.getY());
        assertEquals(button.getX(), button.getTooltipArea().getX());
        assertEquals(button.getY(), button.getTooltipArea().getY());
        assertEquals(20, toolbar.getBounds().getWidth());
    }

    @Test
    void completeNamesAmountsFlagsAndBothIdsAreAvailableInScrollableDetails() {
        String cpuName = "戴森合成处理器完整长名称".repeat(60) + "处理器末字";
        String itemName = "具有组件数据的完整产品长名称".repeat(60) + "产品末字";
        String amount = "1e(1e11)";
        var row = new CpuOrderPage.Row(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                cpuName, itemName, amount, true, false);
        var details = CpuOrderUiText.rowDetails(row);

        assertEquals(itemName, assertInstanceOf(Component.class,
                assertInstanceOf(TranslatableContents.class, details.get(0).getContents()).getArgs()[0]).getString());
        assertTrue(details.get(0).getString().contains(itemName));
        assertTrue(details.get(1).getString().contains(cpuName));
        assertTrue(details.get(2).getString().contains(amount));
        assertEquals("gui.dysoncubeproject.ae2.cpu_orders.state",
                assertInstanceOf(TranslatableContents.class, details.get(3).getContents()).getKey());
        var state = assertInstanceOf(Component.class,
                assertInstanceOf(TranslatableContents.class, details.get(3).getContents()).getArgs()[0]);
        assertEquals("gui.dysoncubeproject.ae2.cpu_orders.suspended",
                assertInstanceOf(TranslatableContents.class, state.getContents()).getKey());
        assertEquals("gui.dysoncubeproject.ae2.cpu_orders.not_cancellable",
                assertInstanceOf(TranslatableContents.class, details.get(4).getContents()).getKey());
        assertTrue(details.get(5).getString().contains(row.id()));
        assertTrue(details.get(6).getString().contains(row.cpu()));
        assertFalse(details.get(0).getString().contains("…"));
        assertFalse(details.get(1).getString().contains("…"));
    }

    @Test
    void dedicatedStyleAndBothTranslationsDescribeTheSeparateCpuPage() throws Exception {
        try (var stream = getClass().getResourceAsStream("/assets/ae2" + CpuOrdersScreen.STYLE_PATH)) {
            assertNotNull(stream);
            var style = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("common/common.json", style.getAsJsonArray("includes").get(0).getAsString());
            assertEquals(384, style.getAsJsonObject("generatedBackground").get("width").getAsInt());
            assertEquals(368, style.getAsJsonObject("generatedBackground").get("height").getAsInt());
        }
        for (String language : List.of("zh_cn", "en_us")) {
            try (var stream = getClass().getResourceAsStream("/assets/dysoncubeproject/lang/" + language + ".json")) {
                assertNotNull(stream);
                var translations = JsonParser.parseReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                for (String key : List.of("manage", "title", "pause", "resume", "cancel", "scope",
                        "suspended", "running", "limit", "timeout", "updated", "stale_order")) {
                    assertTrue(translations.has("gui.dysoncubeproject.ae2.cpu_orders." + key), language + "/" + key);
                }
                if (language.equals("zh_cn")) {
                    assertEquals("CPU多单管理", translations.get("gui.dysoncubeproject.ae2.cpu_orders.manage").getAsString());
                }
            }
        }
    }
}
