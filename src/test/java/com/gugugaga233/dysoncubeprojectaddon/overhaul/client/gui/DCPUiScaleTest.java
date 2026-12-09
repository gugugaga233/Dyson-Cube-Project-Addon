package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DCPUiScaleTest {
    @Test
    void keepsMiningPanelsInsideCompactAndStandardViewports() {
        int[][] viewports = {
                {1920, 1080}, {1280, 720}, {640, 360}, {400, 250}, {240, 160}
        };
        int[][] panels = {{470, 401}, {550, 306}, {460, 320}, {560, 368}, {560, 280},
                {OreProcessingHubUiLayout.MAIN_WIDTH, OreProcessingHubUiLayout.MAIN_HEIGHT}};

        for (int[] viewport : viewports) {
            for (int[] panel : panels) {
                float scale = DCPUiScale.fitScale(
                        viewport[0], viewport[1], panel[0], panel[1], 12);
                assertTrue(scale > 0.0F && scale <= 1.0F);
                assertTrue(Math.round(panel[0] * scale) <= Math.max(1, viewport[0] - 12));
                assertTrue(Math.round(panel[1] * scale) <= Math.max(1, viewport[1] - 12));
            }
        }
    }

    @Test
    void doesNotUpscalePanelsBeyondTheirDesignSize() {
        assertTrue(DCPUiScale.fitScale(3840, 2160, 470, 401, 12) == 1.0F);
    }
}
