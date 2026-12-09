package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

final class OreProcessingSmeltSettingsTest {
    private static final ResourceLocation IRON = new ResourceLocation("minecraft", "raw_iron");
    private static final ResourceLocation GOLD = new ResourceLocation("minecraft", "raw_gold");

    @Test
    void sharedConfigurationPreservesPerItemCountsAndDoesNotMutateOnInvalidLimits() {
        OreProcessingSmeltSettings settings = new OreProcessingSmeltSettings();
        BigNumber available = BigNumber.valueOf(100);
        assertTrue(settings.quote(IRON, available).isZero());
        assertTrue(settings.configure(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.LIMITED, "1.2e1"));
        settings.recordProcessed(IRON, BigNumber.valueOf(10));
        assertFalse(settings.configure(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.LIMITED, "1e999999999"));
        assertFalse(settings.configure(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.LIMITED, "1.5"));

        OreProcessingSmeltSettings restored = new OreProcessingSmeltSettings();
        restored.load(settings.save());
        assertEquals(0, BigNumber.valueOf(2).compareTo(restored.quote(IRON, available)));
        assertEquals(0, BigNumber.valueOf(12).compareTo(restored.quote(GOLD, available)));
        assertTrue(restored.configure(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.ALL, ""));
        assertEquals(0, available.compareTo(restored.quote(IRON, available)));
        assertTrue(restored.configure(List.of(IRON), OreProcessingSmeltSettings.Mode.OFF, ""));
        assertTrue(restored.quote(IRON, available).isZero());
        assertTrue(restored.reset(IRON));
        assertEquals("OFF,,0", restored.describe(IRON));
    }
}
