package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.zip.ZipFile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.WeightedPlacedFeature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomBooleanFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.world.BiomeModifiers;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Registers exact resource IDs and temporarily installs default planetary resource settings")
@SuppressWarnings("try")
class PlanetaryNaturalResourceIntegrationTest {
    private static final ResourceLocation FLUORITE = ResourceLocation.parse("mekanism:fluorite_ore");
    private static final ResourceLocation DEEPSLATE_FLUORITE = ResourceLocation.parse("mekanism:deepslate_fluorite_ore");
    private static final ResourceLocation FLUORITE_GEM = ResourceLocation.parse("mekanism:fluorite_gem");
    private static final ResourceLocation FLUORITE_STORAGE = ResourceLocation.parse("mekanism:block_fluorite");
    private static final ResourceLocation GLOWSTONE = ResourceLocation.parse("minecraft:glowstone");

    @Test
    @SuppressWarnings("unchecked")
    void installedMekanismCodecAndBiomeModifierReachBothOreBlocksWithoutAddingGemOrStorage() throws Exception {
        Path jar = Path.of(System.getProperty("dcp.resourceAudit.modsDir",
                "F:/无限遗产2网吧落地解压/222/.minecraft/versions/AQS2/mods"))
                .resolve("Mekanism-1.21.1-10.7.19.85.jar");
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            registerBlock(FLUORITE_STORAGE);
            registerItem(FLUORITE_GEM);
            JsonObject modifierData = read(archive, "data/mekanism/neoforge/biome_modifier/fluorite.json")
                    .getAsJsonObject();
            assertEquals("neoforge:add_features", modifierData.get("type").getAsString());
            assertEquals("#mekanism:spawn_ores", modifierData.get("biomes").getAsString());
            assertEquals(Set.of("#minecraft:is_overworld", "#c:is_overworld"),
                    read(archive, "data/mekanism/tags/worldgen/biome/spawn_ores.json").getAsJsonObject()
                            .getAsJsonArray("values").asList().stream().map(JsonElement::getAsString)
                            .collect(java.util.stream.Collectors.toSet()));

            Class<?> veinType = Class.forName("mekanism.common.resource.ore.OreType$OreVeinType", true, loader);
            Codec<Object> veinCodec = (Codec<Object>) veinType.getField("CODEC").get(null);
            Class<?> floatSupplier = Class.forName("mekanism.api.functions.FloatSupplier", true, loader);
            Object discardChance = Proxy.newProxyInstance(loader, new Class<?>[]{floatSupplier},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getAsFloat" -> 0.0F;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        case "toString" -> "FixedDiscardChance[0]";
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            Class<?> configType = Class.forName("mekanism.common.world.ResizableOreFeatureConfig", true, loader);
            Feature<FeatureConfiguration> feature = (Feature<FeatureConfiguration>) Class.forName(
                    "mekanism.common.world.ResizableOreFeature", true, loader).getConstructor().newInstance();
            List<ConfiguredFeature<?, ?>> configured = new ArrayList<>();
            for (JsonElement featureId : modifierData.getAsJsonArray("features")) {
                ResourceLocation id = ResourceLocation.parse(featureId.getAsString());
                JsonObject data = read(archive, "data/mekanism/worldgen/configured_feature/" + id.getPath() + ".json")
                        .getAsJsonObject();
                assertEquals("mekanism:ore", data.get("type").getAsString());
                JsonObject config = data.getAsJsonObject("config");
                List<OreConfiguration.TargetBlockState> targets = OreConfiguration.TargetBlockState.CODEC.listOf()
                        .parse(JsonOps.INSTANCE, config.get("targets")).getOrThrow();
                assertEquals(Set.of(FLUORITE, DEEPSLATE_FLUORITE), targets.stream()
                        .map(target -> BuiltInRegistries.BLOCK.getKey(target.state.getBlock()))
                        .collect(java.util.stream.Collectors.toSet()));
                Object vein = veinCodec.parse(JsonOps.INSTANCE, config.get("ore_type")).getOrThrow();
                FeatureConfiguration decoded = (FeatureConfiguration) configType.getConstructor(
                        List.class, veinType, IntSupplier.class, floatSupplier)
                        .newInstance(targets, vein, (IntSupplier) () -> 8, discardChance);
                assertFalse(decoded instanceof OreConfiguration);
                configured.add(new ConfiguredFeature<>(feature, decoded));
            }
            assertEquals(2, configured.size());
            RegistryFixture fixture = new RegistryFixture(List.of());
            assertMissing(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            fixture.addFeaturesWithModifier(configured, ResourceLocation.parse("mekanism:spawn_ores"),
                    GenerationStep.Decoration.valueOf(modifierData.get("step").getAsString()
                            .toUpperCase(java.util.Locale.ROOT)));
            assertEquals(BiomeGenerationSettings.EMPTY,
                    fixture.biome.modifiableBiomeInfo().getOriginalBiomeInfo().generationSettings());
            assertEquals(2, fixture.biome.getGenerationSettings().features()
                    .get(GenerationStep.Decoration.UNDERGROUND_ORES.ordinal()).size());
            assertMissing(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            PlanetaryResource.invalidateRuntimeCaches();
            assertAvailable(fixture.access, PlanetType.SILICATE, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            assertFalse(PlanetaryResource.preview(PlanetType.IRON_PLANET.id(), fixture.access).items().contains(FLUORITE));
            for (PlanetType planet : PlanetType.values()) {
                var preview = PlanetaryResource.preview(planet.id(), fixture.access);
                assertFalse(preview.items().contains(FLUORITE_GEM));
                assertFalse(preview.items().contains(FLUORITE_STORAGE));
            }
            assertMissing(new RegistryFixture(List.of()).access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
        }
    }

    @Test
    void actualVanillaGlowstoneFeatureReachesBlockPreviewAndRollOnlyWhenBiomeReachable() throws Exception {
        try (RuntimeState ignored = new RuntimeState()) {
            JsonElement data;
            try (var stream = getClass().getClassLoader().getResourceAsStream(
                    "data/minecraft/worldgen/configured_feature/glowstone_extra.json")) {
                assertNotNull(stream, "Use the configured feature shipped with the target Minecraft runtime");
                data = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
            assertEquals("minecraft:glowstone_blob", data.getAsJsonObject().get("type").getAsString());
            ConfiguredFeature<?, ?> feature = Feature.GLOWSTONE_BLOB.configuredCodec().codec()
                    .parse(JsonOps.INSTANCE, data).getOrThrow();
            RegistryFixture reachable = new RegistryFixture(List.of(feature));
            assertAvailable(reachable.access, PlanetType.SUPER_EARTH, Set.of(GLOWSTONE));
            assertAvailable(reachable.access, PlanetType.DESERT_PLANET, Set.of(GLOWSTONE));
            assertEquals(PlanetaryResource.MineralColor.GOLD, PlanetaryResource.oreColor(Blocks.GLOWSTONE.asItem()));
            assertFalse(PlanetaryResource.preview(PlanetType.CARBON.id(), reachable.access).items().contains(GLOWSTONE));
            assertFalse(PlanetaryResource.preview(PlanetType.SUPER_EARTH.id(), reachable.access).items()
                    .contains(ResourceLocation.parse("minecraft:glowstone_dust")));
            assertMissing(new RegistryFixture(List.of()).access, Set.of(GLOWSTONE));
        }
    }

    @Test
    void explicitPlanetResourceDisableStillFiltersNaturallyReachableGlowstone() throws Exception {
        try (RuntimeState ignored = new RuntimeState(List.of(PlanetType.SUPER_EARTH.id() + "|" + GLOWSTONE))) {
            RegistryFixture fixture = new RegistryFixture(List.of(new ConfiguredFeature<>(Feature.GLOWSTONE_BLOB,
                    FeatureConfiguration.NONE)));
            var diagnostics = PlanetaryResource.diagnostics(PlanetType.SUPER_EARTH.id(), fixture.access);
            assertTrue(diagnostics.scannedWorldgenResources().contains(GLOWSTONE));
            assertFalse(diagnostics.finalPreview().items().contains(GLOWSTONE));
            for (int index = 0; index < diagnostics.finalPreview().items().size(); index++) {
                var output = PlanetaryResource.roll(PlanetType.SUPER_EARTH.id(), new CandidateRandom(index), fixture.access);
                if (!output.item().isEmpty()) {
                    assertFalse(output.item().is(Blocks.GLOWSTONE.asItem()));
                }
            }
            assertAvailable(fixture.access, PlanetType.DESERT_PLANET, Set.of(GLOWSTONE));
        }
    }

    @Test
    void configuredButUnreachableGlowstoneCannotBeInventedFromTheFeatureRegistry() throws Exception {
        try (RuntimeState ignored = new RuntimeState()) {
            ConfiguredFeature<?, ?> feature = new ConfiguredFeature<>(Feature.GLOWSTONE_BLOB,
                    FeatureConfiguration.NONE);
            RegistryFixture fixture = new RegistryFixture(List.of());
            MappedRegistry<ConfiguredFeature<?, ?>> configured = new MappedRegistry<>(
                    Registries.CONFIGURED_FEATURE, Lifecycle.stable());
            Registry.register(configured, ResourceLocation.parse("minecraft:glowstone_extra"), feature);
            List<Registry<?>> registries = new ArrayList<>(BuiltInRegistries.REGISTRY.stream().toList());
            registries.add(fixture.biomes);
            registries.add(configured);
            RegistryAccess access = new RegistryAccess.ImmutableRegistryAccess(registries);
            assertMissing(access, Set.of(GLOWSTONE));
        }
    }

    @Test
    void installedMekanismRuntimePlacementSwitchControlsNaturalScanPreviewAndRoll() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            AtomicBoolean enabled = new AtomicBoolean(false);
            PlacementModifier gate = source.placement(enabled::get);
            assertTrue(gate.getPositions(null, RandomSource.create(0L), BlockPos.ZERO).findAny().isEmpty());
            RegistryFixture fixture = new RegistryFixture(new PlacedFeature(Holder.direct(source.feature()),
                    List.of(gate, BiomeFilter.biome())));
            Set<ResourceLocation> minerals = Set.of(FLUORITE, DEEPSLATE_FLUORITE);
            assertMissing(fixture.access, minerals);
            assertNotRolled(fixture.access, minerals);

            enabled.set(true);
            assertEquals(List.of(BlockPos.ZERO), gate.getPositions(null, RandomSource.create(0L), BlockPos.ZERO)
                    .toList());
            PlanetaryResource.invalidateRuntimeCaches();
            assertAvailable(fixture.access, PlanetType.SILICATE, minerals);

            enabled.set(false);
            PlanetaryResource.invalidateRuntimeCaches();
            assertMissing(fixture.access, minerals);
            assertNotRolled(fixture.access, minerals);
        }
    }

    @Test
    void disabledMekanismPlacementCannotClaimSharedConfigurationBeforeAnEnabledReference() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            PlacedFeature disabled = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(() -> false)));
            PlacedFeature enabled = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(() -> true), BiomeFilter.biome()));
            for (PlacedFeature[] order : List.of(new PlacedFeature[]{disabled, enabled},
                    new PlacedFeature[]{enabled, disabled})) {
                RegistryFixture fixture = new RegistryFixture(order);
                assertAvailable(fixture.access, PlanetType.SILICATE, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            }
        }
    }

    @Test
    void everyMekanismSwitchMustAllowThePlacementBeforeItContributesResourceBlocks() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            PlacementModifier enabled = source.placement(() -> true);
            PlacementModifier disabled = source.placement(() -> false);
            for (List<PlacementModifier> order : List.of(List.of(enabled, disabled), List.of(disabled, enabled))) {
                RegistryFixture fixture = new RegistryFixture(new PlacedFeature(Holder.direct(source.feature()),
                        order));
                assertMissing(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
                assertNotRolled(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            }
        }
    }

    @Test
    void unreadableMekanismSwitchDoesNotInventOreOrPreventOtherNaturalResources() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            PlacementModifier unreadable = source.placement(() -> {
                throw new IllegalStateException("Generation configuration is unavailable");
            });
            RegistryFixture fixture = new RegistryFixture(
                    new PlacedFeature(Holder.direct(source.feature()), List.of(unreadable, BiomeFilter.biome())),
                    new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.GLOWSTONE_BLOB,
                            net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.INSTANCE)),
                            List.of(BiomeFilter.biome())));
            assertMissing(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            assertNotRolled(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            assertAvailable(fixture.access, PlanetType.SUPER_EARTH, Set.of(GLOWSTONE));
        }
    }

    @Test
    void nestedMekanismSwitchControlsAllThreeVanillaSelectorKinds() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            AtomicBoolean enabled = new AtomicBoolean(false);
            PlacedFeature candidate = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(enabled::get), BiomeFilter.biome()));
            Set<ResourceLocation> minerals = Set.of(FLUORITE, DEEPSLATE_FLUORITE);
            for (ConfiguredFeature<?, ?> selector : vanillaSelectors(candidate, glowstonePlacement())) {
                RegistryFixture fixture = new RegistryFixture(List.of(selector));
                assertMissing(fixture.access, minerals);
                assertNotRolled(fixture.access, minerals);
                assertAvailable(fixture.access, PlanetType.SUPER_EARTH, Set.of(GLOWSTONE));
                enabled.set(true);
                PlanetaryResource.invalidateRuntimeCaches();
                assertAvailable(fixture.access, PlanetType.SILICATE, minerals);
                enabled.set(false);
                PlanetaryResource.invalidateRuntimeCaches();
                assertMissing(fixture.access, minerals);
                assertNotRolled(fixture.access, minerals);
            }
        }
    }

    @Test
    void disabledNestedReferenceCannotHideAnotherEnabledReferenceToTheSameConfiguration() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            PlacedFeature disabled = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(() -> false)));
            PlacedFeature enabled = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(() -> true), BiomeFilter.biome()));
            for (PlacedFeature[] order : List.of(new PlacedFeature[]{disabled, enabled},
                    new PlacedFeature[]{enabled, disabled})) {
                var selector = new ConfiguredFeature<>(Feature.SIMPLE_RANDOM_SELECTOR,
                        new SimpleRandomFeatureConfiguration(HolderSet.direct(
                                Holder.direct(order[0]), Holder.direct(order[1]))));
                RegistryFixture fixture = new RegistryFixture(List.of(selector));
                assertAvailable(fixture.access, PlanetType.SILICATE, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
            }
        }
    }

    @Test
    void unreachableWeightedBranchesCannotInventOreEvenWhenTheirMekanismSwitchIsEnabled() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            PlacedFeature candidate = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(() -> true), BiomeFilter.biome()));
            PlacedFeature glowstone = glowstonePlacement();
            List<RandomFeatureConfiguration> selectors = List.of(
                    new RandomFeatureConfiguration(List.of(new WeightedPlacedFeature(Holder.direct(candidate), 0)),
                            Holder.direct(glowstone)),
                    new RandomFeatureConfiguration(List.of(new WeightedPlacedFeature(Holder.direct(glowstone), 1),
                            new WeightedPlacedFeature(Holder.direct(candidate), 0.5F)), Holder.direct(candidate)));
            for (RandomFeatureConfiguration config : selectors) {
                RegistryFixture fixture = new RegistryFixture(List.of(
                        new ConfiguredFeature<>(Feature.RANDOM_SELECTOR, config)));
                assertMissing(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
                assertNotRolled(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE));
                assertAvailable(fixture.access, PlanetType.SUPER_EARTH, Set.of(GLOWSTONE));
            }
        }
    }

    @Test
    void certainButDisabledSelectedFeatureDoesNotMakeTheDefaultReachable() throws Exception {
        Path jar = mekanismJar();
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed Mekanism audit JAR is not available");
        try (RuntimeState ignored = new RuntimeState();
             ZipFile archive = new ZipFile(jar.toFile());
             URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, getClass().getClassLoader())) {
            registerBlock(FLUORITE);
            registerBlock(DEEPSLATE_FLUORITE);
            MekanismFeature source = readMekanismFeature(loader, archive);
            PlacedFeature disabled = new PlacedFeature(Holder.direct(source.feature()),
                    List.of(source.placement(() -> false)));
            var selector = new ConfiguredFeature<>(Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(
                    List.of(new WeightedPlacedFeature(Holder.direct(disabled), 1)),
                    Holder.direct(glowstonePlacement())));
            RegistryFixture fixture = new RegistryFixture(List.of(selector));

            assertMissing(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE, GLOWSTONE));
            assertNotRolled(fixture.access, Set.of(FLUORITE, DEEPSLATE_FLUORITE, GLOWSTONE));
        }
    }

    private static List<ConfiguredFeature<?, ?>> vanillaSelectors(PlacedFeature candidate, PlacedFeature fallback) {
        return List.of(
                new ConfiguredFeature<>(Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(
                        List.of(new WeightedPlacedFeature(Holder.direct(candidate), 0.5F)), Holder.direct(fallback))),
                new ConfiguredFeature<>(Feature.SIMPLE_RANDOM_SELECTOR, new SimpleRandomFeatureConfiguration(
                        HolderSet.direct(Holder.direct(candidate), Holder.direct(fallback)))),
                new ConfiguredFeature<>(Feature.RANDOM_BOOLEAN_SELECTOR, new RandomBooleanFeatureConfiguration(
                        Holder.direct(candidate), Holder.direct(fallback))));
    }

    private static PlacedFeature glowstonePlacement() {
        return new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.GLOWSTONE_BLOB,
                net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.INSTANCE)),
                List.of(BiomeFilter.biome()));
    }

    private static Path mekanismJar() {
        return Path.of(System.getProperty("dcp.resourceAudit.modsDir",
                "F:/无限遗产2网吧落地解压/222/.minecraft/versions/AQS2/mods"))
                .resolve("Mekanism-1.21.1-10.7.19.85.jar");
    }

    @SuppressWarnings("unchecked")
    private static MekanismFeature readMekanismFeature(ClassLoader loader, ZipFile archive) throws Exception {
        JsonObject modifier = read(archive, "data/mekanism/neoforge/biome_modifier/fluorite.json").getAsJsonObject();
        ResourceLocation featureId = ResourceLocation.parse(modifier.getAsJsonArray("features").get(0).getAsString());
        JsonObject data = read(archive, "data/mekanism/worldgen/configured_feature/" + featureId.getPath() + ".json")
                .getAsJsonObject();
        assertEquals("mekanism:ore", data.get("type").getAsString());
        JsonObject encoded = data.getAsJsonObject("config");
        List<OreConfiguration.TargetBlockState> targets = OreConfiguration.TargetBlockState.CODEC.listOf()
                .parse(JsonOps.INSTANCE, encoded.get("targets")).getOrThrow();
        assertEquals(Set.of(FLUORITE, DEEPSLATE_FLUORITE), targets.stream()
                .map(target -> BuiltInRegistries.BLOCK.getKey(target.state.getBlock()))
                .collect(java.util.stream.Collectors.toSet()));
        Class<?> veinType = Class.forName("mekanism.common.resource.ore.OreType$OreVeinType", true, loader);
        Codec<Object> codec = (Codec<Object>) veinType.getField("CODEC").get(null);
        Object vein = codec.parse(JsonOps.INSTANCE, encoded.get("ore_type")).getOrThrow();
        Class<?> floatSupplier = Class.forName("mekanism.api.functions.FloatSupplier", true, loader);
        Object discardChance = Proxy.newProxyInstance(loader, new Class<?>[]{floatSupplier},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getAsFloat" -> 0.0F;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    case "toString" -> "FixedDiscardChance[0]";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        FeatureConfiguration config = (FeatureConfiguration) Class.forName(
                "mekanism.common.world.ResizableOreFeatureConfig", true, loader).getConstructor(
                List.class, veinType, IntSupplier.class, floatSupplier)
                .newInstance(targets, vein, (IntSupplier) () -> 8, discardChance);
        Feature<FeatureConfiguration> feature = (Feature<FeatureConfiguration>) Class.forName(
                "mekanism.common.world.ResizableOreFeature", true, loader).getConstructor().newInstance();
        return new MekanismFeature(new ConfiguredFeature<>(feature, config), loader, veinType, vein);
    }

    private record MekanismFeature(ConfiguredFeature<?, ?> feature, ClassLoader loader, Class<?> veinType,
                                   Object vein) {
        private PlacementModifier placement(BooleanSupplier enabled) throws ReflectiveOperationException {
            return (PlacementModifier) Class.forName("mekanism.common.world.DisableableFeaturePlacement", true,
                    loader).getConstructor(veinType, BooleanSupplier.class, boolean.class)
                    .newInstance(vein, enabled, false);
        }
    }

    private static void assertNotRolled(RegistryAccess access, Set<ResourceLocation> resources) {
        int candidates = PlanetaryResource.preview(PlanetType.SUPER_EARTH.id(), access).items().size();
        for (int index = 0; index < candidates; index++) {
            var output = PlanetaryResource.roll(PlanetType.SUPER_EARTH.id(), new CandidateRandom(index), access);
            if (!output.item().isEmpty()) {
                assertFalse(resources.contains(BuiltInRegistries.ITEM.getKey(output.item().getItem())));
            }
        }
    }

    private static JsonElement read(ZipFile archive, String name) throws Exception {
        var entry = archive.getEntry(name);
        assertNotNull(entry, name);
        try (var reader = new InputStreamReader(archive.getInputStream(entry), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader);
        }
    }

    private static void registerBlock(ResourceLocation id) {
        if (BuiltInRegistries.BLOCK.containsKey(id)) return;
        GameData.unfreezeData();
        try {
            Block block = Registry.register(BuiltInRegistries.BLOCK, id,
                    new Block(Block.Properties.ofFullCopy(Blocks.STONE)));
            BlockItem item = new BlockItem(block, new Item.Properties());
            item.registerBlocks(Item.BY_BLOCK, item);
            Registry.register(BuiltInRegistries.ITEM, id, item);
        } finally {
            freezeRegistries();
        }
    }

    private static void registerItem(ResourceLocation id) {
        if (BuiltInRegistries.ITEM.containsKey(id)) return;
        GameData.unfreezeData();
        try {
            Registry.register(BuiltInRegistries.ITEM, id, new Item(new Item.Properties()));
        } finally {
            freezeRegistries();
        }
    }

    private static void freezeRegistries() {
        BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
    }

    private static void assertMissing(RegistryAccess access, Set<ResourceLocation> resources) {
        var diagnostics = PlanetaryResource.diagnostics(PlanetType.SUPER_EARTH.id(), access);
        for (ResourceLocation resource : resources) {
            assertFalse(diagnostics.scannedWorldgenResources().contains(resource), resource.toString());
            assertFalse(diagnostics.finalPreview().items().contains(resource), resource.toString());
        }
    }

    private static void assertAvailable(RegistryAccess access, PlanetType planet, Set<ResourceLocation> resources) {
        var diagnostics = PlanetaryResource.diagnostics(planet.id(), access);
        assertTrue(diagnostics.scannedWorldgenResources().containsAll(resources),
                "Biome-reachable natural resource blocks must be scanned: " + resources);
        assertTrue(diagnostics.colorEligibleNaturalResources().containsAll(resources));
        assertTrue(diagnostics.finalPreview().items().containsAll(resources));
        Set<ResourceLocation> outputs = new HashSet<>();
        for (int index = 0; index < diagnostics.finalPreview().items().size(); index++) {
            var output = PlanetaryResource.roll(planet.id(), new CandidateRandom(index), access);
            if (!output.item().isEmpty()) {
                outputs.add(BuiltInRegistries.ITEM.getKey(output.item().getItem()));
            }
        }
        assertTrue(outputs.containsAll(resources), "The actual roll path must be able to produce " + resources);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class RuntimeState implements AutoCloseable {
        private final ILoadedConfig config;
        private final Object definitions;

        private RuntimeState() throws ReflectiveOperationException {
            this(List.of());
        }

        private RuntimeState(List<String> disabledResources) throws ReflectiveOperationException {
            config = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig").get(DCPConfig.SPEC);
            definitions = field(PlanetDefinitionRegistry.class, "definitions").get(null);
            CommentedConfig defaults = CommentedConfig.inMemory();
            DCPConfig.SPEC.correct(defaults);
            defaults.set(List.of("planetaryResources", "disabledOres"), disabledResources);
            var constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                    .getDeclaredConstructor(CommentedConfig.class, Path.class,
                            Class.forName("net.neoforged.fml.config.ModConfig"));
            constructor.setAccessible(true);
            DCPConfig.SPEC.acceptConfig((ILoadedConfig) constructor.newInstance(defaults, null, null));
            PlanetDefinitionRegistry.invalidate();
            PlanetaryResource.invalidateRuntimeCaches();
        }

        @Override
        public void close() throws ReflectiveOperationException {
            DCPConfig.SPEC.acceptConfig(config);
            field(PlanetDefinitionRegistry.class, "definitions").set(null, definitions);
            PlanetaryResource.invalidateRuntimeCaches();
        }
    }

    private static final class RegistryFixture {
        private final MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        private final Biome biome;
        private final RegistryAccess access;
        private final Holder<Biome> holder;

        private RegistryFixture(List<ConfiguredFeature<?, ?>> features) {
            this(features.stream().map(feature -> new PlacedFeature(Holder.direct(feature), List.of()))
                    .toArray(PlacedFeature[]::new));
        }

        private RegistryFixture(PlacedFeature... features) {
            BiomeGenerationSettings.PlainBuilder generation = new BiomeGenerationSettings.PlainBuilder();
            for (PlacedFeature feature : features) {
                generation.addFeature(GenerationStep.Decoration.UNDERGROUND_ORES, Holder.direct(feature));
            }
            biome = new Biome.BiomeBuilder().hasPrecipitation(false).temperature(0.5F).downfall(0.0F)
                    .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                            .skyColor(0).build())
                    .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(features.length == 0
                            ? BiomeGenerationSettings.EMPTY : generation.build()).build();
            ResourceLocation biomeId = ResourceLocation.parse("dyson_resource_test:overworld");
            Registry.register(biomes, biomeId, biome);
            holder = biomes.getHolder(biomeId).orElseThrow();
            List<Registry<?>> registries = new ArrayList<>(BuiltInRegistries.REGISTRY.stream().toList());
            registries.add(biomes);
            access = new RegistryAccess.ImmutableRegistryAccess(registries);
        }

        private void addFeaturesWithModifier(List<ConfiguredFeature<?, ?>> features, ResourceLocation biomeTag,
                                             GenerationStep.Decoration step) {
            TagKey<Biome> tag = TagKey.create(Registries.BIOME, biomeTag);
            biomes.bindTags(Map.of(tag, List.of(holder)));
            List<Holder<PlacedFeature>> placed = features.stream()
                    .map(feature -> Holder.direct(new PlacedFeature(Holder.direct(feature), List.of()))).toList();
            var modifier = new BiomeModifiers.AddFeaturesBiomeModifier(biomes.getTag(tag).orElseThrow(),
                    HolderSet.direct(placed), step);
            biome.modifiableBiomeInfo().applyBiomeModifiers(holder, List.of(modifier), access);
        }
    }

    private static final class CandidateRandom extends Random {
        private static final long serialVersionUID = 1L;
        private final int candidate;

        private CandidateRandom(int candidate) {
            this.candidate = candidate;
        }

        @Override
        public long nextLong(long bound) {
            return bound - 1;
        }

        @Override
        public int nextInt(int bound) {
            return candidate % bound;
        }
    }
}
