package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.ReplaceBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

class PlanetaryResourceTest {
    @Test
    void silicatePreviewContainsStoneAndNoFluids() {
        PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(PlanetType.SILICATE);

        assertTrue(preview.items().contains(BuiltInRegistries.ITEM.getKey(Items.STONE)));
        assertTrue(preview.fluids().isEmpty());
    }

    @Test
    void fluidPlanetsExposeTheirFluidResources() {
        PlanetaryResource.ResourcePreview lava = PlanetaryResource.preview(PlanetType.LAVA_PLANET);
        PlanetaryResource.ResourcePreview ocean = PlanetaryResource.preview(PlanetType.OCEAN_PLANET);

        assertTrue(lava.fluids().contains(BuiltInRegistries.FLUID.getKey(Fluids.LAVA)));
        assertTrue(ocean.fluids().contains(BuiltInRegistries.FLUID.getKey(Fluids.WATER)));
    }

    @Test
    void orePoolsAreScopedToPlanetResourceColors() {
        PlanetaryResource.ResourcePreview carbon = PlanetaryResource.preview(PlanetType.CARBON);
        PlanetaryResource.ResourcePreview iron = PlanetaryResource.preview(PlanetType.IRON_PLANET);
        PlanetaryResource.ResourcePreview lava = PlanetaryResource.preview(PlanetType.LAVA_PLANET);
        PlanetaryResource.ResourcePreview desert = PlanetaryResource.preview(PlanetType.DESERT_PLANET);

        assertTrue(carbon.items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE)));
        assertTrue(carbon.items().contains(BuiltInRegistries.ITEM.getKey(Items.LAPIS_ORE)));
        assertFalse(carbon.items().contains(BuiltInRegistries.ITEM.getKey(Items.IRON_ORE)));
        assertFalse(carbon.items().contains(BuiltInRegistries.ITEM.getKey(Items.REDSTONE_ORE)));

        assertTrue(iron.items().contains(BuiltInRegistries.ITEM.getKey(Items.IRON_ORE)));
        assertFalse(iron.items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE)));
        assertFalse(iron.items().contains(BuiltInRegistries.ITEM.getKey(Items.REDSTONE_ORE)));

        assertTrue(lava.items().contains(BuiltInRegistries.ITEM.getKey(Items.REDSTONE_ORE)));
        assertFalse(lava.items().contains(BuiltInRegistries.ITEM.getKey(Items.IRON_ORE)));
        assertFalse(lava.items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE)));

        assertTrue(desert.items().contains(BuiltInRegistries.ITEM.getKey(Items.GOLD_ORE)));
        assertFalse(desert.items().contains(BuiltInRegistries.ITEM.getKey(Items.REDSTONE_ORE)));
        assertFalse(desert.items().contains(BuiltInRegistries.ITEM.getKey(Items.IRON_ORE)));
    }

    @Test
    void rockyTemplatesWithoutExplicitOresDiscoverMatchingNaturalMinerals() {
        for (PlanetType type : List.of(PlanetType.SILICATE, PlanetType.OCEAN_PLANET,
                PlanetType.ICE_PLANET)) {
            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(type);
            assertTrue(preview.items().stream().map(BuiltInRegistries.ITEM::get)
                    .filter(java.util.Objects::nonNull)
                    .map(PlanetaryResource::oreColor).filter(java.util.Objects::nonNull)
                    .anyMatch(PlanetaryResource.oreColors(type)::contains),
                    () -> type + " should include naturally generated ores matching its mineral colors");
        }

        assertFalse(PlanetaryResource.oreColors(PlanetType.SILICATE)
                .contains(PlanetaryResource.MineralColor.BLUE));
        assertTrue(PlanetaryResource.oreColors(PlanetType.OCEAN_PLANET)
                .contains(PlanetaryResource.MineralColor.BLUE));
        assertTrue(PlanetaryResource.oreColors(PlanetType.ICE_PLANET)
                .contains(PlanetaryResource.MineralColor.CLEAR));
    }

    @Test
    void defaultCandidatesAreNaturalResourceBlockItemsRatherThanProcessedMaterials() {
        PlanetaryResource.ResourcePreview iron = PlanetaryResource.preview(PlanetType.IRON_PLANET);
        PlanetaryResource.ResourcePreview carbon = PlanetaryResource.preview(PlanetType.CARBON);

        assertTrue(iron.items().contains(BuiltInRegistries.ITEM.getKey(Blocks.IRON_ORE.asItem())));
        assertTrue(iron.items().contains(BuiltInRegistries.ITEM.getKey(Blocks.ANCIENT_DEBRIS.asItem())));
        assertFalse(iron.items().contains(BuiltInRegistries.ITEM.getKey(Items.RAW_IRON)));
        assertFalse(iron.items().contains(BuiltInRegistries.ITEM.getKey(Items.IRON_INGOT)));
        assertFalse(carbon.items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND)));
        assertFalse(carbon.items().contains(BuiltInRegistries.ITEM.getKey(Items.AMETHYST_SHARD)));
    }

    @Test
    void naturalOreFeatureTargetsSupplyBlockFormsAsResourceCandidates() {
        ConfiguredFeature<?, ?> feature = new ConfiguredFeature<>(Feature.ORE,
                new OreConfiguration(new BlockMatchTest(Blocks.STONE),
                        Blocks.DIAMOND_ORE.defaultBlockState(), 4));

        Set<Block> generatedBlocks = PlanetaryResource.resourceBlocksFromFeatures(Set.of(feature));

        assertTrue(generatedBlocks.contains(Blocks.DIAMOND_ORE));
        assertFalse(generatedBlocks.contains(Blocks.AMETHYST_BLOCK));
        assertEquals(BuiltInRegistries.ITEM.getKey(Blocks.DIAMOND_ORE.asItem()),
                BuiltInRegistries.ITEM.getKey(generatedBlocks.stream()
                        .filter(block -> block == Blocks.DIAMOND_ORE)
                        .findFirst().orElseThrow().asItem()));
    }

    @Test
    void worldgenScanningRejectsNonResourcesAndKeepsNaturalResourceBlockForms() {
        var replacement = new ConfiguredFeature<>(Feature.REPLACE_SINGLE_BLOCK,
                new ReplaceBlockConfiguration(Blocks.STONE.defaultBlockState(),
                        Blocks.GOLD_ORE.defaultBlockState()));
        var crystal = new ConfiguredFeature<>(Feature.SIMPLE_BLOCK,
                new SimpleBlockConfiguration(BlockStateProvider.simple(Blocks.AMETHYST_BLOCK)));
        var decoration = new ConfiguredFeature<>(Feature.SIMPLE_BLOCK,
                new SimpleBlockConfiguration(BlockStateProvider.simple(Blocks.CRAFTING_TABLE)));

        Set<Block> generated = PlanetaryResource.resourceBlocksFromFeatures(
                Set.of(replacement, crystal, decoration));

        assertTrue(generated.contains(Blocks.GOLD_ORE));
        assertTrue(generated.contains(Blocks.AMETHYST_BLOCK));
        assertFalse(generated.contains(Blocks.CRAFTING_TABLE));
    }

    @Test
    void naturallyGeneratedRawMaterialBlocksAreKeptWithoutAdmittingUnminedStorageBlocks() {
        var deposit = new ConfiguredFeature<>(Feature.ORE,
                new OreConfiguration(new BlockMatchTest(Blocks.STONE),
                        Blocks.RAW_IRON_BLOCK.defaultBlockState(), 4));

        Set<Block> generated = PlanetaryResource.resourceBlocksFromFeatures(Set.of(deposit));

        assertEquals(Set.of(Blocks.RAW_IRON_BLOCK), generated);
        assertTrue(PlanetaryResource.isMineralResourcePath("raw_nickel_block"));
        assertFalse(PlanetaryResource.isAllowedDefaultItem(Items.RAW_IRON_BLOCK,
                PlanetaryResource.oreColors(PlanetType.SILICATE), Set.of()));
        assertFalse(PlanetaryResource.isMineralResourcePath("raw_beef"));
    }

    @Test
    void mineralNamesAndBlockFormsAloneDoNotMakeANaturalResource() {
        Set<PlanetaryResource.MineralColor> colors =
                PlanetaryResource.oreColors(PlanetType.SYMBIOTIC);

        assertFalse(PlanetaryResource.isAllowedDefaultItem(Items.DIAMOND, colors, Set.of()));
        assertFalse(PlanetaryResource.isAllowedDefaultItem(Items.RAW_IRON, colors, Set.of()));
        assertFalse(PlanetaryResource.isAllowedDefaultItem(Items.AMETHYST_BLOCK, colors, Set.of()));
        assertFalse(PlanetaryResource.isAllowedDefaultItem(Items.IRON_ORE, colors, Set.of()));
        assertTrue(PlanetaryResource.isAllowedDefaultItem(Items.IRON_ORE, colors,
                Set.of(Blocks.IRON_ORE)));
        assertFalse(PlanetaryResource.isAllowedDefaultItem(Items.IRON_ORE,
                PlanetaryResource.oreColors(PlanetType.CARBON), Set.of(Blocks.IRON_ORE)));
    }

    @Test
    void oreTagsDoNotReplaceNaturalWorldGenerationEvidence() {
        assertFalse(PlanetaryResource.isWorldgenOreCandidate(
                Blocks.DIAMOND_ORE.asItem(), Set.of()));
        assertTrue(PlanetaryResource.isWorldgenOreCandidate(
                Blocks.DIAMOND_ORE.asItem(), Set.of(Blocks.DIAMOND_ORE)));
        assertFalse(PlanetaryResource.isWorldgenOreCandidate(
                Blocks.AMETHYST_CLUSTER.asItem(), Set.of(Blocks.AMETHYST_CLUSTER)));
    }

    @Test
    void naturallyGeneratedResourcesWithUnknownColorsKeepLegacyMetallicFallback() {
        assertTrue(PlanetaryResource.isAllowedNaturalResourceColor(null,
                Set.of(PlanetaryResource.MineralColor.METALLIC)));
        assertFalse(PlanetaryResource.isAllowedNaturalResourceColor(null,
                Set.of(PlanetaryResource.MineralColor.BLUE)));
        assertFalse(PlanetaryResource.isWorldgenOreCandidate(Blocks.DIAMOND_ORE.asItem(), Set.of()));
    }

    @Test
    void everyPlanetFiltersBaseAndDiscoveredMineralsByItsColorSet() {
        for (PlanetType type : PlanetType.values()) {
            Set<PlanetaryResource.MineralColor> allowedColors = PlanetaryResource.oreColors(type);
            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(type);
            for (var id : preview.items()) {
                Item item = BuiltInRegistries.ITEM.get(id);
                PlanetaryResource.MineralColor color = PlanetaryResource.oreColor(item);
                if (color != null) {
                    assertTrue(allowedColors.contains(color),
                            () -> type + " exposes " + id + " with disallowed mineral color " + color);
                }
            }
        }
    }

    @Test
    void gasGiantsKeepTheirConfiguredOresAndCompoundFluids() {
        Set<String> elementalFluids = Set.of(
                "mekanism:hydrogen", "mekanism:oxygen", "mekanism:chlorine",
                "gtceu:hydrogen", "gtceu:helium", "gtceu:oxygen", "gtceu:nitrogen");

        Map<PlanetType, Set<Item>> expectedOres = Map.of(
                PlanetType.HOT_JUPITER, Set.of(Items.IRON_ORE, Items.GOLD_ORE, Items.REDSTONE_ORE),
                PlanetType.COLD_JUPITER, Set.of(Items.IRON_ORE, Items.GOLD_ORE),
                PlanetType.SUPER_JUPITER, Set.of(Items.IRON_ORE, Items.GOLD_ORE, Items.REDSTONE_ORE));

        for (var expected : expectedOres.entrySet()) {
            PlanetType type = expected.getKey();
            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(type);
            for (Item ore : expected.getValue()) {
                assertTrue(preview.items().contains(BuiltInRegistries.ITEM.getKey(ore)),
                        () -> type + " lost configured ore " + BuiltInRegistries.ITEM.getKey(ore));
            }
            assertFalse(preview.fluids().isEmpty(), () -> type + " should expose fluid resources");
            assertTrue(preview.fluids().stream().map(Object::toString).noneMatch(elementalFluids::contains),
                    () -> type + " contains an elemental fluid");
            for (int seed = 0; seed < 20; seed++) {
                PlanetaryResource.Output output = PlanetaryResource.roll(type, new java.util.Random(seed));
                if (output.isFluid()) {
                    assertTrue(preview.fluids().contains(
                            BuiltInRegistries.FLUID.getKey(output.fluid().getFluid())));
                } else {
                    assertTrue(preview.items().contains(
                            BuiltInRegistries.ITEM.getKey(output.item().getItem())));
                }
            }
        }
    }

    @Test
    void previewsAreDeduplicatedAndNotLimitedToUiPageSize() {
        for (PlanetType type : PlanetType.values()) {
            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(type);
            assertEquals(preview.items().size(), new HashSet<>(preview.items()).size(),
                    () -> type + " contains duplicate item candidates");
            assertEquals(preview.fluids().size(), new HashSet<>(preview.fluids()).size(),
                    () -> type + " contains duplicate fluid candidates");
        }

        assertTrue(PlanetaryResource.preview(PlanetType.SYMBIOTIC).items().size() > 10,
                "The server preview must retain entries beyond the UI's default ten-item page");
    }

    @Test
    void diagnosticsRetainScannedAndColorEligibleResourcesInTheFinalPreview() {
        for (PlanetType type : PlanetType.values()) {
            PlanetaryResource.ResourceDiagnostics diagnostics =
                    PlanetaryResource.diagnostics(type.id(), null);
            Set<ResourceLocation> scanned = new HashSet<>(diagnostics.scannedWorldgenResources());
            Set<ResourceLocation> eligible = new HashSet<>(diagnostics.colorEligibleNaturalResources());

            assertEquals(PlanetaryResource.preview(type), diagnostics.finalPreview());
            assertTrue(scanned.containsAll(eligible),
                    () -> type + " has a color-eligible resource that was not worldgen-scanned");
            assertTrue(diagnostics.finalPreview().items().containsAll(eligible),
                    () -> type + " dropped a color-eligible natural resource from the final preview");
            assertEquals(diagnostics.scannedWorldgenResources().size(), scanned.size());
            assertEquals(diagnostics.colorEligibleNaturalResources().size(), eligible.size());
        }
    }

    @Test
    void recognizesAllTheModRareOresAsMetallicPlanetResources() {
        assertTrue(PlanetaryResource.isMetallicOreName("allthemodium_ore"));
        assertTrue(PlanetaryResource.isMetallicOreName("raw_vibranium_block"));
        assertTrue(PlanetaryResource.isMetallicOreName("unobtainium_ore"));
        assertFalse(PlanetaryResource.isMetallicOreName("so2_fluid"));
    }

    @Test
    void validatesPerPlanetOreConfigurationRules() {
        assertTrue(DCPConfig.isValidOreOverride("iron_planet|allthemodium:allthemodium_ore|20"));
        assertFalse(DCPConfig.isValidOreOverride("unknown_planet|mod:ore|20"));
        assertFalse(DCPConfig.isValidOreOverride("iron_planet|mod:ore|0"));
        assertFalse(DCPConfig.isValidOreOverride("iron_planet|mod:ore|1000001"));
        assertTrue(DCPConfig.isValidDisabledOre("carbon|minecraft:diamond_ore"));
        assertFalse(DCPConfig.isValidDisabledOre("carbon|not_an_id"));
        assertFalse(DCPConfig.isValidOreOverride("iron_planet|ore|20"));
        assertFalse(DCPConfig.isValidDisabledOre("carbon|:diamond_ore"));
        assertTrue(DCPConfig.isValidOreOverride("lava_planet|mekanism:sulfur_dioxide|15"));
        assertTrue(DCPConfig.isValidDisabledOre("lava_planet|mekanism:hydrogen"));
        assertTrue(DCPConfig.isValidFluidTagRule("ocean_planet|c:fluids|5"));
        assertFalse(DCPConfig.isValidFluidTagRule("ocean_planet|c:fluids|0"));
        assertFalse(DCPConfig.isValidFluidTagRule("ocean_planet|fluids|5"));
    }

    @Test
    void formulaAliasesRequireWholeChemicalTokens() {
        Set<String> sulfurDioxide = Set.of("sulfur_dioxide");
        assertTrue(PlanetaryResource.isFormulaAlias("mekanism:so2_gas", sulfurDioxide));
        assertFalse(PlanetaryResource.isFormulaAlias("mekanism:sodium", sulfurDioxide));
        assertFalse(PlanetaryResource.isFormulaAlias("mekanism:xso2x", sulfurDioxide));
    }

    @Test
    void excludesFlowingFluidTagVariantsFromResourceCandidates() {
        assertTrue(PlanetaryResource.isSourceFluidPath("sulfur_dioxide"));
        assertTrue(PlanetaryResource.isSourceFluidPath("SO2"));
        assertFalse(PlanetaryResource.isSourceFluidPath("flowing_sulfur_dioxide"));
        assertFalse(PlanetaryResource.isSourceFluidPath("sulfur_dioxide_flowing"));
    }

    @Test
    void recognizesAeAndUntaggedMineralResourceFormsWithoutMatchingMachinesOrFood() {
        assertTrue(PlanetaryResource.isMineralResourcePath("certus_quartz_crystal"));
        assertTrue(PlanetaryResource.isMineralResourcePath("fluix_crystal"));
        assertTrue(PlanetaryResource.isMineralResourcePath("sky_stone_dust"));
        assertTrue(PlanetaryResource.isMineralResourcePath("unknown_metal_ore"));
        assertFalse(PlanetaryResource.isMineralResourcePath("wireless_terminal"));
        assertFalse(PlanetaryResource.isMineralResourcePath("raw_beef"));
        assertFalse(PlanetaryResource.isMineralResourcePath("ore_processing_hub"));

        assertEquals(PlanetaryResource.MineralColor.CLEAR,
                PlanetaryResource.oreColorPath("certus_quartz_crystal"));
        assertEquals(PlanetaryResource.MineralColor.BLUE,
                PlanetaryResource.oreColorPath("fluix_crystal"));
        assertEquals(PlanetaryResource.MineralColor.DARK,
                PlanetaryResource.oreColorPath("sky_stone_dust"));
        assertEquals(PlanetaryResource.MineralColor.METALLIC,
                PlanetaryResource.oreColorPath("unknown_metal_ore"));
    }
}

