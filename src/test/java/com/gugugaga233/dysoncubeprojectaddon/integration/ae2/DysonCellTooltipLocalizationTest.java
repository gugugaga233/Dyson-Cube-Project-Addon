package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DysonCellTooltipLocalizationTest {
    private static final String ITEM_TOOLTIP =
            "item.dysoncubeproject_addon.dyson_bulk_storage_cell.port_only";
    private static final String FLUID_TOOLTIP =
            "item.dysoncubeproject_addon.dyson_bulk_fluid_storage_cell.port_only";

    @Test
    void bulkItemAndFluidTooltipsDescribeNativeAndDysonIo() throws IOException {
        assertSupportsBothPorts("zh_cn", "戴森 I/O", "原生 ME I/O");
        assertSupportsBothPorts("en_us", "Dyson", "native ME I/O");
        assertSupportsBothPorts("ja_jp", "ダイソンI/O", "標準ME I/O");
        assertSupportsBothPorts("tr_tr", "Dyson", "yerel ME I/O");
    }

    private static void assertSupportsBothPorts(String locale, String firstPort, String secondPort)
            throws IOException {
        String path = "/assets/dysoncubeproject/lang/" + locale + ".json";
        var stream = DysonCellTooltipLocalizationTest.class.getResourceAsStream(path);
        assertNotNull(stream, path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject translations = JsonParser.parseReader(reader).getAsJsonObject();
            for (String key : new String[]{ITEM_TOOLTIP, FLUID_TOOLTIP}) {
                String tooltip = translations.get(key).getAsString();
                assertTrue(tooltip.contains(firstPort), locale + " " + key);
                assertTrue(tooltip.contains(secondPort), locale + " " + key);
            }
        }
    }
}
