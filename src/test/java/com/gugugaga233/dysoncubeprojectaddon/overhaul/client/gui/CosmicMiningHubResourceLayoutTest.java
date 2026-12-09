package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CosmicMiningHubResourceLayoutTest {
    @Test
    void scrollbarThumbTracksTheFirstAndLastVisibleRows() {
        int trackY = 30;
        int trackHeight = 108;
        int visibleRows = 6;
        int totalRows = 24;
        int maximumScrollRow = CosmicMiningHubResourceLayout.maxScrollRow(totalRows, visibleRows);
        int thumbHeight = CosmicMiningHubResourceLayout.thumbHeight(
                trackHeight, totalRows, visibleRows);

        assertEquals(27, thumbHeight);
        assertEquals(trackY, CosmicMiningHubResourceLayout.thumbY(
                trackY, trackHeight, thumbHeight, 0, maximumScrollRow));
        assertEquals(trackY + trackHeight - thumbHeight, CosmicMiningHubResourceLayout.thumbY(
                trackY, trackHeight, thumbHeight, maximumScrollRow, maximumScrollRow));
    }

    @Test
    void draggingTheScrollbarMapsToClampedResourceRows() {
        int trackY = 30;
        int trackHeight = 108;
        int thumbHeight = 27;
        int maximumScrollRow = 18;

        assertEquals(0, CosmicMiningHubResourceLayout.scrollRowAt(
                trackY + 13, trackY, trackHeight, thumbHeight, 13, maximumScrollRow));
        assertEquals(maximumScrollRow, CosmicMiningHubResourceLayout.scrollRowAt(
                trackY + trackHeight + 20, trackY, trackHeight, thumbHeight, 13, maximumScrollRow));
        assertEquals(0, CosmicMiningHubResourceLayout.scrollRowAt(
                trackY, trackY, trackHeight, thumbHeight, 13, maximumScrollRow));
    }
}
