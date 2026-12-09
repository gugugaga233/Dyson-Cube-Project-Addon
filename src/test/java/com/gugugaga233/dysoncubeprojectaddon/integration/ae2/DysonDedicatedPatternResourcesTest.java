package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.junit.jupiter.api.Test;

class DysonDedicatedPatternResourcesTest {
    @Test
    void providerAndTerminalHaveRealCraftingRecipesWithOptionalAeCondition() throws Exception {
        for (String[] entry : List.of(
                new String[]{"dysoncubeproject_addon", "dyson_pattern_provider"},
                new String[]{"dysoncubeproject", "dyson_pattern_encoding_terminal"})) {
            var recipe = resource("data/" + entry[0] + "/recipe/" + entry[1] + ".json");
            assertEquals("minecraft:crafting_shaped", recipe.get("type").getAsString());
            assertEquals(entry[0] + ":" + entry[1], recipe.getAsJsonObject("result").get("id").getAsString());
            assertTrue(recipe.getAsJsonArray("neoforge:conditions").asList().stream().anyMatch(value ->
                    value.getAsJsonObject().get("type").getAsString().equals("neoforge:mod_loaded")
                            && value.getAsJsonObject().get("modid").getAsString().equals("ae2")));
            assertEquals("dysoncubeproject:solar_sail", recipe.getAsJsonObject("key")
                    .getAsJsonObject("S").get("item").getAsString());
        }
    }

    @Test
    void providerHasAllDirectionsToolTagAndCorrectSelfDrop() throws Exception {
        var states = resource("assets/dysoncubeproject_addon/blockstates/dyson_pattern_provider.json");
        for (String direction : List.of("all", "down", "up", "north", "south", "east", "west")) {
            assertTrue(states.getAsJsonObject("variants").has("push_direction=" + direction));
        }
        var drops = resource("data/dysoncubeproject_addon/loot_table/blocks/dyson_pattern_provider.json");
        assertEquals("dysoncubeproject_addon:dyson_pattern_provider", drops.getAsJsonArray("pools")
                .get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject()
                .get("name").getAsString());
        assertTrue(resource("data/minecraft/tags/block/mineable/pickaxe.json").getAsJsonArray("values")
                .asList().stream().anyMatch(value -> value.getAsString()
                        .equals("dysoncubeproject_addon:dyson_pattern_provider")));
    }

    @Test
    void newItemsAndTerminalModelsHaveLocalizedNamesAndNarrowMixinWiring() throws Exception {
        for (String language : List.of("en_us", "zh_cn")) {
            var text = resource("assets/dysoncubeproject/lang/" + language + ".json");
            for (String key : List.of("item.dysoncubeproject.dyson_pattern",
                    "item.dysoncubeproject.dyson_pattern_encoding_terminal",
                    "block.dysoncubeproject_addon.dyson_pattern_provider",
                    "gui.dysoncubeproject_addon.dyson_pattern.invalid_recipe")) {
                assertFalse(text.get(key).getAsString().isBlank());
            }
        }
        assertTrue(resource("assets/dysoncubeproject/models/item/dyson_pattern.json").has("textures"));
        assertEquals("ae2:item/pattern_encoding_terminal", resource(
                "assets/dysoncubeproject/models/item/dyson_pattern_encoding_terminal.json")
                .get("parent").getAsString());
        var mixins = resource("dysoncubeproject_addon_ae2.mixins.json");
        for (String entry : List.of("AppEngSlotAccessor", "DysonPatternProviderAccessor",
                "DysonPatternSlotMixin", "DysonPatternInventoryMixin")) {
            assertTrue(mixins.getAsJsonArray("mixins").asList().stream()
                    .anyMatch(value -> value.getAsString().equals(entry)));
        }
        assertTrue(mixins.getAsJsonArray("client").asList().stream()
                .anyMatch(value -> value.getAsString().equals("DysonPatternScreenAccessor")));
    }

    private static JsonObject resource(String path) throws IOException {
        try (var input = DysonDedicatedPatternResourcesTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(input, path);
            return JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
