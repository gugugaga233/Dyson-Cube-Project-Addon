package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.*;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.CosmicMiningAE2Layout.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CosmicMiningAE2LayoutTest {
    private static final List<Bounds> REGIONS = List.of(TAB_ITEMS, TAB_PROCESSED, TAB_FLUIDS,
            SEARCH, CLEAR, LIST, LIST_TRACK, NAME, ID, ENABLED, LIMIT_LABEL, AMOUNT, HELP,
            SAVE, RESET, APPLY_ALL, TRANSFERRED, REMAINING);

    @Test
    void resourceTitleIdAndLimitInputHaveDedicatedNonOverlappingRegions() {
        for (int first = 0; first < REGIONS.size(); first++) {
            Bounds bounds = REGIONS.get(first);
            assertTrue(bounds.x() >= 0 && bounds.y() >= 0);
            assertTrue(bounds.x() + bounds.width() <= WIDTH);
            assertTrue(bounds.y() + bounds.height() <= HEIGHT);
            for (int second = first + 1; second < REGIONS.size(); second++) {
                Bounds other = REGIONS.get(second);
                assertFalse(bounds.x() < other.x() + other.width() && bounds.x() + bounds.width() > other.x()
                        && bounds.y() < other.y() + other.height() && bounds.y() + bounds.height() > other.y(),
                        bounds + " overlaps " + other);
            }
        }
        assertTrue(NAME.height() >= 9);
        assertTrue(LIMIT_LABEL.height() >= 9);
        assertTrue(AMOUNT.y() - (LIMIT_LABEL.y() + LIMIT_LABEL.height()) >= 4);
    }

    @Test
    void scaledPanelsAndInputHitRegionsStayAlignedInNarrowAndHighGuiScaleWindows() {
        for (int[] dimensions : new int[][]{{1920, 1080}, {854, 480}, {640, 360}, {400, 250}, {320, 240}, {240, 160}}) {
            var viewport = fit(dimensions[0], dimensions[1]);
            assertTrue(viewport.scale() > 0 && viewport.scale() <= 1);
            assertTrue(Math.round(WIDTH * viewport.scale()) <= dimensions[0] - 12);
            assertTrue(Math.round(HEIGHT * viewport.scale()) <= dimensions[1] - 12);
            for (Bounds bounds : REGIONS) {
                double screenX = viewport.left() + (bounds.x() + bounds.width() / 2.0) * viewport.scale();
                double screenY = viewport.top() + (bounds.y() + bounds.height() / 2.0) * viewport.scale();
                assertTrue(bounds.contains(viewport.localX(screenX), viewport.localY(screenY)));
            }
        }
    }

    @Test
    void renderedRowsAndClickableRowsFitTheSameListRegion() {
        for (int index = 0; index < VISIBLE_ROWS; index++) {
            assertTrue(LIST.contains(LIST.x(), rowY(index)));
            assertTrue(LIST.contains(LIST.x() + LIST.width() - 1, rowY(index) + 19));
            if (index + 1 < VISIBLE_ROWS) assertTrue(rowY(index) + 20 < rowY(index + 1));
        }
    }

    @Test
    void listScrollbarStaysOutsideRowsAndMapsEndsToFirstAndLastPages() {
        assertEquals(LIST.x() + LIST.width() + 2, LIST_TRACK.x());
        assertEquals(LIST_TRACK.y(), scrollbarThumbY(LIST_TRACK.y(), LIST_TRACK.height(),
                scrollbarThumbHeight(LIST_TRACK.height(), VISIBLE_ROWS, VISIBLE_ROWS), 0, 0));
        int thumbHeight = scrollbarThumbHeight(LIST_TRACK.height(), 100, VISIBLE_ROWS);
        assertTrue(thumbHeight >= 14);
        assertEquals(LIST_TRACK.y() + LIST_TRACK.height() - thumbHeight,
                scrollbarThumbY(LIST_TRACK.y(), LIST_TRACK.height(), thumbHeight, 93, 93));
    }
}
