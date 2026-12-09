package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OreProcessingHubCellInputTest {
    @Test
    void onlyTheTwoRegisteredDysonItemCellsAreSelectable() {
        assertTrue(OreProcessingHubUiLayout.isSupportedProcessingCell(
                "dysoncubeproject_addon:dyson_storage_cell"));
        assertTrue(OreProcessingHubUiLayout.isSupportedProcessingCell(
                "dysoncubeproject_addon:dyson_exact_storage_cell"));

        for (String itemId : new String[]{"", "minecraft:air", "minecraft:stone",
                "ae2:item_storage_cell_1k", "dysoncubeproject:dyson_storage_cell",
                "other:dyson_exact_storage_cell", "dysoncubeproject_addon:dyson_fluid_storage_cell",
                "dysoncubeproject_addon:dyson_exact_fluid_storage_cell",
                "dysoncubeproject_addon:dyson_storage_cell_extra"}) {
            assertFalse(OreProcessingHubUiLayout.isSupportedProcessingCell(itemId), itemId);
        }
        assertFalse(OreProcessingHubUiLayout.isSupportedProcessingCell(null));
    }

    @Test
    void pickerMapsAllInventorySlotsExactlyOnceWithTheHotbarLast() {
        int[] expectedInventoryIndices = {
                9, 10, 11, 12, 13, 14, 15, 16, 17,
                18, 19, 20, 21, 22, 23, 24, 25, 26,
                27, 28, 29, 30, 31, 32, 33, 34, 35,
                0, 1, 2, 3, 4, 5, 6, 7, 8
        };
        Set<Integer> visited = new HashSet<>();

        for (int visualSlot = 0; visualSlot < expectedInventoryIndices.length; visualSlot++) {
            int x = OreProcessingHubUiLayout.PICKER_GRID_X
                    + visualSlot % 9 * OreProcessingHubUiLayout.PICKER_SLOT_SPACING;
            int y = OreProcessingHubUiLayout.PICKER_GRID_Y
                    + visualSlot / 9 * OreProcessingHubUiLayout.PICKER_SLOT_SPACING;
            int expectedInventoryIndex = expectedInventoryIndices[visualSlot];

            assertEquals(expectedInventoryIndex,
                    OreProcessingHubUiLayout.playerInventoryIndexForVisualSlot(visualSlot));
            assertEquals(expectedInventoryIndex, OreProcessingHubUiLayout.playerInventoryIndexAt(x, y));
            assertEquals(expectedInventoryIndex, OreProcessingHubUiLayout.playerInventoryIndexAt(
                    x + OreProcessingHubUiLayout.PICKER_SLOT_SIZE - 1,
                    y + OreProcessingHubUiLayout.PICKER_SLOT_SIZE - 1));
            assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexAt(
                    x + OreProcessingHubUiLayout.PICKER_SLOT_SIZE, y));
            assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexAt(
                    x, y + OreProcessingHubUiLayout.PICKER_SLOT_SIZE));
            assertTrue(visited.add(expectedInventoryIndex));
        }

        assertEquals(36, visited.size());
        for (int inventoryIndex = 0; inventoryIndex < 36; inventoryIndex++) {
            assertTrue(visited.contains(inventoryIndex));
        }
    }

    @Test
    void clickingOutsideTheInventoryNeverMapsToArmorOrOffhandSlots() {
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexForVisualSlot(-1));
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexForVisualSlot(36));
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexForVisualSlot(Integer.MAX_VALUE));
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexAt(
                OreProcessingHubUiLayout.PICKER_GRID_X - 1, OreProcessingHubUiLayout.PICKER_GRID_Y));
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexAt(
                OreProcessingHubUiLayout.PICKER_GRID_X, OreProcessingHubUiLayout.PICKER_GRID_Y - 1));
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexAt(
                OreProcessingHubUiLayout.PICKER_BACK_X + 1, OreProcessingHubUiLayout.PICKER_BACK_Y + 1));
        assertEquals(-1, OreProcessingHubUiLayout.playerInventoryIndexAt(
                OreProcessingHubUiLayout.PICKER_HELP_X, OreProcessingHubUiLayout.PICKER_HELP_Y));
    }

    @Test
    void statusTextAndItsScrollbarLeaveRoomForTheRequestedInputSlot() {
        assertEquals(470, OreProcessingHubUiLayout.MAIN_WIDTH);
        assertEquals(468, OreProcessingHubUiLayout.MAIN_HEIGHT);
        assertEquals(374, OreProcessingHubUiLayout.PROCESSING_CELL_X);
        assertEquals(112, OreProcessingHubUiLayout.PROCESSING_CELL_Y);
        assertEquals(44, OreProcessingHubUiLayout.PROCESSING_CELL_SIZE);
        assertTrue(18 + OreProcessingHubUiLayout.STATUS_TEXT_WIDTH
                < OreProcessingHubUiLayout.PROCESSING_CELL_X);
        assertTrue(OreProcessingHubUiLayout.PROCESSING_CELL_LABEL_X
                > 18 + OreProcessingHubUiLayout.STATUS_TEXT_WIDTH);
        assertTrue(OreProcessingHubUiLayout.PROCESSING_CELL_X
                + OreProcessingHubUiLayout.PROCESSING_CELL_SIZE < OreProcessingHubUiLayout.MAIN_WIDTH - 18);
        assertTrue(OreProcessingHubUiLayout.PROCESSING_CELL_Y
                + OreProcessingHubUiLayout.PROCESSING_CELL_SIZE < 157 + OreProcessingHubUiLayout.MAIN_LOWER_SHIFT);
    }

    @Test
    void theWholeInventoryAndHelpFitBelowTheBackButton() {
        int gridRight = OreProcessingHubUiLayout.PICKER_GRID_X
                + 8 * OreProcessingHubUiLayout.PICKER_SLOT_SPACING + OreProcessingHubUiLayout.PICKER_SLOT_SIZE;
        int gridBottom = OreProcessingHubUiLayout.PICKER_GRID_Y
                + 3 * OreProcessingHubUiLayout.PICKER_SLOT_SPACING + OreProcessingHubUiLayout.PICKER_SLOT_SIZE;

        assertTrue(OreProcessingHubUiLayout.PICKER_GRID_X >= 18);
        assertTrue(gridRight <= OreProcessingHubUiLayout.MAIN_WIDTH - 18);
        assertTrue(OreProcessingHubUiLayout.PICKER_BACK_Y + 22 < OreProcessingHubUiLayout.PICKER_GRID_Y);
        assertTrue(OreProcessingHubUiLayout.PICKER_BACK_X + OreProcessingHubUiLayout.PICKER_BACK_WIDTH
                <= OreProcessingHubUiLayout.MAIN_WIDTH - 18);
        assertTrue(gridBottom < OreProcessingHubUiLayout.PICKER_HELP_Y);
        assertTrue(OreProcessingHubUiLayout.PICKER_HELP_Y + OreProcessingHubUiLayout.PICKER_HELP_HEIGHT
                <= OreProcessingHubUiLayout.MAIN_HEIGHT - 18);
    }
}
