package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BatchRequestLayoutTest {
    @ParameterizedTest
    @CsvSource({"320,240", "427,240", "640,360", "854,480", "1920,1080"})
    void materialGridDetailsAndActionsFitCommonGuiScales(int width, int height) {
        var layout = BatchRequestLayout.fit(width, height);
        assertTrue(layout.width() <= width - 12);
        assertTrue(layout.height() <= height - 12);
        assertTrue(layout.columns() * 18 <= layout.width() - 24);
        assertTrue(layout.gridTop() + layout.gridRows() * 18 < layout.detailTop());
        assertTrue(layout.detailTop() + 24 <= layout.detailBottom());
        assertTrue(layout.detailBottom() < layout.statusTop());
        assertTrue(layout.statusTop() + 9 <= layout.recoveryTop());
        assertTrue(layout.recoveryTop() + 18 < layout.actionsTop());
        assertTrue(layout.actionsTop() + 18 < layout.height());
    }
}
