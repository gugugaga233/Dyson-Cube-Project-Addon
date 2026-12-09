package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchOrderPage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BatchOrdersLayoutTest {
    @ParameterizedTest
    @CsvSource({"320,240,9", "427,240,9", "640,360,9", "854,480,9", "1920,1080,9",
            "320,240,12", "320,240,14", "320,240,18", "640,360,18"})
    void rowsDetailsStatusAndActionsUseDistinctAreasAtCommonScales(int width, int height, int lineHeight) {
        var layout = BatchOrdersLayout.fit(width, height, lineHeight);

        assertTrue(layout.width() <= width - 12);
        assertTrue(layout.height() <= height - 12);
        assertTrue(layout.visibleRows() >= 1 && layout.visibleRows() <= BatchOrderPage.PAGE_SIZE);
        assertTrue(layout.rowHeight() >= lineHeight * 2 + 4);
        assertTrue(layout.navigationTop() + 18 < layout.listTop());
        assertTrue(layout.listBottom() < layout.detailTop());
        assertTrue(layout.detailRows() >= 2);
        assertTrue(layout.detailTop() + 3 + layout.detailRows() * (lineHeight + 2) <= layout.detailBottom() - 2);
        assertTrue(layout.detailBottom() < layout.statusTop());
        assertTrue(layout.statusTop() + lineHeight < layout.actionsTop());
        assertTrue(layout.actionsTop() + 18 < layout.backTop());
        assertTrue(layout.backTop() + 18 < layout.height());
    }

    @ParameterizedTest
    @CsvSource({"320,240", "640,360", "854,480"})
    void scrollRegionsMatchTheirDrawnAreasAndDoNotReachActionButtons(int width, int height) {
        var layout = BatchOrdersLayout.fit(width, height);

        assertTrue(layout.inList(12, layout.listTop()));
        assertTrue(layout.inList(layout.width() - 13, layout.listBottom() - 1));
        assertFalse(layout.inList(11, layout.listTop()));
        assertFalse(layout.inList(12, layout.listBottom()));
        assertTrue(layout.inDetails(12, layout.detailTop()));
        assertTrue(layout.inDetails(layout.width() - 13, layout.detailBottom() - 1));
        assertFalse(layout.inDetails(layout.width() - 12, layout.detailTop()));
        assertFalse(layout.inDetails(12, layout.detailBottom()));
        assertFalse(layout.inList(12, layout.actionsTop()));
        assertFalse(layout.inDetails(12, layout.actionsTop()));
    }
}
