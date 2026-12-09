package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Lifecycle;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.reflect.Proxy;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;

class ModdedWorldgenResourcesTest {
    @Test
    @SuppressWarnings("unchecked")
    void installedMekanismFeatureUsesItsActualIndependentConfigurationCodec() throws Exception {
        Path jar = Path.of(System.getProperty("dcp.resourceAudit.modsDir",
                "F:/无限遗产2网吧落地解压/222/.minecraft/versions/AQS2/mods"))
                .resolve("Mekanism-1.21.1-10.7.19.85.jar");
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[]{jar.toUri().toURL()},
                getClass().getClassLoader())) {
            Class<?> oreType = Class.forName("mekanism.common.resource.ore.OreType", true, loader);
            Class<?> veinType = Class.forName("mekanism.common.resource.ore.OreType$OreVeinType", true, loader);
            Object vein = veinType.getConstructor(oreType, int.class).newInstance(oreType.getField("FLUORITE").get(null), 0);
            Class<?> floatSupplier = Class.forName("mekanism.api.functions.FloatSupplier", true, loader);
            Object discardChance = Proxy.newProxyInstance(loader, new Class<?>[]{floatSupplier},
                    (proxy, method, arguments) -> 0.0F);
            Class<?> configType = Class.forName("mekanism.common.world.ResizableOreFeatureConfig", true, loader);
            FeatureConfiguration config = (FeatureConfiguration) configType.getConstructor(
                    List.class, veinType, IntSupplier.class, floatSupplier).newInstance(List.of(
                            OreConfiguration.target(new BlockMatchTest(Blocks.STONE), Blocks.DIAMOND_ORE.defaultBlockState()),
                            OreConfiguration.target(new BlockMatchTest(Blocks.STONE), Blocks.AMETHYST_CLUSTER.defaultBlockState()),
                            OreConfiguration.target(new BlockMatchTest(Blocks.GOLD_ORE), Blocks.CRAFTING_TABLE.defaultBlockState())),
                    vein, (IntSupplier) () -> 8, discardChance);
            Feature<FeatureConfiguration> feature = (Feature<FeatureConfiguration>) Class.forName(
                    "mekanism.common.world.ResizableOreFeature", true, loader).getConstructor().newInstance();
            assertFalse(config instanceof OreConfiguration);
            Set<Block> blocks = new HashSet<>();
            PlanetaryResource.addModdedWorldgenResources(ResourceLocation.parse("mekanism:ore"),
                    new ConfiguredFeature<>(feature, config), blocks);
            assertEquals(Set.of(Blocks.DIAMOND_ORE, Blocks.AMETHYST_CLUSTER), blocks);
        }
    }

    @Test
    void mekanismCustomOreSchemaIncludesBothFluoriteTargetsWithoutItsGemOrStorageBlock() {
        String config = """
                {"ore_type":{"type":"fluorite","index":0},"targets":[
                {"state":{"Name":"mekanism:fluorite_ore"},"target":{
                "predicate_type":"minecraft:tag_match","tag":"minecraft:stone_ore_replaceables"}},
                {"state":{"Name":"mekanism:deepslate_fluorite_ore"},"target":{
                "predicate_type":"minecraft:tag_match","tag":"minecraft:deepslate_ore_replaceables"}}]}
                """;
        Set<ResourceLocation> expected = Set.of(ResourceLocation.parse("mekanism:fluorite_ore"),
                ResourceLocation.parse("mekanism:deepslate_fluorite_ore"));
        for (String type : List.of("mekanism:ore", "mekanism:ore_retrogen", "other:custom_vein")) {
            assertEquals(expected, ModdedWorldgenResources.blockIds(ResourceLocation.parse(type),
                    JsonParser.parseString(config)));
        }
    }

    @Test
    void customOreCodecReachesRegisteredResourceTargetsInsteadOfReplacementInputsOrMachines() {
        CustomOreConfig config = new CustomOreConfig(List.of(
                OreConfiguration.target(new BlockMatchTest(Blocks.STONE), Blocks.DIAMOND_ORE.defaultBlockState()),
                OreConfiguration.target(new BlockMatchTest(Blocks.STONE), Blocks.RAW_IRON_BLOCK.defaultBlockState()),
                OreConfiguration.target(new BlockMatchTest(Blocks.GOLD_ORE), Blocks.CRAFTING_TABLE.defaultBlockState()),
                OreConfiguration.target(new BlockMatchTest(Blocks.DIAMOND_ORE), Blocks.FURNACE.defaultBlockState())), 4);
        Feature<CustomOreConfig> custom = new Feature<>(CustomOreConfig.CODEC) {
            @Override
            public boolean place(FeaturePlaceContext<CustomOreConfig> context) {
                return false;
            }
        };
        Set<Block> blocks = new HashSet<>();
        PlanetaryResource.addModdedWorldgenResources(ResourceLocation.parse("test:custom_ore"),
                new ConfiguredFeature<>(custom, config), blocks);

        assertEquals(Set.of(Blocks.DIAMOND_ORE, Blocks.RAW_IRON_BLOCK), blocks);
    }

    @Test
    void genericTargetsRequireReplacementEvidenceAndDoNotSearchArbitraryNestedNames() {
        ResourceLocation feature = ResourceLocation.parse("other:feature");
        for (String config : List.of(
                "{\"targets\":[{\"state\":{\"Name\":\"minecraft:diamond_ore\"}}]}",
                "{\"targets\":[{\"target\":{},\"state\":{\"Name\":\"minecraft:diamond_ore\"}}]}",
                "{\"size\":0,\"targets\":[{\"target\":{\"predicate_type\":\"minecraft:always_true\"},"
                        + "\"state\":{\"Name\":\"minecraft:diamond_ore\"}}]}",
                "{\"palette\":[{\"Name\":\"minecraft:diamond_ore\"}],\"loot\":\"other:crystal\"}")) {
            assertTrue(ModdedWorldgenResources.blockIds(feature, JsonParser.parseString(config)).isEmpty());
        }
    }

    @Test
    void mekanismSaltDiskReadsOutputProviderWithoutReadingReplacementPredicates() {
        assertEquals(Set.of(ResourceLocation.parse("mekanism:block_salt")),
                ModdedWorldgenResources.blockIds(ResourceLocation.parse("mekanism:disk"),
                        JsonParser.parseString("""
                        {"radius":{"type":"mekanism:configurable_uniform"},"state_provider":{
                        "fallback":{"type":"minecraft:simple_state_provider", "state":{"Name":"mekanism:block_salt"}},
                        "rules":[]},"target":{"type":"minecraft:matching_blocks","blocks":["minecraft:clay"]}}
                        """)));
        assertTrue(ModdedWorldgenResources.isNaturalBaseBlock(ResourceLocation.parse("mekanism:block_salt")));
        assertTrue(ModdedWorldgenResources.isNaturalBaseBlock(ResourceLocation.parse("mysticalagriculture:soulstone")));
        assertFalse(ModdedWorldgenResources.isNaturalBaseBlock(ResourceLocation.parse("mekanism:block_fluorite")));
        assertFalse(ModdedWorldgenResources.isNaturalBaseBlock(ResourceLocation.parse("other:soulstone")));
    }

    @Test
    void zeroSizeCustomOreDoesNotProduceNaturalResourceCandidates() {
        CustomOreConfig config = new CustomOreConfig(List.of(
                OreConfiguration.target(new BlockMatchTest(Blocks.STONE), Blocks.DIAMOND_ORE.defaultBlockState())), 0);
        Feature<CustomOreConfig> custom = new Feature<>(CustomOreConfig.CODEC) {
            @Override
            public boolean place(FeaturePlaceContext<CustomOreConfig> context) {
                return false;
            }
        };
        Set<Block> blocks = new HashSet<>();
        PlanetaryResource.addModdedWorldgenResources(ResourceLocation.parse("test:disabled_ore"),
                new ConfiguredFeature<>(custom, config), blocks);
        assertTrue(blocks.isEmpty());
    }

    @Test
    void onlyBiomeReachableCustomFeaturesReachDiagnosticsAndReloadRefreshesBothCaches() {
        CustomOreConfig config = new CustomOreConfig(List.of(
                OreConfiguration.target(new BlockMatchTest(Blocks.STONE), Blocks.AMETHYST_CLUSTER.defaultBlockState())), 4);
        Feature<CustomOreConfig> custom = new Feature<>(CustomOreConfig.CODEC) {
            @Override
            public boolean place(FeaturePlaceContext<CustomOreConfig> context) {
                return false;
            }
        };
        ConfiguredFeature<?, ?> feature = new ConfiguredFeature<>(custom, config);
        MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        MappedRegistry<ConfiguredFeature<?, ?>> configured = new MappedRegistry<>(
                Registries.CONFIGURED_FEATURE, Lifecycle.stable());
        Registry.register(configured, ResourceLocation.parse("test:unused_ore"), feature);
        RegistryAccess access = new RegistryAccess.ImmutableRegistryAccess(List.of(biomes, configured));
        ResourceLocation cluster = BuiltInRegistries.ITEM.getKey(Blocks.AMETHYST_CLUSTER.asItem());
        PlanetaryResource.invalidateRuntimeCaches();
        try {
            assertFalse(PlanetaryResource.diagnostics(PlanetType.SILICATE.id(), access)
                    .scannedWorldgenResources().contains(cluster));
            BiomeGenerationSettings generation = new BiomeGenerationSettings.PlainBuilder().addFeature(
                    GenerationStep.Decoration.UNDERGROUND_ORES,
                    Holder.direct(new PlacedFeature(Holder.direct(feature), List.of()))).build();
            Biome biome = new Biome.BiomeBuilder().hasPrecipitation(false).temperature(0.5F).downfall(0.0F)
                    .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                            .skyColor(0).build())
                    .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(generation).build();
            Registry.register(biomes, ResourceLocation.parse("test:natural_ore_biome"), biome);
            assertFalse(PlanetaryResource.diagnostics(PlanetType.SILICATE.id(), access)
                    .scannedWorldgenResources().contains(cluster));

            PlanetaryResource.invalidateRuntimeCaches();
            var diagnostics = PlanetaryResource.diagnostics(PlanetType.SILICATE.id(), access);
            assertTrue(diagnostics.scannedWorldgenResources().contains(cluster));
            assertTrue(diagnostics.finalPreview().items().contains(cluster));
            assertFalse(PlanetaryResource.preview(PlanetType.IRON_PLANET.id(), access).items().contains(cluster));
        } finally {
            PlanetaryResource.invalidateRuntimeCaches();
        }
    }

    @Test
    void astralCrystalComesFromItsWorldgenFeatureRatherThanCrystalItemNames() {
        ResourceLocation feature = ResourceLocation.parse("astralsorcery:rock_crystal_ore");
        assertEquals(Set.of(feature), ModdedWorldgenResources.blockIds(feature, JsonParser.parseString("""
                {"replace_condition":{"type":"minecraft:matching_block_tag",
                "tag":"minecraft:deepslate_ore_replaceables"}}
                """)));
        assertFalse(ModdedWorldgenResources.supports(ResourceLocation.parse("astralsorcery:starmetal_ore")));
    }

    @Test
    void oritechNodeReadsBothConfiguredListsAndDeduplicatesWithoutOverlayFluids() {
        assertEquals(Set.of(ResourceLocation.parse("oritech:resource_node_nickel"),
                        ResourceLocation.parse("oritech:deepslate_nickel_ore")),
                ModdedWorldgenResources.blockIds(ResourceLocation.parse("oritech:resource_node"),
                        JsonParser.parseString("""
                        {"nodeSize":6,"nodeOreChance":0.4,"boulderRadius":3,
                        "nodeOres":["oritech:resource_node_nickel","oritech:resource_node_nickel"],
                        "boulderOres":["oritech:deepslate_nickel_ore"],
                        "overlayBlock":"oritech:still_oil_block","overlayHeight":5}
                        """)));
    }

    @Test
    void zeroChanceAndDisabledNodeSizesDoNotInventNaturalDeposits() {
        ResourceLocation feature = ResourceLocation.parse("oritech:resource_node");
        for (String config : new String[]{
                "{\"nodeSize\":0,\"nodeOreChance\":1,\"boulderRadius\":3,\"nodeOres\":[\"minecraft:diamond_ore\"]}",
                "{\"nodeSize\":6,\"nodeOreChance\":0,\"boulderRadius\":0,\"nodeOres\":[\"minecraft:diamond_ore\"]}"}) {
            assertTrue(ModdedWorldgenResources.blockIds(feature, JsonParser.parseString(config)).isEmpty());
        }
    }

    @Test
    void uraniumPatchUsesActualOreAndCrystalIdsOnlyWhenEnabled() {
        ResourceLocation feature = ResourceLocation.parse("oritech:uranium_patch");
        assertEquals(Set.of(ResourceLocation.parse("oritech:deepslate_uranium_ore"),
                        ResourceLocation.parse("oritech:uranium_crystal")),
                ModdedWorldgenResources.blockIds(feature, JsonParser.parseString("""
                        {"number":5,"blockId":"oritech:deepslate_uranium_ore",
                        "crystalId":"oritech:uranium_crystal"}
                        """)));
        assertTrue(ModdedWorldgenResources.blockIds(feature, JsonParser.parseString("""
                {"number":0,"blockId":"oritech:deepslate_uranium_ore"}
                """ )).isEmpty());
    }

    @Test
    void unrelatedFeatureTypesAndMalformedIdsDoNotBecomeResources() {
        assertTrue(ModdedWorldgenResources.blockIds(ResourceLocation.parse("other:resource_node"),
                JsonParser.parseString("{\"nodeSize\":6,\"nodeOreChance\":1,\"nodeOres\":[\"minecraft:diamond_ore\"]}"))
                .isEmpty());
        assertTrue(ModdedWorldgenResources.blockIds(ResourceLocation.parse("oritech:uranium_patch"),
                JsonParser.parseString("{\"number\":1,\"blockId\":\"invalid id\",\"crystalId\":{}}"))
                .isEmpty());
    }

    @Test
    void resourceNodeExceptionIsLimitedToOritechNaturalNodeBlocks() {
        assertTrue(ModdedWorldgenResources.isResourceNode(ResourceLocation.parse("oritech:resource_node_copper")));
        assertFalse(ModdedWorldgenResources.isResourceNode(ResourceLocation.parse("other:resource_node_copper")));
        assertFalse(ModdedWorldgenResources.isResourceNode(ResourceLocation.parse("oritech:crafting_table")));
    }

    @Test
    void configuredFeatureCodecReachesOnlyRegisteredNaturalResourceBlocks() {
        NodeConfig config = new NodeConfig(6, 1.0F, 3,
                List.of(ResourceLocation.parse("minecraft:diamond_ore"),
                        ResourceLocation.parse("minecraft:crafting_table"),
                        ResourceLocation.parse("absent:missing_ore")),
                List.of(ResourceLocation.parse("minecraft:gold_ore"),
                        ResourceLocation.parse("minecraft:stone")));
        Feature<NodeConfig> feature = new Feature<>(NodeConfig.CODEC) {
            @Override
            public boolean place(FeaturePlaceContext<NodeConfig> context) {
                return false;
            }
        };
        Set<Block> blocks = new HashSet<>();
        PlanetaryResource.addModdedWorldgenResources(ResourceLocation.parse("oritech:resource_node"),
                new ConfiguredFeature<>(feature, config), blocks);

        assertEquals(Set.of(Blocks.DIAMOND_ORE, Blocks.GOLD_ORE), blocks);
    }

    @Test
    void absentOptionalModDoesNotProduceFallbackBlocks() {
        Feature<NodeConfig> feature = new Feature<>(NodeConfig.CODEC) {
            @Override
            public boolean place(FeaturePlaceContext<NodeConfig> context) {
                return false;
            }
        };
        Set<Block> blocks = new HashSet<>();
        PlanetaryResource.addModdedWorldgenResources(ResourceLocation.parse("astralsorcery:rock_crystal_ore"),
                new ConfiguredFeature<>(feature, new NodeConfig(0, 0.0F, 0, List.of(), List.of())), blocks);

        assertTrue(blocks.isEmpty());
    }

    private record NodeConfig(int nodeSize, float nodeOreChance, int boulderRadius,
                              List<ResourceLocation> nodeOres, List<ResourceLocation> boulderOres)
            implements FeatureConfiguration {
        private static final Codec<NodeConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("nodeSize").forGetter(NodeConfig::nodeSize),
                Codec.FLOAT.fieldOf("nodeOreChance").forGetter(NodeConfig::nodeOreChance),
                Codec.INT.fieldOf("boulderRadius").forGetter(NodeConfig::boulderRadius),
                ResourceLocation.CODEC.listOf().fieldOf("nodeOres").forGetter(NodeConfig::nodeOres),
                ResourceLocation.CODEC.listOf().fieldOf("boulderOres").forGetter(NodeConfig::boulderOres)
        ).apply(instance, NodeConfig::new));
    }

    private record CustomOreConfig(List<OreConfiguration.TargetBlockState> targets, int size)
            implements FeatureConfiguration {
        private static final Codec<CustomOreConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                OreConfiguration.TargetBlockState.CODEC.listOf().fieldOf("targets").forGetter(CustomOreConfig::targets),
                Codec.INT.fieldOf("size").forGetter(CustomOreConfig::size)
        ).apply(instance, CustomOreConfig::new));
    }
}
