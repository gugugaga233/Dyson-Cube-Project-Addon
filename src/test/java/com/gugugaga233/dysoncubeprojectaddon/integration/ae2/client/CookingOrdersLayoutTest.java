package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingOrderPage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CookingOrdersLayoutTest {
    @ParameterizedTest
    @CsvSource({"320,240,9", "427,240,9", "640,360,9", "320,180,9", "240,160,9", "240,160,18", "320,240,18"})
    void listDetailsStatusAndActionsStayInSeparateScrollableAreas(int width, int height, int lineHeight) {
        CookingOrdersLayout layout = CookingOrdersLayout.fit(width, height, lineHeight);

        assertTrue(layout.width() <= width - 12);
        assertTrue(layout.height() <= height - 12);
        assertTrue(layout.visibleRows() >= 1 && layout.visibleRows() <= CookingOrderPage.PAGE_SIZE);
        assertTrue(layout.titleTop() + lineHeight <= layout.navigationTop());
        assertTrue(layout.listBottom() + 6 <= layout.detailTop());
        assertTrue(layout.detailTop() + 3 + layout.detailRows() * (lineHeight + 2)
                <= layout.detailBottom() - 2);
        assertTrue(layout.detailBottom() < layout.statusTop());
        assertTrue(layout.statusTop() + lineHeight < layout.actionsTop());
        assertTrue(layout.actionsTop() + 18 <= layout.height() - 10);
    }
}
