package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OreProcessingSmeltLayoutTest {
    @ParameterizedTest
    @ValueSource(floats = {0.3F, 0.4F, 0.5F, 0.65F, 0.8F, 1.0F})
    void nativeInputsAndCrispTextKeepTheirActualSpaceAfterScaling(float scale) {
        for (boolean hasTag : new boolean[]{false, true}) {
            var layout = OreProcessingHubUiLayout.settingsLayout(scale, 9, hasTag);
            assertTrue(Math.round(layout.listY() * scale)
                    > Math.round(OreProcessingHubUiLayout.SETTINGS_SEARCH_Y * scale) + layout.inputPixels());
            assertTrue(Math.round(layout.tagInputY() * scale)
                    > Math.round((OreProcessingHubUiLayout.SETTINGS_BULK_Y + layout.controlHeight()) * scale));
            if (hasTag) {
                assertTrue(Math.round(layout.identityY() * scale)
                        > Math.round(layout.tagInputY() * scale) + layout.inputPixels());
            }
            assertTrue(layout.identityY() + layout.identityHeight() < layout.modeY());
            assertTrue(layout.modeY() + layout.controlHeight() < layout.limitLabelY());
            assertTrue(Math.round(layout.limitInputY() * scale)
                    > Math.round(layout.limitLabelY() * scale) + 9);
            assertTrue(Math.round(layout.saveY() * scale)
                    > Math.round(layout.limitInputY() * scale) + layout.inputPixels());
            assertTrue(layout.saveY() + layout.controlHeight() < layout.infoY());
            assertTrue(layout.infoY() + layout.infoHeight() <= OreProcessingHubUiLayout.MAIN_HEIGHT - 18);
            assertTrue(layout.infoHeight() * scale >= 9);
            assertTrue(layout.rowY(OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS - 1)
                    + layout.rowHeight() < layout.helpY());
            assertTrue(layout.helpY() + layout.helpHeight() <= OreProcessingHubUiLayout.MAIN_HEIGHT - 18);
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {0.3F, 0.4F, 0.5F, 0.65F, 0.8F, 1.0F})
    void productPageAndScrollableHelpStayBelowTheSummaryAndAboveSettings(float scale) {
        var layout = OreProcessingHubUiLayout.productLayout(scale, 9);
        assertTrue(Math.round(layout.pageY() * scale)
                > Math.round(OreProcessingHubUiLayout.PRODUCT_SUMMARY_Y * scale) + 9);
        assertTrue(Math.round(layout.helpY() * scale)
                > Math.round(layout.pageY() * scale) + 9);
        assertTrue(layout.helpY() + layout.helpHeight()
                < OreProcessingHubUiLayout.MAIN_SETTINGS_BUTTON_Y);
        assertTrue(Math.round((layout.helpY() + layout.helpHeight()) * scale)
                - Math.round(layout.helpY() * scale) >= 9);
    }

    @ParameterizedTest
    @ValueSource(floats = {0.3F, 0.4F, 0.5F, 0.65F, 0.8F, 1.0F})
    void scaledSmeltRowsKeepACompleteChineseLineInsideEveryDrawAndHitRegion(float scale) {
        var layout = OreProcessingHubUiLayout.settingsLayout(scale, 9, true);
        assertEquals(layout.rowHeight() * OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS,
                layout.listHeight());
        for (int row = 0; row < OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS; row++) {
            int rowY = layout.rowY(row);
            int textTop = Math.round((rowY + 3) * scale);
            int textBottom = Math.round((rowY + layout.rowHeight() - 3) * scale);
            assertTrue(textBottom - textTop >= 9);
            assertTrue(rowY + layout.rowHeight() <= layout.listY() + layout.listHeight());
            if (row + 1 < OreProcessingHubUiLayout.SETTINGS_VISIBLE_ROWS) {
                assertEquals(rowY + layout.rowHeight(), layout.rowY(row + 1));
            }
        }
        assertTrue(layout.listY() + layout.listHeight() < layout.helpY());
        assertTrue(Math.round((layout.helpY() + layout.helpHeight()) * scale)
                - Math.round(layout.helpY() * scale) >= 9);
    }

    @ParameterizedTest
    @ValueSource(floats = {0.3F, 0.4F, 0.5F, 0.65F, 0.8F, 1.0F})
    void productIdentityAndExactAmountEachKeepACompleteLineWhenPanelShrinks(float scale) {
        var layout = OreProcessingHubUiLayout.productLayout(scale, 9);
        assertTrue(Math.round((layout.identityY() + layout.identityHeight()) * scale)
                - Math.round(layout.identityY() * scale) >= 9);
        assertTrue(layout.identityY() + layout.identityHeight() < layout.quantityY());
        assertTrue(Math.round((layout.quantityY() + layout.quantityHeight()) * scale)
                - Math.round(layout.quantityY() * scale) >= 9);
        assertTrue(layout.quantityY() + layout.quantityHeight()
                < OreProcessingHubUiLayout.DETAIL_Y + OreProcessingHubUiLayout.DETAIL_HEIGHT);
    }
}
