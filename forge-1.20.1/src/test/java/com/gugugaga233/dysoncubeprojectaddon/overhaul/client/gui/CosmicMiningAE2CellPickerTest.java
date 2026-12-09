package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class CosmicMiningAE2CellPickerTest {
    @Test
    void searchesLocalizedNamesAndNamespacedItemIds() {
        var picker = picker();
        picker.setQuery("铁存储元件");
        assertEquals(1, picker.filteredCount());
        assertEquals("minecraft:iron_ingot", picker.targetAt(0).itemId());
        picker.setQuery("MINECRAFT:IRON_INGOT");
        assertEquals(1, picker.filteredCount());
        assertEquals("minecraft:iron_ingot", picker.targetAt(0).itemId());
    }

    @Test
    void clearingSearchRestoresCandidatesAndNoResultsHaveNoSelectableRows() {
        var picker = picker();
        picker.setQuery("missing:item");
        assertEquals(0, picker.filteredCount());
        assertNull(picker.targetAt(0));
        assertNull(picker.selectionAt(0, CosmicMiningAE2CellPicker.ResourceKind.FLUID));
        picker.setQuery("");
        assertEquals(picker.total(), picker.filteredCount());
        assertNotNull(picker.targetAt(0));
    }

    @Test
    void filteredScrollingClampsAndScrollbarMapsFirstAndLastRows() {
        var picker = manyCells();
        picker.scroll(1000);
        assertEquals(12, picker.offset());
        picker.setQuery("test:cell_1");
        assertEquals(0, picker.offset());
        assertEquals(11, picker.filteredCount());
        picker.scroll(1000);
        assertEquals(3, picker.offset());
        picker.setQuery("");
        int thumbHeight = CosmicMiningAE2CellPickerLayout.thumbHeight(picker.filteredCount());
        picker.scrollToFraction(1.0D);
        assertEquals(picker.maxOffset(), picker.offset());
        assertEquals(CosmicMiningAE2CellPickerLayout.TRACK.y()
                        + CosmicMiningAE2CellPickerLayout.TRACK.height() - thumbHeight,
                CosmicMiningAE2CellPickerLayout.thumbY(picker.offset(), picker.maxOffset(), thumbHeight));
        picker.scrollToFraction(0.0D);
        assertEquals(0, picker.offset());
    }

    @Test
    void querySurvivesRefreshAndResourceKindsProduceExplicitSelectionActions() {
        var picker = manyCells();
        picker.setQuery("test:");
        picker.scroll(5);
        picker.replace(entries());
        assertEquals(5, picker.offset());
        String visibleCandidate = null;
        for (var kind : CosmicMiningAE2CellPicker.ResourceKind.values()) {
            var selection = picker.selectionAt(0, kind);
            assertNotNull(selection);
            assertEquals(expectedAction(kind), selection.action());
            if (visibleCandidate == null) visibleCandidate = selection.encodedTarget();
            assertEquals(visibleCandidate, selection.encodedTarget());
            assertEquals("test:", picker.query());
            assertEquals(target("test:cell_5", 5).encode(), selection.encodedTarget());
        }

        picker.setQuery("");
        var request = picker.selectionAt(0, CosmicMiningAE2CellPicker.ResourceKind.PROCESSED_ITEM);
        assertNotNull(request);
        assertEquals("ae2_cell_processed_item", request.action());
        assertEquals(target("test:cell_0", 0).encode(), request.encodedTarget());
    }

    @Test
    void pickerControlsStayInsidePanelAndAwayFromRowsAndScrollbar() {
        var regions = List.of(CosmicMiningAE2CellPickerLayout.SEARCH, CosmicMiningAE2CellPickerLayout.CLEAR,
                CosmicMiningAE2CellPickerLayout.AUTO, CosmicMiningAE2CellPickerLayout.HELP,
                CosmicMiningAE2CellPickerLayout.LIST, CosmicMiningAE2CellPickerLayout.TRACK,
                CosmicMiningAE2CellPickerLayout.COUNT);
        for (int first = 0; first < regions.size(); first++) {
            var bounds = regions.get(first);
            assertTrue(bounds.x() >= 0 && bounds.y() >= 0);
            assertTrue(bounds.x() + bounds.width() <= CosmicMiningAE2Layout.WIDTH);
            assertTrue(bounds.y() + bounds.height() <= CosmicMiningAE2Layout.HEIGHT);
            for (int second = first + 1; second < regions.size(); second++) {
                var other = regions.get(second);
                assertFalse(bounds.x() < other.x() + other.width() && bounds.x() + bounds.width() > other.x()
                        && bounds.y() < other.y() + other.height() && bounds.y() + bounds.height() > other.y());
            }
        }
        for (int row = 0; row < CosmicMiningAE2CellPicker.VISIBLE_ROWS; row++) {
            assertTrue(CosmicMiningAE2CellPickerLayout.LIST.contains(
                    CosmicMiningAE2CellPickerLayout.LIST.x(), CosmicMiningAE2CellPickerLayout.rowY(row)));
            assertTrue(CosmicMiningAE2CellPickerLayout.LIST.contains(
                    CosmicMiningAE2CellPickerLayout.LIST.x() + CosmicMiningAE2CellPickerLayout.LIST.width() - 1,
                    CosmicMiningAE2CellPickerLayout.rowY(row) + CosmicMiningAE2CellPickerLayout.ROW_HEIGHT - 1));
        }
    }

    private static String expectedAction(CosmicMiningAE2CellPicker.ResourceKind kind) {
        return switch (kind) {
            case MINED_ITEM -> "ae2_cell_mined_item";
            case PROCESSED_ITEM -> "ae2_cell_processed_item";
            case FLUID -> "ae2_cell_fluid";
        };
    }

    private static CosmicMiningAE2CellPicker picker() {
        var picker = new CosmicMiningAE2CellPicker();
        picker.replace(List.of(new CosmicMiningAE2CellPicker.Entry(target("minecraft:iron_ingot", 0),
                        "铁存储元件", "Iron Storage Cell", "铁存储元件"),
                new CosmicMiningAE2CellPicker.Entry(target("minecraft:gold_ingot", 1),
                        "金存储元件", "Gold Storage Cell", "金存储元件")));
        return picker;
    }

    private static CosmicMiningAE2CellPicker manyCells() {
        var picker = new CosmicMiningAE2CellPicker();
        picker.replace(entries());
        return picker;
    }

    private static List<CosmicMiningAE2CellPicker.Entry> entries() {
        return new ArrayList<>(IntStream.range(0, 20).mapToObj(index ->
                new CosmicMiningAE2CellPicker.Entry(target("test:cell_" + index, index),
                        "cell " + index, "cell " + index, "元件" + index)).toList());
    }

    private static AE2StorageCellTarget target(String itemId, int slot) {
        return new AE2StorageCellTarget("minecraft:overworld", BlockPos.asLong(slot, 64, 0), slot,
                itemId, UUID.nameUUIDFromBytes((itemId + slot).getBytes()).toString());
    }
}
