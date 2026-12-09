package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TooltipPlacementTest {
    @Test
    void placesTooltipOutsideResourcePreviewAndInsideViewport() {
        TooltipPlacement.Bounds panel = new TooltipPlacement.Bounds(120, 54, 310, 170);
        TooltipPlacement.Position position = TooltipPlacement.find(800, 600, panel, 120, 48);

        assertNotNull(position);
        assertTrue(position.x() >= 4 && position.y() >= 4);
        assertTrue(position.x() + 120 <= 796);
        assertTrue(position.y() + 48 <= 596);
        assertTrue(position.x() + 120 <= panel.left()
                || position.x() >= panel.right()
                || position.y() + 48 <= panel.top()
                || position.y() >= panel.bottom());
    }

    @Test
    void hidesTooltipWhenNoNonOverlappingViewportAreaExists() {
        TooltipPlacement.Bounds panel = new TooltipPlacement.Bounds(4, 4, 232, 152);

        assertNull(TooltipPlacement.find(240, 160, panel, 100, 40));
    }

    @Test
    void resourcePreviewTooltipDoesNotCoverThePanelWhenSpaceIsAvailable() {
        TooltipPlacement.Bounds panel = new TooltipPlacement.Bounds(120, 54, 310, 170);
        TooltipPlacement.Position position = TooltipPlacement.find(800, 600, panel, 120, 48);

        assertNotNull(position);
        assertTrue(position.x() >= panel.right() || position.x() + 120 <= panel.left()
                || position.y() >= panel.bottom() || position.y() + 48 <= panel.top());
    }

    @Test
    void oreProcessingTooltipStaysOutsideTheUiPanel() {
        TooltipPlacement.Bounds panel = new TooltipPlacement.Bounds(165, 82,
                OreProcessingHubUiLayout.MAIN_WIDTH, OreProcessingHubUiLayout.MAIN_HEIGHT);
        TooltipPlacement.Position position = TooltipPlacement.find(800, 600, panel, 120, 48);

        assertNotNull(position);
        assertTrue(position.x() + 120 <= panel.left() || position.x() >= panel.right()
                || position.y() + 48 <= panel.top() || position.y() >= panel.bottom());
    }
}
