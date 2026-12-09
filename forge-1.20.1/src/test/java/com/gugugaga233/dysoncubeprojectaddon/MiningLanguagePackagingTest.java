package com.gugugaga233.dysoncubeprojectaddon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.locale.Language;
import org.junit.jupiter.api.Test;

class MiningLanguagePackagingTest {
    @Test
    void processedResourcesUseTheCompleteAuthoredLanguageTables() throws IOException {
        for (String locale : List.of("zh_cn", "en_us", "ja_jp", "tr_tr")) {
            String resource = "assets/dysoncubeproject/lang/" + locale + ".json";
            var authored = JsonParser.parseString(Files.readString(Path.of("src/main/resources").resolve(resource)));
            try (var stream = getClass().getResourceAsStream("/" + resource)) {
                assertNotNull(stream, resource);
                var packaged = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
                var missing = authored.getAsJsonObject().keySet().stream()
                        .filter(key -> !packaged.getAsJsonObject().has(key)).toList();
                assertTrue(missing.isEmpty(), () -> locale + " missing from processed resources: " + missing);
                assertEquals(authored, packaged, locale);
            }
        }
    }

    @Test
    void miningScreensHaveResolvedLabelsInEnglishAndChinese() throws IOException {
        String namespace = "gui.dysoncubeproject.";
        for (String locale : List.of("en_us", "zh_cn")) {
            var labels = new java.util.HashMap<String, String>();
            try (var stream = getClass().getResourceAsStream("/assets/dysoncubeproject/lang/" + locale + ".json")) {
                assertNotNull(stream);
                Language.loadFromJson(stream, labels::put);
            }
            for (String key : List.of("ore_processing.cell.title", "ore_processing.energy",
                    "ore_processing.replacement.status", "ore_processing.replacement.buy",
                    "ore_processing.export.smelt_settings_title", "ore_processing.export.smelt_select_item",
                    "ore_processing.export.list_help", "ore_processing.export.smelt_help",
                    "energy_source.none", "energy_source.named", "energy_source.next",
                    "cosmic_mining.ae2.open", "cosmic_mining.ore_mode.normal", "cosmic_mining.ore_mode.gregtech")) {
                String label = labels.get(namespace + key);
                assertTrue(label != null && !label.isBlank() && !label.startsWith(namespace),
                        () -> locale + " fails to resolve " + key);
            }
        }
    }
}
