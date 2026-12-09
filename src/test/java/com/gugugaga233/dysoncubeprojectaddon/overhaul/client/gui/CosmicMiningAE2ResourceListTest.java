package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CosmicMiningAE2ResourceListTest {
    @Test
    void searchesLocalizedChineseEnglishAndNamespacedIdsWithoutChangingOrder() {
        var list = resources();
        list.setQuery("铁");
        assertEquals(List.of("minecraft:iron_ingot"), list.filtered());
        list.setQuery("IRON INGOT");
        assertEquals(List.of("minecraft:iron_ingot"), list.filtered());
        list.setQuery("ＧＯＬＤ");
        assertEquals(List.of("minecraft:gold_ingot"), list.filtered());
        list.setQuery("minecraft:iron_");
        assertEquals(List.of("minecraft:iron_ingot"), list.filtered());
        list.setQuery("金 锭");
        assertEquals(List.of("minecraft:gold_ingot"), list.filtered());
        list.setQuery("");
        assertEquals(List.of("minecraft:iron_ingot", "minecraft:gold_ingot"), list.filtered());
    }

    @Test
    void filterChangesClampScrollAndRemoveHiddenSelectionAndClearRestoresResources() {
        var list = manyResources();
        list.scroll(1000);
        assertEquals(23, list.offset());
        list.select("test:item_29");
        list.setQuery("item_0");
        assertEquals(0, list.offset());
        assertNull(list.selected());
        assertEquals(1, list.filtered().size());
        list.setQuery("no result");
        list.scroll(-1000);
        assertEquals(0, list.offset());
        assertTrue(list.filtered().isEmpty());
        assertEquals(30, list.total());
        list.setQuery("");
        assertEquals(30, list.filtered().size());
        assertEquals(0, list.offset());
    }

    @Test
    void periodicSnapshotsKeepQuerySelectionAndTopResourceStable() {
        var list = manyResources();
        list.setQuery("item");
        list.scroll(11);
        list.select("test:item_13");
        var updated = new ArrayList<>(entries());
        updated.addFirst(entry("test:new_item", "new item", "new item", "新物品"));
        list.replace(updated);
        assertEquals("item", list.query());
        assertEquals("test:item_11", list.filtered().get(list.offset()));
        assertEquals("test:item_13", list.selected());
        list.replace(List.of(entry("test:only_item", "only item", "only item", "唯一物品")));
        assertEquals(0, list.offset());
        assertNull(list.selected());
    }

    @Test
    void independentTabsKeepTheirOwnSearchScrollAndSelection() {
        var mined = manyResources();
        var processed = resources();
        var fluids = resources();
        mined.scroll(12);
        processed.setQuery("gold");
        processed.select("minecraft:gold_ingot");
        fluids.setQuery("not a fluid");
        assertEquals(12, mined.offset());
        assertEquals("", mined.query());
        assertEquals("minecraft:gold_ingot", processed.selected());
        assertTrue(fluids.filtered().isEmpty());
    }

    @Test
    void duplicateSnapshotIdsAreDeduplicatedAndWhitespaceSearchShowsEverything() {
        var list = resources();
        list.replace(List.of(entry("test:one", "One", "One", "一"),
                entry("test:one", "duplicate", "duplicate", "重复")));
        list.setQuery("  ");
        assertEquals(List.of("test:one"), list.filtered());
        list.setQuery("missing");
        list.replace(List.of(entry("test:one", "One", "One", "一")));
        assertTrue(list.filtered().isEmpty());
    }

    private static CosmicMiningAE2ResourceList<String> resources() {
        var list = new CosmicMiningAE2ResourceList<String>(7);
        list.replace(List.of(entry("minecraft:iron_ingot", "铁锭", "Iron Ingot", "铁锭"),
                entry("minecraft:gold_ingot", "金锭", "Gold Ingot", "金锭")));
        return list;
    }

    private static CosmicMiningAE2ResourceList<String> manyResources() {
        var list = new CosmicMiningAE2ResourceList<String>(7);
        list.replace(entries());
        return list;
    }

    private static List<CosmicMiningAE2ResourceList.Entry<String>> entries() {
        return IntStream.range(0, 30).mapToObj(index -> entry("test:item_" + index,
                "item " + index, "item " + index, "物品" + index)).toList();
    }

    private static CosmicMiningAE2ResourceList.Entry<String> entry(String id, String local, String english, String chinese) {
        return new CosmicMiningAE2ResourceList.Entry<>(id, local, english, chinese);
    }
}
