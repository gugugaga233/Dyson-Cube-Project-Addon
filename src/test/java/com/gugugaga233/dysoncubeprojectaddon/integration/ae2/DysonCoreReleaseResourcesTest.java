package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DysonCoreReleaseResourcesTest {
    @Test
    void cpuFallbackNameHasChineseAndEnglishTranslations() throws IOException {
        String key = "gui.dysoncubeproject_addon.dyson_cpu";
        var chinese = com.google.gson.JsonParser.parseString(resource(
                "assets/dysoncubeproject/lang/zh_cn.json")).getAsJsonObject();
        var english = com.google.gson.JsonParser.parseString(resource(
                "assets/dysoncubeproject/lang/en_us.json")).getAsJsonObject();

        assertEquals("戴森合成 CPU", chinese.get(key).getAsString());
        assertEquals("Dyson Crafting CPU", english.get(key).getAsString());
    }

    @Test
    void shipsBothUnitRecipesAndAlephMixinEntry() throws IOException {
        String craftingRecipe = resource(
                "data/dysoncubeproject/recipe/dyson_crafting_unit.json");
        String parallelRecipe = resource(
                "data/dysoncubeproject/recipe/dyson_parallel_unit.json");
        String mixinConfig = resource("dysoncubeproject_addon_ae2.mixins.json");

        assertTrue(craftingRecipe.contains("dyson_crafting_unit"));
        assertTrue(parallelRecipe.contains("dyson_parallel_unit"));
        assertTrue(mixinConfig.contains("\"required\": false"));
        assertTrue(mixinConfig.contains("CraftingCPUClusterMixin"));
        assertTrue(mixinConfig.contains("DysonCPUSelectionListMixin"));
        assertTrue(mixinConfig.contains("DysonCPUInfoBarMetricMixin"));
    }

    @Test
    void customAmountsDoNotInjectIntoNativeOrThirdPartyTerminalRendering() throws IOException {
        var configuration = com.google.gson.JsonParser.parseString(resource(
                "dysoncubeproject_addon_ae2.mixins.json")).getAsJsonObject();
        var sharedMixins = configuration.getAsJsonArray("mixins");
        var clientMixins = configuration.getAsJsonArray("client");

        assertFalse(sharedMixins.asList().stream().anyMatch(entry ->
                entry.getAsString().equals("MEStorageMenuExactAmountMixin")));
        assertFalse(clientMixins.asList().stream().anyMatch(entry ->
                entry.getAsString().equals("MEStorageScreenExactAmountMixin")));
        assertTrue(clientMixins.asList().stream().anyMatch(entry ->
                entry.getAsString().equals("DysonCPUSelectionListMixin")));
    }

    private static String resource(String path) throws IOException {
        try (InputStream stream = DysonCoreReleaseResourcesTest.class
                .getClassLoader().getResourceAsStream(path)) {
            assertTrue(stream != null, "missing packaged resource: " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
