package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.WeightedPlacedFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomBooleanFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import org.junit.jupiter.api.Test;

class NaturalResourceSelectorTraversalTest {
    @Test
    void booleanAndSimpleSelectorsKeepAllReachableAlternativesWithoutExecutingWorldFilters() {
        PlacedFeature iron = ore(Blocks.IRON_ORE);
        PlacedFeature copper = ore(Blocks.COPPER_ORE);
        for (ConfiguredFeature<?, ?> selector : List.of(
                new ConfiguredFeature<>(Feature.RANDOM_BOOLEAN_SELECTOR,
                        new RandomBooleanFeatureConfiguration(Holder.direct(iron), Holder.direct(copper))),
                new ConfiguredFeature<>(Feature.SIMPLE_RANDOM_SELECTOR,
                        new SimpleRandomFeatureConfiguration(HolderSet.direct(Holder.direct(iron), Holder.direct(copper)))))) {
            assertEquals(Set.of(Blocks.IRON_ORE, Blocks.COPPER_ORE),
                    PlanetaryResource.resourceBlocksFromFeatures(List.of(selector)));
        }
    }

    @Test
    void zeroChanceAndBranchesAfterACertainChoiceAreNotNaturalSources() {
        PlacedFeature iron = ore(Blocks.IRON_ORE);
        PlacedFeature copper = ore(Blocks.COPPER_ORE);
        PlacedFeature gold = ore(Blocks.GOLD_ORE);
        var selector = new ConfiguredFeature<>(Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(List.of(
                new WeightedPlacedFeature(Holder.direct(gold), 0),
                new WeightedPlacedFeature(Holder.direct(iron), 1),
                new WeightedPlacedFeature(Holder.direct(copper), 0.5F)), Holder.direct(gold)));

        assertEquals(Set.of(Blocks.IRON_ORE), PlanetaryResource.resourceBlocksFromFeatures(List.of(selector)));
    }

    @Test
    void fractionalChoicesAndTheirDefaultRemainPossibleSources() {
        var selector = new ConfiguredFeature<>(Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(List.of(
                new WeightedPlacedFeature(Holder.direct(ore(Blocks.IRON_ORE)), 0.25F),
                new WeightedPlacedFeature(Holder.direct(ore(Blocks.COPPER_ORE)), 0.5F)),
                Holder.direct(ore(Blocks.GOLD_ORE))));

        assertEquals(Set.of(Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE),
                PlanetaryResource.resourceBlocksFromFeatures(List.of(selector)));
    }

    @Test
    void deeplyNestedSelectorsDoNotUseTheJavaCallStack() {
        PlacedFeature nested = ore(Blocks.IRON_ORE);
        for (int depth = 0; depth < 2_500; depth++) {
            nested = new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.SIMPLE_RANDOM_SELECTOR,
                    new SimpleRandomFeatureConfiguration(HolderSet.direct(Holder.direct(nested))))),
                    List.of(BiomeFilter.biome()));
        }
        ConfiguredFeature<?, ?> root = nested.feature().value();

        assertDoesNotThrow(() -> assertEquals(Set.of(Blocks.IRON_ORE),
                PlanetaryResource.resourceBlocksFromFeatures(List.of(root))));
    }

    @Test
    void repeatedSelectorReferencesDoNotRecurseForeverOrHideAnIndependentLeaf() {
        List<WeightedPlacedFeature> choices = new ArrayList<>();
        var selector = new ConfiguredFeature<>(Feature.RANDOM_SELECTOR,
                new RandomFeatureConfiguration(choices, Holder.direct(ore(Blocks.IRON_ORE))));
        PlacedFeature self = new PlacedFeature(Holder.direct(selector), List.of(BiomeFilter.biome()));
        choices.add(new WeightedPlacedFeature(Holder.direct(self), 0.5F));

        assertDoesNotThrow(() -> assertEquals(Set.of(Blocks.IRON_ORE),
                PlanetaryResource.resourceBlocksFromFeatures(List.of(selector))));
    }

    @Test
    void sharedSelectorSubgraphsAreVisitedOnceRatherThanOncePerPath() {
        PlacedFeature nested = ore(Blocks.IRON_ORE);
        for (int depth = 0; depth < 28; depth++) {
            nested = new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.SIMPLE_RANDOM_SELECTOR,
                    new SimpleRandomFeatureConfiguration(HolderSet.direct(
                            Holder.direct(nested), Holder.direct(nested))))), List.of(BiomeFilter.biome()));
        }
        List<ConfiguredFeature<?, ?>> visited = new ArrayList<>();
        NaturalResourceFeatureScan scanner = new NaturalResourceFeatureScan(visited::add);
        scanner.scan(nested);
        scanner.scan(nested);

        assertEquals(29, visited.size());
        assertEquals(Set.of(Blocks.IRON_ORE),
                PlanetaryResource.resourceBlocksFromFeatures(List.of(nested.feature().value())));
    }

    private static PlacedFeature ore(Block block) {
        return new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.ORE,
                new OreConfiguration(new BlockMatchTest(Blocks.STONE), block.defaultBlockState(), 4))),
                List.of(BiomeFilter.biome()));
    }
}
