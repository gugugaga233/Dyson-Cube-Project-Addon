package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.client.Point;
import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;
import appeng.client.gui.widgets.VerticalButtonBar;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class DysonAETerminalToolbarLayoutTest {
    @Test
    void orderManagementButtonWorksWithoutSelectingAnOutput() {
        boolean[] opened = {false};
        var button = new DysonAETerminalScreen.OrdersToolbarButton(ignored -> opened[0] = true);

        assertEquals(16, button.getWidth());
        assertEquals(16, button.getHeight());
        assertEquals(Icon.VIEW_MODE_CRAFTING, button.getIcon());
        assertEquals("gui.dysoncubeproject.ae2.batchplan.manage_orders",
                assertInstanceOf(TranslatableContents.class, button.getTooltipMessage().getFirst().getContents()).getKey());
        button.onPress();
        assertTrue(opened[0]);
    }

    @Test
    void batchButtonUsesNativeToolbarDimensionsAndMatchesItsTooltipArea() {
        boolean[] selectingOutput = {false};
        var button = new DysonAETerminalScreen.BatchToolbarButton(
                ignored -> selectingOutput[0] = !selectingOutput[0],
                () -> Component.translatable(selectingOutput[0]
                        ? "gui.dysoncubeproject.ae2.batch.select_output_active"
                        : "gui.dysoncubeproject.ae2.batch.select_output"));

        assertEquals(16, button.getWidth());
        assertEquals(16, button.getHeight());
        assertEquals(button.getX(), button.getTooltipArea().getX());
        assertEquals(button.getY(), button.getTooltipArea().getY());
        assertEquals(16, button.getTooltipArea().getWidth());
        assertEquals(16, button.getTooltipArea().getHeight());
        assertEquals("gui.dysoncubeproject.ae2.batch.select_output",
                assertInstanceOf(TranslatableContents.class, button.getTooltipMessage().getFirst().getContents())
                        .getKey());

        button.onPress();

        assertTrue(selectingOutput[0]);
        assertEquals("gui.dysoncubeproject.ae2.batch.select_output_active",
                assertInstanceOf(TranslatableContents.class, button.getTooltipMessage().getFirst().getContents())
                        .getKey());
    }

    @Test
    void toolbarPopulatesEachButtonOnceWithNativeAlignmentAndNoWidenedBackground() {
        var toolbar = new VerticalButtonBar();
        for (int index = 0; index < 7; index++) {
            toolbar.add(new IconButton(ignored -> {}) {
                @Override
                protected appeng.client.gui.Icon getIcon() {
                    return null;
                }
            });
        }
        var batchButton = new DysonAETerminalScreen.BatchToolbarButton(ignored -> {}, Component::empty);
        toolbar.add(batchButton);
        var ordersButton = new DysonAETerminalScreen.OrdersToolbarButton(ignored -> {});
        toolbar.add(ordersButton);
        toolbar.setPosition(new Point(3, 1));

        List<net.minecraft.client.gui.components.AbstractWidget> populated = new ArrayList<>();
        toolbar.populateScreen(populated::add, new Rect2i(100, 50, 220, 180), null);
        toolbar.updateBeforeRender();

        assertEquals(9, populated.size());
        assertEquals(85, batchButton.getX());
        assertEquals(207, batchButton.getY());
        assertEquals(-17, toolbar.getBounds().getX());
        assertEquals(1, toolbar.getBounds().getY());
        assertEquals(20, toolbar.getBounds().getWidth());
        assertEquals(85, ordersButton.getX());
        assertEquals(229, ordersButton.getY());
        assertEquals(200, toolbar.getBounds().getHeight());
        for (int index = 0; index < populated.size(); index++) {
            var button = (IconButton) populated.get(index);
            assertEquals(85, button.getX());
            assertEquals(53 + index * 22, button.getY());
            assertEquals(16, button.getWidth());
            assertEquals(16, button.getHeight());
        }

        List<net.minecraft.client.gui.components.AbstractWidget> resized = new ArrayList<>();
        toolbar.populateScreen(resized::add, new Rect2i(200, 100, 180, 160), null);
        toolbar.updateBeforeRender();

        assertEquals(9, resized.size());
        assertEquals(185, batchButton.getX());
        assertEquals(257, batchButton.getY());
        assertEquals(185, ordersButton.getX());
        assertEquals(279, ordersButton.getY());
        assertEquals(20, toolbar.getBounds().getWidth());
    }

    @Test
    void dedicatedTerminalStyleIncludesNativeTerminalAndKeepsOnlyItsToolbarAtAePosition() throws Exception {
        try (var stream = getClass().getResourceAsStream(
                "/assets/ae2" + DysonAETerminalScreen.STYLE_PATH)) {
            assertTrue(stream != null);
            var style = com.google.gson.JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();

            assertEquals("terminal.json", style.getAsJsonArray("includes").get(0).getAsString());
            assertEquals(3, style.getAsJsonObject("widgets")
                    .getAsJsonObject("verticalToolbar").get("left").getAsInt());
            assertEquals(1, style.getAsJsonObject("widgets")
                    .getAsJsonObject("verticalToolbar").get("top").getAsInt());
        }
    }
}
