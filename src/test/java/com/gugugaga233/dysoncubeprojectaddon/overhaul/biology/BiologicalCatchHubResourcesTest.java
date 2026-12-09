package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class BiologicalCatchHubResourcesTest {
    @Test
    void blockAndItemModelsResolveToPackagedCaptureTextures() throws Exception {
        JsonObject blockstate = readJson("assets/dysoncubeproject/blockstates/biological_catch_hub.json");
        assertEquals("dysoncubeproject:block/biological_catch_hub",
                blockstate.getAsJsonObject("variants").getAsJsonObject("").get("model").getAsString());

        JsonObject blockModel = readJson("assets/dysoncubeproject/models/block/biological_catch_hub.json");
        JsonObject textures = blockModel.getAsJsonObject("textures");
        assertEquals("minecraft:block/cube_bottom_top", blockModel.get("parent").getAsString());
        for (String face : new String[]{"side", "top", "bottom"}) {
            String texture = textures.get(face).getAsString();
            assertEquals("dysoncubeproject:block/biological_catch_hub_" + face, texture);
            assertResource("assets/dysoncubeproject/textures/block/biological_catch_hub_" + face + ".png");
        }

        JsonObject itemModel = readJson("assets/dysoncubeproject/models/item/biological_catch_hub.json");
        assertEquals("dysoncubeproject:block/biological_catch_hub", itemModel.get("parent").getAsString());

        JsonObject lootTable = readJson("data/dysoncubeproject/loot_table/blocks/biological_catch_hub.json");
        var entries = lootTable.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries");
        assertEquals(1, entries.size());
        assertEquals("dysoncubeproject:biological_catch_hub",
                entries.get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test
    void captureTexturesAreOpaqueDistinctPixelArtAndDifferentFromProcessingHub() throws IOException {
        String[] faces = {"side", "top", "bottom"};
        int[][] captureFaces = new int[faces.length][];
        for (int index = 0; index < faces.length; index++) {
            BufferedImage capture = readTexture("assets/dysoncubeproject/textures/block/"
                    + "biological_catch_hub_" + faces[index] + ".png");
            assertEquals(16, capture.getWidth(), faces[index]);
            assertEquals(16, capture.getHeight(), faces[index]);
            captureFaces[index] = capture.getRGB(0, 0, 16, 16, null, 0, 16);
            assertTrue(Arrays.stream(captureFaces[index]).allMatch(pixel -> (pixel >>> 24) == 255),
                    "Solid block face must remain opaque: " + faces[index]);
            for (int previous = 0; previous < index; previous++) {
                assertFalse(Arrays.equals(captureFaces[previous], captureFaces[index]),
                        faces[previous] + " and " + faces[index] + " must have distinct artwork");
            }

            BufferedImage processing = readTexture("assets/dysoncubeproject/textures/block/"
                    + "biological_processing_hub_" + faces[index] + ".png");
            int[] processingPixels = processing.getRGB(0, 0, 16, 16, null, 0, 16);
            assertFalse(Arrays.equals(processingPixels, captureFaces[index]),
                    "Capture artwork must remain distinct from processing: " + faces[index]);
        }
    }

    private static JsonObject readJson(String path) throws Exception {
        var stream = BiologicalCatchHubResourcesTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void assertResource(String path) {
        assertTrue(BiologicalCatchHubResourcesTest.class.getClassLoader().getResource(path) != null, path);
    }

    private static BufferedImage readTexture(String path) throws IOException {
        InputStream stream = BiologicalCatchHubResourcesTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (stream) {
            BufferedImage image = ImageIO.read(stream);
            assertNotNull(image, "Invalid PNG: " + path);
            return image;
        }
    }
}
