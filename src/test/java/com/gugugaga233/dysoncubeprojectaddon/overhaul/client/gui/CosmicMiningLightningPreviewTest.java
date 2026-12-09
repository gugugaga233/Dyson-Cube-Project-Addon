package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.util.List;
import org.junit.jupiter.api.Test;

class CosmicMiningLightningPreviewTest {
    @Test
    void decodesSeparateLightningTypesWithoutUsingItemOrFluidRegistries() {
        CosmicMiningLightningPreview preview = CosmicMiningLightningPreview.parse(
                "ae2lt:high_voltage_lightning;ae2lt:extreme_high_voltage_lightning",
                "ae2lt:high_voltage_lightning,1E(1E11);ae2lt:extreme_high_voltage_lightning,2E100");

        assertEquals(List.of(PlanetaryLightningResource.HIGH_VOLTAGE,
                PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE), preview.resources());
        assertEquals("1E(1E11)", preview.stored(PlanetaryLightningResource.HIGH_VOLTAGE));
        assertEquals("2E100", preview.stored(PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE));
        assertThrows(UnsupportedOperationException.class, preview.resources()::clear);
        assertThrows(UnsupportedOperationException.class, preview.inventory()::clear);
    }

    @Test
    void ignoresUnknownResourcesAndDeduplicatesValidIds() {
        CosmicMiningLightningPreview preview = CosmicMiningLightningPreview.parse(
                "minecraft:water;ae2lt:high_voltage_lightning;bad id; ae2lt:high_voltage_lightning ",
                "minecraft:water,100;ae2lt:high_voltage_lightning,;ae2lt:extreme_high_voltage_lightning");

        assertEquals(List.of(PlanetaryLightningResource.HIGH_VOLTAGE), preview.resources());
        assertTrue(preview.inventory().isEmpty());
        assertEquals("0", preview.stored(PlanetaryLightningResource.HIGH_VOLTAGE));
    }

    @Test
    void unifiedItemRulesIncludeCurrentResourcesAndRetainedBalancesAfterSwitchingPlanet() {
        var high = PlanetaryLightningResource.HIGH_VOLTAGE;
        var extreme = PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE;
        var preview = CosmicMiningLightningPreview.parse(high.id().toString(),
                high.id() + ",0;" + extreme.id() + ",2E100");
        assertEquals(List.of(high.id(), extreme.id()), preview.itemRuleIds("0"));
        var switched = CosmicMiningLightningPreview.parse("", extreme.id() + ",2E100");
        assertEquals(List.of(extreme.id()), switched.itemRuleIds("0"));
        assertEquals(List.of(high.id(), extreme.id()),
                CosmicMiningLightningPreview.parse("", "").itemRuleIds("17"));
        assertTrue(CosmicMiningLightningPreview.parse("", "").itemRuleIds("0").isEmpty());
        assertThrows(UnsupportedOperationException.class, preview.itemRuleIds("0")::clear);
    }

    @Test
    void aNewEmptyPlanetClearsPreviewButRetainsServerReportedCachedLightning() {
        CosmicMiningLightningPreview empty = CosmicMiningLightningPreview.parse(null, null);
        assertTrue(empty.resources().isEmpty());
        assertTrue(empty.inventory().isEmpty());
        CosmicMiningLightningPreview switchedPlanet = CosmicMiningLightningPreview.parse("",
                "ae2lt:high_voltage_lightning,25");

        assertTrue(switchedPlanet.resources().isEmpty());
        assertEquals("25", switchedPlanet.stored(PlanetaryLightningResource.HIGH_VOLTAGE));
    }
}
