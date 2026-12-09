package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class PlanetTextureManagerTest {
    private static final ResourceLocation CONFIGURED = ResourceLocation.parse("test:planet/custom");
    private static final ResourceLocation TEMPLATE = ResourceLocation.parse("test:planet/template");
    private static final ResourceLocation FALLBACK = ResourceLocation.parse("test:planet/fallback");

    @Test
    void configuredTextureWinsWhenPresent() {
        assertEquals(CONFIGURED, PlanetTextureManager.choose(
                CONFIGURED, TEMPLATE, FALLBACK, true, true));
    }

    @Test
    void missingConfiguredTextureFallsBackToTemplate() {
        assertEquals(TEMPLATE, PlanetTextureManager.choose(
                CONFIGURED, TEMPLATE, FALLBACK, false, true));
    }

    @Test
    void missingConfiguredAndTemplateUseStableFallback() {
        assertEquals(FALLBACK, PlanetTextureManager.choose(
                CONFIGURED, TEMPLATE, FALLBACK, false, false));
    }
}
