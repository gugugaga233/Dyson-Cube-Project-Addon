package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DysonGuidePagesTest {
    @Test
    void visibleOrderRetainsTheSurvivingTranslationIds() {
        int[] expected = {0, 3, 8, 10, 12, 13, 14, 15, 16, 17, 18, 19};
        int[] actual = IntStream.range(0, DysonGuidePages.PAGE_COUNT)
                .map(DysonGuidePages::pageId).toArray();

        assertArrayEquals(expected, actual);
        for (int page = 0; page < actual.length; page++) {
            assertEquals("guide.dysoncubeproject.page." + expected[page] + ".title",
                    DysonGuidePages.titleKey(page));
            assertEquals("guide.dysoncubeproject.page." + expected[page] + ".body",
                    DysonGuidePages.bodyKey(page));
        }
    }

    @Test
    void navigationVisitsEverySurvivingChapterInBothDirections() {
        int[] expected = {0, 3, 8, 10, 12, 13, 14, 15, 16, 17, 18, 19};
        int page = DysonGuidePages.clampPage(Integer.MIN_VALUE);
        for (int id : expected) {
            assertEquals(id, DysonGuidePages.pageId(page));
            page = DysonGuidePages.clampPage(page + 1);
        }
        assertEquals(DysonGuidePages.PAGE_COUNT - 1, page);
        assertEquals(page, DysonGuidePages.clampPage(Integer.MAX_VALUE));
        for (int index = expected.length - 1; index >= 0; index--) {
            assertEquals(expected[index], DysonGuidePages.pageId(page));
            page = DysonGuidePages.clampPage(page - 1);
        }
        assertEquals(0, page);
    }

    @Test
    void lightningEnergyHelpIsReachableWithoutMovingExistingChapters() {
        int lastPage = DysonGuidePages.clampPage(Integer.MAX_VALUE);
        assertEquals(DysonGuidePages.LIGHTNING_ENERGY_PAGE_ID, DysonGuidePages.pageId(lastPage));
        assertEquals("guide.dysoncubeproject.page.19.title", DysonGuidePages.titleKey(lastPage));
        assertEquals("guide.dysoncubeproject.page.19.body", DysonGuidePages.bodyKey(lastPage));
        assertFalse(DysonGuidePages.showsFluxSuffixTable(lastPage));
    }

    @Test
    void invalidPositionsCannotResolveAChapter() {
        assertThrows(IndexOutOfBoundsException.class, () -> DysonGuidePages.pageId(-1));
        assertThrows(IndexOutOfBoundsException.class,
                () -> DysonGuidePages.pageId(DysonGuidePages.PAGE_COUNT));
    }

    @Test
    void suffixTableFollowsItsStableChapterRatherThanItsOldPosition() {
        assertEquals(8, DysonGuidePages.pageId(2));
        assertTrue(DysonGuidePages.showsFluxSuffixTable(2));
        assertFalse(DysonGuidePages.showsFluxSuffixTable(8));
        for (int page = 0; page < DysonGuidePages.PAGE_COUNT; page++) {
            assertEquals(DysonGuidePages.pageId(page) == 8,
                    DysonGuidePages.showsFluxSuffixTable(page));
        }
        String[][] rows = DysonGuidePages.fluxSuffixTableRows();
        assertEquals(90, rows.length);
        for (int index = 0; index < rows.length; index++) {
            assertFalse(rows[index][0].isBlank());
            assertEquals(33 + index * 3, Integer.parseInt(rows[index][1]));
        }
    }
}
