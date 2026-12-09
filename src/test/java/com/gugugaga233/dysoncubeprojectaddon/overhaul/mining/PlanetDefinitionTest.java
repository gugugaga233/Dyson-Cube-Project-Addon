package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;

class PlanetDefinitionTest {
    @Test
    void parsesCustomPlanetMetadata() {
        PlanetDefinition definition = PlanetDefinitionRegistry.parse(
                "red_moon|红月|ROCKY|iron_planet|250|750|125|example:textures/planet/red_moon.png");

        assertEquals("red_moon", definition.id());
        assertEquals("红月", definition.displayName());
        assertEquals(PlanetType.IRON_PLANET, definition.baseType());
        assertEquals(250, definition.minMilliEarthMass());
        assertEquals(750, definition.maxMilliEarthMass());
        assertEquals(125, definition.abundanceBasisPoints());
        assertEquals(ResourceLocation.parse("example:textures/planet/red_moon.png"), definition.texture());
    }

    @Test
    void rejectsInvalidPlanetRangesAndUnknownTemplates() {
        assertThrows(IllegalArgumentException.class, () -> PlanetDefinitionRegistry.parse(
                "bad|Bad|ROCKY|iron_planet|750|250|125|example:textures/planet/bad.png"));
        assertThrows(IllegalArgumentException.class, () -> PlanetDefinitionRegistry.parse(
                "bad|Bad|ROCKY|not_a_planet|250|750|125|example:textures/planet/bad.png"));
        assertThrows(IllegalArgumentException.class, () -> PlanetDefinitionRegistry.parse(
                "bad|Bad|ROCKY|iron_planet|250|750|125|not-a-resource-location"));
    }

    @Test
    void firstConfiguredDefinitionCanOverrideBuiltInAndDuplicateIdsAreIgnored() {
        var definitions = PlanetDefinitionRegistry.buildDefinitions(List.of(
                "iron_planet|Custom Iron|ROCKY|carbon|250|750|125|example:textures/planet/iron.png",
                "iron_planet|Ignored Duplicate|ROCKY|silicate|100|200|50|example:textures/planet/duplicate.png"));

        assertEquals("Custom Iron", definitions.get("iron_planet").displayName());
        assertEquals(PlanetType.CARBON, definitions.get("iron_planet").baseType());
    }

    @Test
    void configurationValidatorRejectsInvalidDefinitions() {
        assertEquals(true, com.gugugaga233.dysoncubeprojectaddon.DCPConfig.isValidCustomPlanet(
                "red_moon|Red Moon|ROCKY|iron_planet|250|750|125|example:textures/planet/red_moon.png"));
        assertEquals(false, com.gugugaga233.dysoncubeprojectaddon.DCPConfig.isValidCustomPlanet(
                "red_moon|Red Moon|ROCKY|unknown|250|750|125|example:textures/planet/red_moon.png"));
    }

    @Test
    void configuredMassRangeAppliesToSinglePlanetTargetsAndSurvivesSaveLoad() {
        PlanetDefinition definition = PlanetDefinitionRegistry.parse(
                "red_moon|Red Moon|ROCKY|iron_planet|250|250|125|example:textures/planet/red_moon.png");
        MiningTargetData target = MiningTargetData.create(
                definition, 42L, MiningStarTier.SINGLE_PLANET);

        assertEquals(new BigDecimal("1.49305E24"), target.initialMassKg());
        assertEquals("Red Moon", MiningTargetData.load(target.save()).definition().displayName());
        assertEquals(definition.texture(), MiningTargetData.load(target.save()).definition().texture());
    }
}
