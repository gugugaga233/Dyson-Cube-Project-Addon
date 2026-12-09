package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OreProcessingHubNavigationTest {
    @Test
    void backButtonAndEscapeReturnToTheSameMainScreenState() {
        OreProcessingHubNavigation navigation = new OreProcessingHubNavigation();

        assertFalse(navigation.isSettingsOpen());
        navigation.openSettings();
        assertTrue(navigation.isSettingsOpen());
        assertTrue(navigation.returnToMain());
        assertFalse(navigation.isSettingsOpen());

        navigation.openSettings();
        assertTrue(navigation.escape());
        assertFalse(navigation.isSettingsOpen());
        assertFalse(navigation.escape());
    }

    @Test
    void cellPickerBackAndEscapeReturnToMainWithoutOpeningSettings() {
        OreProcessingHubNavigation navigation = new OreProcessingHubNavigation();

        navigation.openProcessingCellPicker();
        assertTrue(navigation.isProcessingCellPickerOpen());
        assertTrue(navigation.isSubpageOpen());
        assertFalse(navigation.isSettingsOpen());
        assertTrue(navigation.returnToMain());
        assertFalse(navigation.isProcessingCellPickerOpen());
        assertFalse(navigation.isSubpageOpen());

        navigation.openProcessingCellPicker();
        assertTrue(navigation.escape());
        assertFalse(navigation.isProcessingCellPickerOpen());
        assertFalse(navigation.isSubpageOpen());
        assertFalse(navigation.escape());
    }

    @Test
    void switchingSubpagesKeepsOnlyOnePageOpen() {
        OreProcessingHubNavigation navigation = new OreProcessingHubNavigation();

        navigation.openSettings();
        navigation.openProcessingCellPicker();
        assertFalse(navigation.isSettingsOpen());
        assertTrue(navigation.isProcessingCellPickerOpen());

        navigation.openSettings();
        assertTrue(navigation.isSettingsOpen());
        assertFalse(navigation.isProcessingCellPickerOpen());
        assertTrue(navigation.escape());
        assertFalse(navigation.isSubpageOpen());
    }

    @Test
    void settingsListScrollClampsAtBothEndsAndShowsEveryPage() {
        int itemCount = 23;
        int maxOffset = OreProcessingHubUiLayout.maxSettingsOffset(itemCount);

        assertEquals(0, OreProcessingHubNavigation.scrollOffset(0, 1, itemCount,
                OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS));
        assertEquals(1, OreProcessingHubNavigation.scrollOffset(0, -1, itemCount,
                OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS));
        assertEquals(maxOffset, OreProcessingHubNavigation.scrollOffset(maxOffset - 1, -1,
                itemCount, OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS));
        assertEquals(maxOffset, OreProcessingHubNavigation.scrollOffset(maxOffset, -1,
                itemCount, OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS));
    }

    @Test
    void longResourceIdentityCanScrollBeyondVisibleNameLines() {
        int lineCount = 9;
        int visibleLines = OreProcessingHubUiLayout.DETAIL_IDENTITY_VISIBLE_LINES;
        int maximum = OreProcessingHubUiLayout.maxTextScrollOffset(lineCount, visibleLines);

        assertEquals(0, OreProcessingHubUiLayout.maxTextScrollOffset(visibleLines, visibleLines));
        assertEquals(1, OreProcessingHubNavigation.scrollOffset(0, -1, lineCount, visibleLines));
        assertEquals(maximum, OreProcessingHubNavigation.scrollOffset(maximum - 1, -1,
                lineCount, visibleLines));
        assertEquals(maximum, OreProcessingHubNavigation.scrollOffset(maximum, -1,
                lineCount, visibleLines));
        assertEquals(maximum, OreProcessingHubNavigation.scrollOffset(maximum, 0,
                lineCount, visibleLines));
    }

    @Test
    void pipelineStageCardsHaveDisjointHitRegions() {
        int stageY = OreProcessingHubUiLayout.STAGE_Y + 1;

        for (int stage = 0; stage < OreProcessingHubUiLayout.STAGE_COUNT; stage++) {
            int stageX = OreProcessingHubUiLayout.STAGE_X
                    + stage * OreProcessingHubUiLayout.STAGE_SPACING;
            assertEquals(stage, OreProcessingHubUiLayout.stageIndexAt(stageX, stageY));
            assertEquals(stage, OreProcessingHubUiLayout.stageIndexAt(
                    stageX + OreProcessingHubUiLayout.STAGE_WIDTH - 1, stageY));
        }

        assertEquals(-1, OreProcessingHubUiLayout.stageIndexAt(
                OreProcessingHubUiLayout.STAGE_X + OreProcessingHubUiLayout.STAGE_WIDTH, stageY));
        assertEquals(-1, OreProcessingHubUiLayout.stageIndexAt(
                OreProcessingHubUiLayout.STAGE_X, OreProcessingHubUiLayout.STAGE_Y
                        + OreProcessingHubUiLayout.STAGE_HEIGHT));
        assertEquals(-1, OreProcessingHubUiLayout.stageIndexAt(
                OreProcessingHubUiLayout.STAGE_X - 1, stageY));
        assertEquals(-1, OreProcessingHubUiLayout.stageIndexAt(
                OreProcessingHubUiLayout.STAGE_X, OreProcessingHubUiLayout.STAGE_Y - 1));
    }

    @Test
    void clickingStageTextPagesReachesTheLastLineThenReturnsToTheStart() {
        int lineCount = 11;
        int visibleLines = 3;
        int offset = 0;

        offset = OreProcessingHubNavigation.nextTextPageOffset(offset, lineCount, visibleLines);
        assertEquals(3, offset);
        offset = OreProcessingHubNavigation.nextTextPageOffset(offset, lineCount, visibleLines);
        assertEquals(6, offset);
        offset = OreProcessingHubNavigation.nextTextPageOffset(offset, lineCount, visibleLines);
        assertEquals(8, offset);
        assertEquals(lineCount, offset + visibleLines);
        assertEquals(0, OreProcessingHubNavigation.nextTextPageOffset(offset, lineCount, visibleLines));
    }

    @Test
    void textPagesStayWithinBoundsAfterResizingOrChangingContent() {
        assertEquals(0, OreProcessingHubNavigation.nextTextPageOffset(7, 2, 4));
        assertEquals(0, OreProcessingHubNavigation.nextTextPageOffset(0, 0, 4));
        assertEquals(1, OreProcessingHubNavigation.nextTextPageOffset(-5, 6, 0));
        assertEquals(0, OreProcessingHubNavigation.nextTextPageOffset(Integer.MAX_VALUE, 6, 2));
        assertEquals(Integer.MAX_VALUE - 2, OreProcessingHubNavigation.nextTextPageOffset(
                Integer.MAX_VALUE - 3, Integer.MAX_VALUE, 2));
    }

    @Test
    void invalidAndZeroWheelDeltasDoNotMoveOrOverflowTheList() {
        assertEquals(3, OreProcessingHubNavigation.scrollOffset(3, 0, 23, 6));
        assertEquals(3, OreProcessingHubNavigation.scrollOffset(3, Double.NaN, 23, 6));
        assertEquals(3, OreProcessingHubNavigation.scrollOffset(3, Double.POSITIVE_INFINITY, 23, 6));
        assertEquals(0, OreProcessingHubNavigation.scrollOffset(3, -1, 0, 6));
        assertEquals(Integer.MAX_VALUE - 1, OreProcessingHubNavigation.scrollOffset(
                Integer.MAX_VALUE, -1, Integer.MAX_VALUE, 1));
    }

    @Test
    void productDetailsScrollClampsAndKeepsShortAmountsOnOnePage() {
        int textLength = OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS * 9;
        int maximum = OreProcessingHubNavigation.detailMaxScrollOffset(textLength,
                OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS,
                OreProcessingHubUiLayout.DETAIL_VISIBLE_LINES);

        assertEquals(0, OreProcessingHubNavigation.detailScrollOffset(0, 1, textLength,
                OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS,
                OreProcessingHubUiLayout.DETAIL_VISIBLE_LINES));
        assertEquals(1, OreProcessingHubNavigation.detailScrollOffset(0, -1, textLength,
                OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS,
                OreProcessingHubUiLayout.DETAIL_VISIBLE_LINES));
        assertEquals(maximum, OreProcessingHubNavigation.detailScrollOffset(maximum - 1, -1,
                textLength, OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS,
                OreProcessingHubUiLayout.DETAIL_VISIBLE_LINES));
        assertEquals(0, OreProcessingHubNavigation.detailMaxScrollOffset(
                OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS
                        * OreProcessingHubUiLayout.DETAIL_VISIBLE_LINES,
                OreProcessingHubUiLayout.DETAIL_LINE_CHARACTERS,
                OreProcessingHubUiLayout.DETAIL_VISIBLE_LINES));
    }

    @Test
    void productDetailsHoverAreaBridgesTheGridAndDetailsPanel() {
        int gridRight = OreProcessingHubUiLayout.GRID_X + OreProcessingHubUiLayout.gridRenderedWidth();

        assertTrue(OreProcessingHubUiLayout.insideProductDetailsInteraction(gridRight + 2,
                OreProcessingHubUiLayout.GRID_Y + 4));
        assertTrue(OreProcessingHubUiLayout.insideProductDetailsInteraction(
                OreProcessingHubUiLayout.DETAIL_X + 4, OreProcessingHubUiLayout.DETAIL_Y + 4));
        assertFalse(OreProcessingHubUiLayout.insideProductDetailsInteraction(gridRight - 1,
                OreProcessingHubUiLayout.GRID_Y + 4));
        assertFalse(OreProcessingHubUiLayout.insideProductDetailsInteraction(
                OreProcessingHubUiLayout.DETAIL_X + OreProcessingHubUiLayout.DETAIL_WIDTH,
                OreProcessingHubUiLayout.DETAIL_Y + 4));
    }

    @Test
    void mainAndSettingsControlsFitWithoutVerticalOverlap() {
        int gridBottom = OreProcessingHubUiLayout.GRID_Y
                + OreProcessingHubUiLayout.gridRenderedHeight();
        int settingsButtonBottom = OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_Y
                + OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_HEIGHT;
        int gridRight = OreProcessingHubUiLayout.GRID_X + OreProcessingHubUiLayout.gridRenderedWidth();
        int settingsButtonRight = OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_X
                + OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_WIDTH;
        int detailBottom = OreProcessingHubUiLayout.DETAIL_Y + OreProcessingHubUiLayout.DETAIL_HEIGHT;
        int lastSettingsRowBottom = OreProcessingHubUiLayout.settingsRowY(
                OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS - 1) + OreProcessingHubUiLayout.SETTINGS_ROW_HEIGHT - 1;
        int searchBottom = OreProcessingHubUiLayout.SETTINGS_SEARCH_Y + 18;

        assertTrue(settingsButtonBottom < OreProcessingHubUiLayout.MAIN_HEIGHT);
        assertTrue(gridBottom < OreProcessingHubUiLayout.MAIN_HEIGHT);
        assertFalse(rectanglesOverlap(OreProcessingHubUiLayout.GRID_X, OreProcessingHubUiLayout.GRID_Y,
                gridRight, gridBottom, OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_X,
                OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_Y, settingsButtonRight, settingsButtonBottom));
        assertTrue(detailBottom < OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_Y);
        assertTrue(searchBottom < OreProcessingHubUiLayout.SETTINGS_LIST_Y);
        assertTrue(lastSettingsRowBottom < OreProcessingHubUiLayout.SETTINGS_HELP_Y);
        assertTrue(OreProcessingHubUiLayout.STATUS_Y + OreProcessingHubUiLayout.STATUS_HEIGHT
                < 157 + OreProcessingHubUiLayout.MAIN_LOWER_SHIFT);
        assertEquals(2, OreProcessingHubUiLayout.SETTINGS_NAME_VISIBLE_LINES);
        assertEquals(2, OreProcessingHubUiLayout.DETAIL_IDENTITY_VISIBLE_LINES);
        assertTrue(OreProcessingHubUiLayout.SETTINGS_ROW_HEIGHT
                >= OreProcessingHubUiLayout.SETTINGS_NAME_VISIBLE_LINES * 9 + 6);
    }

    private static boolean rectanglesOverlap(int leftA, int topA, int rightA, int bottomA,
                                             int leftB, int topB, int rightB, int bottomB) {
        return leftA < rightB && rightA > leftB && topA < bottomB && bottomA > topB;
    }
}
