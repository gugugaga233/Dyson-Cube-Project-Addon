package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class StarTextureManagerTest {
    @Test
    void configuredTextureOnlyWinsWhenResourceExists() {
        ResourceLocation configured = ResourceLocation.parse("example:textures/star/custom.png");

        assertEquals(configured,
                StarTextureManager.availableConfiguredTexture(configured, true));
        assertNull(StarTextureManager.availableConfiguredTexture(configured, false));
        assertNull(StarTextureManager.availableConfiguredTexture(null, true));
    }
}
