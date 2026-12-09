package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class PlanetaryLightningResourceTest {
    @Test
    void everyBuiltInGasGiantListsBothNativeLightningResourcesSeparatelyFromItemsAndFluids() {
        List<PlanetaryLightningResource> resources = List.of(PlanetaryLightningResource.values());
        for (PlanetType type : PlanetType.values()) {
            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(type);
            assertEquals(type.category() == PlanetType.Category.GAS_GIANT ? resources : List.of(),
                    preview.lightning(), type.id());
            for (PlanetaryLightningResource resource : resources) {
                assertFalse(preview.items().contains(resource.id()), type.id());
                assertFalse(preview.fluids().contains(resource.id()), type.id());
            }
        }
    }

    @Test
    void resourceEligibilityUsesConfiguredCategoryInsteadOfTemplateOrPlanetName() {
        PlanetDefinition customGas = PlanetDefinitionRegistry.parse(
                "custom_gas|Custom Gas|GAS_GIANT|silicate|250|750|125|test:textures/gas.png");
        PlanetDefinition customRock = PlanetDefinitionRegistry.parse(
                "custom_rock|Custom Rock|ROCKY|hot_jupiter|250|750|125|test:textures/rock.png");

        assertEquals(List.of(PlanetaryLightningResource.values()),
                PlanetaryResource.lightningResources(customGas.category()));
        assertTrue(PlanetaryResource.lightningResources(customRock.category()).isEmpty());
        assertTrue(PlanetaryResource.lightningResources(null).isEmpty());
    }

    @Test
    void resourceIdsMatchAe2ltNativeKeysWithoutInventingItemOrFluidRegistrations() {
        assertEquals(ResourceLocation.parse("ae2lt:high_voltage_lightning"),
                PlanetaryLightningResource.HIGH_VOLTAGE.id());
        assertEquals(ResourceLocation.parse("ae2lt:extreme_high_voltage_lightning"),
                PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE.id());
        assertEquals("high_voltage", PlanetaryLightningResource.HIGH_VOLTAGE.serializedName());
        assertEquals("extreme_high_voltage", PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE.serializedName());
    }
}
