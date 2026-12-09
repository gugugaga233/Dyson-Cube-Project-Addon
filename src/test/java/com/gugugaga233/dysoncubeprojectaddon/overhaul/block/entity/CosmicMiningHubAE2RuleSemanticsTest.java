package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class CosmicMiningHubAE2RuleSemanticsTest {
    @Test
    void bothLightningTiersParticipateInUnifiedMinedItemSettingsRatherThanFluidSettings() {
        ResourceLocation high = PlanetaryLightningResource.HIGH_VOLTAGE.id();
        ResourceLocation extreme = PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE.id();
        var targets = CosmicMiningHubBlockEntity.ae2RuleTargets(false,
                List.of(high, extreme), List.of(high), List.of(), List.of(), List.of());
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configureAll(targets, true, "17"));
        assertEquals(Set.of(high, extreme), Set.copyOf(
                targets.get(OreProcessingExportSettings.Kind.MINED_ITEM)));
        assertFalse(targets.containsKey(OreProcessingExportSettings.Kind.FLUID));
        for (ResourceLocation id : List.of(high, extreme)) {
            assertEquals(17L, settings.quote(id, OreProcessingExportSettings.Kind.MINED_ITEM, 30L));
        }
    }

    @Test
    void applyAllItemsUsesOneRuleValuesAcrossMinedAndProcessedItems() {
        ResourceLocation minedPreview = ResourceLocation.parse("test:mined_preview");
        ResourceLocation minedStored = ResourceLocation.parse("test:mined_stored");
        ResourceLocation processed = ResourceLocation.parse("test:processed");
        ResourceLocation fluid = ResourceLocation.parse("test:fluid");
        var targets = CosmicMiningHubBlockEntity.ae2RuleTargets(false,
                List.of(minedPreview), List.of(minedStored), List.of(), List.of(), List.of(processed));
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(fluid, OreProcessingExportSettings.Kind.FLUID, false, "7");

        assertEquals(Set.of(minedPreview, minedStored), Set.copyOf(
                targets.get(OreProcessingExportSettings.Kind.MINED_ITEM)));
        assertEquals(Set.of(processed), Set.copyOf(
                targets.get(OreProcessingExportSettings.Kind.PROCESSED_ITEM)));
        assertFalse(targets.containsKey(OreProcessingExportSettings.Kind.FLUID));
        assertTrue(settings.configureAll(targets, true, "41"));
        for (ResourceLocation id : targets.get(OreProcessingExportSettings.Kind.MINED_ITEM)) {
            assertTrue(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(id).enabled());
            assertEquals("41", settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(id).limitText());
        }
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .get(processed).enabled());
        assertEquals("41", settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .get(processed).limitText());
        assertFalse(settings.rules(OreProcessingExportSettings.Kind.FLUID).get(fluid).enabled());
        assertEquals("7", settings.rules(OreProcessingExportSettings.Kind.FLUID).get(fluid).limitText());
    }

    @Test
    void applyAllFluidsLeavesBothItemRuleGroupsUnchanged() {
        ResourceLocation mined = ResourceLocation.parse("test:mined");
        ResourceLocation processed = ResourceLocation.parse("test:processed");
        ResourceLocation fluid = ResourceLocation.parse("test:fluid");
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(mined, OreProcessingExportSettings.Kind.MINED_ITEM, true, "5");
        settings.configure(processed, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "5");
        var targets = CosmicMiningHubBlockEntity.ae2RuleTargets(true,
                List.of(), List.of(), List.of(fluid), List.of(), List.of());

        assertEquals(Set.of(OreProcessingExportSettings.Kind.FLUID), targets.keySet());
        assertTrue(settings.configureAll(targets, false, "9"));
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(mined).enabled());
        assertEquals("5", settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(mined).limitText());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .get(processed).enabled());
        assertEquals("5", settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .get(processed).limitText());
        assertFalse(settings.rules(OreProcessingExportSettings.Kind.FLUID).get(fluid).enabled());
        assertEquals("9", settings.rules(OreProcessingExportSettings.Kind.FLUID).get(fluid).limitText());
    }
}
