package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class BotaniaManaPortResourcesTest {
    @Test
    void portHasBlockItemModelRecipeLootAndToolTags() throws IOException {
        JsonObject blockstate = readJson("assets/dysoncubeproject/blockstates/mana_output_port.json");
        assertEquals("dysoncubeproject:block/mana_output_port",
                blockstate.getAsJsonObject("variants").getAsJsonObject("").get("model").getAsString());
        JsonObject model = readJson("assets/dysoncubeproject/models/block/mana_output_port.json");
        for (String face : new String[]{"side", "top", "bottom"}) {
            String textureId = model.getAsJsonObject("textures").get(face).getAsString();
            String[] idParts = textureId.split(":", 2);
            String resource = "assets/" + idParts[0] + "/textures/" + idParts[1] + ".png";
            try (InputStream texture = BotaniaManaPortResourcesTest.class.getClassLoader()
                    .getResourceAsStream(resource)) {
                assertNotNull(texture, resource);
            }
        }
        assertEquals("dysoncubeproject:block/mana_output_port",
                readJson("assets/dysoncubeproject/models/item/mana_output_port.json")
                        .get("parent").getAsString());
        assertEquals("dysoncubeproject:mana_output_port",
                readJson("data/dysoncubeproject/loot_table/blocks/mana_output_port.json")
                        .getAsJsonArray("pools").get(0).getAsJsonObject()
                        .getAsJsonArray("entries").get(0).getAsJsonObject().get("name").getAsString());
        JsonObject recipe = readJson("data/dysoncubeproject/recipe/mana_output_port.json");
        assertEquals("dysoncubeproject:mana_output_port",
                recipe.getAsJsonObject("result").get("id").getAsString());
        JsonObject advancement = readJson(
                "data/dysoncubeproject/advancement/recipes/misc/mana_output_port.json");
        assertEquals("dysoncubeproject:mana_output_port",
                advancement.getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString());
        assertTagContains("data/minecraft/tags/block/mineable/pickaxe.json", "dysoncubeproject:mana_output_port");
        assertTagContains("data/minecraft/tags/block/needs_iron_tool.json", "dysoncubeproject:mana_output_port");
    }

    @Test
    void allSupportedLocalesNameThePortAndExplainItsStatus() throws IOException {
        for (String locale : new String[]{"zh_cn", "en_us", "ja_jp", "tr_tr"}) {
            JsonObject language = readJson("assets/dysoncubeproject/lang/" + locale + ".json");
            assertTrue(language.has("block.dysoncubeproject.mana_output_port"), locale);
            assertTrue(language.has("item.dysoncubeproject.mana_output_port"), locale);
            assertTrue(language.has("message.dysoncubeproject.mana_output_port.connected"), locale);
            assertTrue(language.has("message.dysoncubeproject.mana_output_port.disconnected"), locale);
        }
    }

    private static void assertTagContains(String resource, String id) throws IOException {
        JsonArray values = readJson(resource).getAsJsonArray("values");
        assertTrue(values.asList().stream().anyMatch(value -> id.equals(value.getAsString())), resource);
    }

    private static JsonObject readJson(String path) throws IOException {
        InputStream stream = BotaniaManaPortResourcesTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
