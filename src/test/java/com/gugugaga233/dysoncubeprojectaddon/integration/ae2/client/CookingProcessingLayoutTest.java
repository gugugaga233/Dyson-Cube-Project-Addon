package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingProcessingPlanPage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CookingProcessingLayoutTest {
    @ParameterizedTest
    @CsvSource({"320,240", "427,240", "640,360", "320,180", "240,160", "192,160", "192,140"})
    void candidateRowsNavigationActionsAndStatusDoNotOverlap(int screenWidth, int screenHeight) {
        CookingProcessingLayout layout = CookingProcessingLayout.fit(screenWidth, screenHeight);

        assertTrue(layout.width() <= screenWidth - 12);
        assertTrue(layout.height() <= screenHeight - 12);
        assertTrue(layout.visibleRows() >= 1 && layout.visibleRows() <= CookingProcessingPlanPage.PAGE_SIZE);
        assertTrue(layout.rowHeight() >= 14);
        assertTrue(layout.rowsTop() + layout.visibleRows() * layout.rowHeight() <= layout.navigationTop() - 6);
        assertTrue(layout.navigationTop() + layout.navigationHeight() <= layout.ordersTop() - 4);
        assertTrue(layout.ordersTop() + layout.ordersHeight() <= layout.statusTop() - 8);
        assertTrue(layout.statusTop() + 9 <= layout.height() - 14);
        assertTrue(layout.submitLeft() >= 2 * layout.pageButtonWidth() + 8);
        assertTrue(layout.detailsLeft() + layout.detailsWidth() + 4 <= layout.submitLeft());
        assertTrue(layout.submitLeft() + layout.submitWidth() <= layout.contentWidth());
        assertTrue(layout.operationsTop() + 14 <= layout.rowsTop());
        assertTrue(layout.outputTop() + 16 <= layout.operationsTop() - 4);
        if (!layout.micro()) {
            assertTrue(layout.operationsLabelTop() + 9 <= layout.operationsTop() - 4);
            assertTrue(layout.operationsTop() + 16 <= layout.choicesTop());
            assertTrue(layout.choicesTop() + 9 <= layout.rowsTop());
        }
        assertTrue(layout.detailRows(9) >= 1);
        assertTrue(layout.detailRows(9) * 11 <= layout.visibleRows() * layout.rowHeight());
    }
}
