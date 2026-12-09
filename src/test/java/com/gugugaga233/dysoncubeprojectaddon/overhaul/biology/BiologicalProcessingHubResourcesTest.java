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

class BiologicalProcessingHubResourcesTest {
    @Test
    void blockAndItemModelsUseDedicatedProcessingTextures() throws Exception {
        JsonObject blockstate = readJson("assets/dysoncubeproject/blockstates/biological_processing_hub.json");
        assertEquals("dysoncubeproject:block/biological_processing_hub",
                blockstate.getAsJsonObject("variants").getAsJsonObject("").get("model").getAsString());

        JsonObject blockModel = readJson("assets/dysoncubeproject/models/block/biological_processing_hub.json");
        assertEquals("minecraft:block/cube_bottom_top", blockModel.get("parent").getAsString());
        JsonObject textures = blockModel.getAsJsonObject("textures");
        for (String face : new String[]{"side", "top", "bottom"}) {
            String textureId = "dysoncubeproject:block/biological_processing_hub_" + face;
            assertEquals(textureId, textures.get(face).getAsString());
        }

        JsonObject itemModel = readJson("assets/dysoncubeproject/models/item/biological_processing_hub.json");
        assertEquals("dysoncubeproject:block/biological_processing_hub", itemModel.get("parent").getAsString());
    }

    @Test
    void texturesAreOpaquePixelArtDistinctFromMiningAndCaptureHubs() throws IOException {
        for (String face : new String[]{"side", "top", "bottom"}) {
            BufferedImage processing = readTexture("assets/dysoncubeproject/textures/block/"
                    + "biological_processing_hub_" + face + ".png");
            assertEquals(16, processing.getWidth(), face);
            assertEquals(16, processing.getHeight(), face);
            int[] processingPixels = processing.getRGB(0, 0, 16, 16, null, 0, 16);
            assertTrue(Arrays.stream(processingPixels).allMatch(pixel -> (pixel >>> 24) == 255),
                    "Solid block face must remain fully opaque: " + face);
            for (String otherHub : new String[]{"ore_processing_hub", "biological_catch_hub"}) {
                BufferedImage other = readTexture("assets/dysoncubeproject/textures/block/"
                        + otherHub + "_" + face + ".png");
                int[] otherPixels = other.getRGB(0, 0, other.getWidth(), other.getHeight(), null, 0,
                        other.getWidth());
                assertFalse(Arrays.equals(processingPixels, otherPixels),
                        "Processing texture must not reuse " + otherHub + " art: " + face);
            }
        }
    }

    @Test
    void topSideAndBottomUseDifferentArtwork() throws IOException {
        String[] faces = {"side", "top", "bottom"};
        int[][] facePixels = new int[faces.length][];
        for (int index = 0; index < faces.length; index++) {
            BufferedImage texture = readTexture("assets/dysoncubeproject/textures/block/"
                    + "biological_processing_hub_" + faces[index] + ".png");
            facePixels[index] = texture.getRGB(0, 0, texture.getWidth(), texture.getHeight(), null, 0,
                    texture.getWidth());
            for (int previous = 0; previous < index; previous++) {
                assertFalse(Arrays.equals(facePixels[previous], facePixels[index]),
                        faces[previous] + " and " + faces[index] + " must use different artwork");
            }
        }
    }

    private static JsonObject readJson(String path) throws IOException {
        InputStream stream = BiologicalProcessingHubResourcesTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static BufferedImage readTexture(String path) throws IOException {
        InputStream stream = BiologicalProcessingHubResourcesTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (stream) {
            BufferedImage image = ImageIO.read(stream);
            assertNotNull(image, "Invalid PNG: " + path);
            return image;
        }
    }
}
