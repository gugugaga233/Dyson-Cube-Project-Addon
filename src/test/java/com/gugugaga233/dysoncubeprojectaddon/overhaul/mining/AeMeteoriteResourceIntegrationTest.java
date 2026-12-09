package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.core.AEConfig;
import appeng.worldgen.meteorite.MeteoriteStructure;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasureStructure;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.registries.GameData;
import net.neoforged.neoforgespi.language.IModInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Registers resource ID fixtures and temporarily loads real AE2 and planetary config instances")
@SuppressWarnings("try")
class AeMeteoriteResourceIntegrationTest {
    private static final ResourceLocation METEORITE = ae("meteorite");
    private static final ResourceLocation SKY_STONE = ae("sky_stone_block");
    private static final Set<ResourceLocation> FLAWLESS_NATURAL = Set.of(SKY_STONE,
            ae("flawless_budding_quartz"), ae("small_quartz_bud"), ae("medium_quartz_bud"),
            ae("large_quartz_bud"));
    private static final Set<ResourceLocation> ALL_NATURAL = Set.of(SKY_STONE,
            ae("flawless_budding_quartz"), ae("small_quartz_bud"), ae("medium_quartz_bud"),
            ae("large_quartz_bud"), ae("quartz_block"), ae("damaged_budding_quartz"),
            ae("chipped_budding_quartz"), ae("flawed_budding_quartz"));
    private static final Set<ResourceLocation> SYNTHETIC_BLOCKS = Set.of(ae("fluix_block"),
            ae("sky_stone_chest"), ae("sky_stone_brick"), ae("mysterious_cube"));
    private static final Set<ResourceLocation> NON_BLOCK_MATERIALS = Set.of(ae("fluix_crystal"),
            ae("certus_quartz_crystal"));

    @Test
    void actualAe2StructureAndSetCodecsReachNaturalBlockPreviewAndRoll() throws Exception {
        try (RuntimeState state = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.ENABLED);
            assertFalse(AEConfig.instance().isSpawnFlawlessOnlyEnabled());
            assertSame(state.config, AEConfig.instance());
            assertInstanceOf(MeteoriteStructure.class, fixture.structure);
            assertEquals(1, fixture.structure.biomes().size());
            assertEquals(1, fixture.structureSet.structures().getFirst().weight());
            assertSame(fixture.structure, fixture.structureSet.structures().getFirst().structure().value());
            var placement = assertInstanceOf(RandomSpreadStructurePlacement.class, fixture.structureSet.placement());
            assertEquals(32, placement.spacing());
            assertEquals(8, placement.separation());
            assertEquals(124895654, RandomSpreadStructurePlacement.CODEC.codec()
                    .encodeStart(JsonOps.INSTANCE, placement).getOrThrow().getAsJsonObject().get("salt").getAsInt());
            assertAvailable(fixture.access, PlanetType.SUPER_EARTH, ALL_NATURAL);
            for (PlanetType planet : PlanetType.values()) {
                Set<ResourceLocation> preview = Set.copyOf(PlanetaryResource.preview(planet.id(), fixture.access).items());
                for (ResourceLocation excluded : SYNTHETIC_BLOCKS) assertFalse(preview.contains(excluded));
                for (ResourceLocation excluded : NON_BLOCK_MATERIALS) assertFalse(preview.contains(excluded));
            }
        }
    }

    @Test
    void realFlawlessOnlyConfigControlsScanPreviewAndRollAfterCacheInvalidation() throws Exception {
        try (RuntimeState state = new RuntimeState(true, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.ENABLED);
            assertTrue(AEConfig.instance().isSpawnFlawlessOnlyEnabled());
            assertAvailable(fixture.access, PlanetType.SUPER_EARTH, FLAWLESS_NATURAL);
            state.flawlessOnly.set(false);
            PlanetaryResource.invalidateRuntimeCaches();
            assertFalse(AEConfig.instance().isSpawnFlawlessOnlyEnabled());
            assertAvailable(fixture.access, PlanetType.SUPER_EARTH, ALL_NATURAL);
        }
    }

    @Test
    void registeredMeteoriteWithoutAStructureSetRegistryCannotCreateResources() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.MISSING_SET_REGISTRY);
            assertInstanceOf(MeteoriteStructure.class, fixture.structure);
            assertTrue(fixture.access.registry(Registries.STRUCTURE_SET).isEmpty());
            assertMissing(fixture.access);
        }
    }

    @Test
    void emptyStructureSetRegistryCannotCreateResourcesFromRegisteredBlocksOrStructures() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.EMPTY_SET_REGISTRY);
            assertEquals(0, fixture.access.registryOrThrow(Registries.STRUCTURE_SET).size());
            assertMissing(fixture.access);
        }
    }

    @Test
    void emptyMeteoriteBiomeTagDisablesNaturalOutputsDespiteEnabledStructureSet() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.EMPTY_BIOMES);
            assertEquals(0, fixture.structure.biomes().size());
            assertEquals(1, fixture.access.registryOrThrow(Registries.STRUCTURE_SET).size());
            assertMissing(fixture.access);
        }
    }

    @Test
    void zeroWeightProgrammaticStructureSetCannotEnableNaturalOutputs() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.ZERO_WEIGHT);
            assertEquals(0, fixture.structureSet.structures().getFirst().weight());
            assertMissing(fixture.access);
        }
    }

    @Test
    void unrelatedStructureAtMeteoriteIdCannotEnableNaturalOutputs() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.OTHER_STRUCTURE);
            assertInstanceOf(BuriedTreasureStructure.class, fixture.structure);
            assertMissing(fixture.access);
        }
    }

    @Test
    void planetaryColorsFilterScannedMeteoriteResourcesBeforePreviewAndRoll() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false, List.of())) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.ENABLED);
            Set<ResourceLocation> clearResources = ALL_NATURAL.stream().filter(id -> !id.equals(SKY_STONE))
                    .collect(Collectors.toUnmodifiableSet());
            assertEquals(PlanetaryResource.MineralColor.DARK,
                    PlanetaryResource.oreColor(BuiltInRegistries.ITEM.get(SKY_STONE)));
            for (ResourceLocation id : clearResources) {
                assertEquals(PlanetaryResource.MineralColor.CLEAR,
                        PlanetaryResource.oreColor(BuiltInRegistries.ITEM.get(id)), id.toString());
            }
            assertEligible(fixture.access, PlanetType.SILICATE, clearResources);
            assertEligible(fixture.access, PlanetType.CARBON, ALL_NATURAL);
            assertEligible(fixture.access, PlanetType.IRON_PLANET, Set.of());
        }
    }

    @Test
    void configuredPlanetDisableFiltersMeteoriteBlockButRetainsItsNaturalSource() throws Exception {
        try (RuntimeState ignored = new RuntimeState(false,
                List.of(PlanetType.SUPER_EARTH.id() + "|" + SKY_STONE))) {
            RegistryFixture fixture = new RegistryFixture(StructureMode.ENABLED);
            var diagnostics = PlanetaryResource.diagnostics(PlanetType.SUPER_EARTH.id(), fixture.access);
            assertEquals(ALL_NATURAL, aeIds(diagnostics.scannedWorldgenResources()));
            assertEquals(ALL_NATURAL, aeIds(diagnostics.colorEligibleNaturalResources()));
            Set<ResourceLocation> allowed = ALL_NATURAL.stream().filter(id -> !id.equals(SKY_STONE))
                    .collect(Collectors.toUnmodifiableSet());
            assertEquals(allowed, aeIds(diagnostics.finalPreview().items()));
            assertEquals(allowed, aeIds(rolledItems(fixture.access, PlanetType.SUPER_EARTH)));
            assertAvailable(fixture.access, PlanetType.CARBON, ALL_NATURAL);
        }
    }

    private static void assertAvailable(RegistryAccess access, PlanetType planet, Set<ResourceLocation> expected) {
        var diagnostics = PlanetaryResource.diagnostics(planet.id(), access);
        assertEquals(expected, aeIds(diagnostics.scannedWorldgenResources()));
        assertEquals(expected, aeIds(diagnostics.colorEligibleNaturalResources()));
        assertEquals(expected, aeIds(diagnostics.finalPreview().items()));
        assertEquals(expected, aeIds(rolledItems(access, planet)));
    }

    private static void assertEligible(RegistryAccess access, PlanetType planet, Set<ResourceLocation> expected) {
        var diagnostics = PlanetaryResource.diagnostics(planet.id(), access);
        assertEquals(ALL_NATURAL, aeIds(diagnostics.scannedWorldgenResources()));
        assertEquals(expected, aeIds(diagnostics.colorEligibleNaturalResources()));
        assertEquals(expected, aeIds(diagnostics.finalPreview().items()));
        assertEquals(expected, aeIds(rolledItems(access, planet)));
    }

    private static void assertMissing(RegistryAccess access) {
        var diagnostics = PlanetaryResource.diagnostics(PlanetType.SUPER_EARTH.id(), access);
        assertEquals(Set.of(), aeIds(diagnostics.scannedWorldgenResources()));
        assertEquals(Set.of(), aeIds(diagnostics.colorEligibleNaturalResources()));
        assertEquals(Set.of(), aeIds(diagnostics.finalPreview().items()));
        assertEquals(Set.of(), aeIds(rolledItems(access, PlanetType.SUPER_EARTH)));
    }

    private static Set<ResourceLocation> rolledItems(RegistryAccess access, PlanetType planet) {
        Set<ResourceLocation> outputs = new HashSet<>();
        int candidates = PlanetaryResource.preview(planet.id(), access).items().size();
        for (int index = 0; index < candidates; index++) {
            var output = PlanetaryResource.roll(planet.id(), new CandidateRandom(index), access);
            if (!output.item().isEmpty()) outputs.add(BuiltInRegistries.ITEM.getKey(output.item().getItem()));
        }
        return outputs;
    }

    private static Set<ResourceLocation> aeIds(Iterable<ResourceLocation> resources) {
        Set<ResourceLocation> result = new HashSet<>();
        for (ResourceLocation id : resources) if (id.getNamespace().equals("ae2")) result.add(id);
        return Set.copyOf(result);
    }

    private static ResourceLocation ae(String path) {
        return ResourceLocation.fromNamespaceAndPath("ae2", path);
    }

    private static JsonElement readAeData(String path) throws Exception {
        try (var stream = MeteoriteStructure.class.getResourceAsStream("/data/ae2/" + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static ILoadedConfig loaded(CommentedConfig config) throws ReflectiveOperationException {
        var constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                .getDeclaredConstructor(CommentedConfig.class, Path.class, ModConfig.class);
        constructor.setAccessible(true);
        return (ILoadedConfig) constructor.newInstance(config, null, null);
    }

    private static void registerResources() {
        GameData.unfreezeData();
        try {
            Set<ResourceLocation> blockIds = new HashSet<>(ALL_NATURAL);
            blockIds.addAll(SYNTHETIC_BLOCKS);
            for (ResourceLocation id : blockIds) {
                if (BuiltInRegistries.BLOCK.containsKey(id)) continue;
                Block block = Registry.register(BuiltInRegistries.BLOCK, id,
                        new Block(Block.Properties.ofFullCopy(Blocks.STONE)));
                BlockItem item = new BlockItem(block, new Item.Properties());
                item.registerBlocks(Item.BY_BLOCK, item);
                Registry.register(BuiltInRegistries.ITEM, id, item);
            }
            for (ResourceLocation id : NON_BLOCK_MATERIALS) {
                if (!BuiltInRegistries.ITEM.containsKey(id)) {
                    Registry.register(BuiltInRegistries.ITEM, id, new Item(new Item.Properties()));
                }
            }
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    private static final class RuntimeState implements AutoCloseable {
        private final AEConfig originalAe = AEConfig.instance();
        private final ILoadedConfig originalPlanetary = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig")
                .get(DCPConfig.SPEC);
        private final Object definitions = field(PlanetDefinitionRegistry.class, "definitions").get(null);
        private final AEConfig config;
        private final ModConfigSpec.BooleanValue flawlessOnly;

        private RuntimeState(boolean flawless, List<String> disabled) throws ReflectiveOperationException {
            try {
                CommentedConfig defaults = CommentedConfig.inMemory();
                DCPConfig.SPEC.correct(defaults);
                defaults.set(List.of("planetaryResources", "disabledOres"), disabled);
                DCPConfig.SPEC.acceptConfig(loaded(defaults));
                AEConfig.register(new ConfigContainer());
                config = AEConfig.instance();
                Object common = field(AEConfig.class, "common").get(config);
                flawlessOnly = (ModConfigSpec.BooleanValue) field(common.getClass(), "spawnFlawlessOnly").get(common);
                flawlessOnly.set(flawless);
                registerResources();
                PlanetaryResource.invalidateRuntimeCaches();
            } catch (ReflectiveOperationException | RuntimeException | Error exception) {
                close();
                throw exception;
            }
        }

        @Override
        public void close() throws ReflectiveOperationException {
            DCPConfig.SPEC.acceptConfig(originalPlanetary);
            field(AEConfig.class, "instance").set(null, originalAe);
            PlanetaryResource.invalidateRuntimeCaches();
            field(PlanetDefinitionRegistry.class, "definitions").set(null, definitions);
        }
    }

    private static final class ConfigContainer extends ModContainer {
        private final IEventBus eventBus = BusBuilder.builder().build();

        private ConfigContainer() {
            super((IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(), new Class<?>[]{IModInfo.class},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getModId" -> "ae2";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        case "toString" -> "AE2ConfigFixture";
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
        }

        @Override
        public IEventBus getEventBus() {
            return eventBus;
        }

        @Override
        public void registerConfig(ModConfig.Type type, IConfigSpec specification) {
            ModConfigSpec spec = (ModConfigSpec) specification;
            CommentedConfig defaults = CommentedConfig.inMemory();
            spec.correct(defaults);
            try {
                spec.acceptConfig(loaded(defaults));
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    private enum StructureMode {
        ENABLED, MISSING_SET_REGISTRY, EMPTY_SET_REGISTRY, EMPTY_BIOMES, ZERO_WEIGHT, OTHER_STRUCTURE
    }

    private static final class RegistryFixture {
        private final RegistryAccess access;
        private final Structure structure;
        private final StructureSet structureSet;

        private RegistryFixture(StructureMode mode) throws Exception {
            MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
            MappedRegistry<Structure> structures = new MappedRegistry<>(Registries.STRUCTURE, Lifecycle.stable());
            MappedRegistry<StructureSet> sets = new MappedRegistry<>(Registries.STRUCTURE_SET, Lifecycle.stable());
            Biome biome = new Biome.BiomeBuilder().hasPrecipitation(false).temperature(0.5F).downfall(0.0F)
                    .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                            .skyColor(0).build())
                    .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
            ResourceLocation biomeId = ResourceLocation.parse("dyson_resource_test:meteorite_overworld");
            Registry.register(biomes, biomeId, biome);
            var biomeHolder = biomes.getHolder(biomeId).orElseThrow();
            var biomeTagData = readAeData("tags/worldgen/biome/has_meteorites.json").getAsJsonObject()
                    .getAsJsonArray("values").get(0).getAsJsonObject();
            assertEquals("#minecraft:is_overworld", biomeTagData.get("id").getAsString());
            assertFalse(biomeTagData.get("required").getAsBoolean());
            TagKey<Biome> tag = TagKey.create(Registries.BIOME, ae("has_meteorites"));
            biomes.bindTags(Map.of(tag, mode == StructureMode.EMPTY_BIOMES ? List.of() : List.of(biomeHolder)));
            List<Registry<?>> registries = new ArrayList<>(BuiltInRegistries.REGISTRY.stream().toList());
            registries.add(biomes);
            registries.add(structures);
            if (mode != StructureMode.MISSING_SET_REGISTRY) registries.add(sets);
            access = new RegistryAccess.ImmutableRegistryAccess(registries);
            var ops = access.createSerializationContext(JsonOps.INSTANCE);
            var structureData = readAeData("worldgen/structure/meteorite.json");
            assertEquals("ae2:ae2mtrt", structureData.getAsJsonObject().get("type").getAsString());
            Structure decoded = MeteoriteStructure.CODEC.codec().parse(ops, structureData).getOrThrow();
            structure = mode == StructureMode.OTHER_STRUCTURE
                    ? new BuriedTreasureStructure(new Structure.StructureSettings(decoded.biomes())) : decoded;
            Registry.register(structures, METEORITE, structure);
            StructureSet decodedSet = StructureSet.DIRECT_CODEC.parse(ops,
                    readAeData("worldgen/structure_set/meteorite.json")).getOrThrow();
            structureSet = mode == StructureMode.ZERO_WEIGHT
                    ? new StructureSet(List.of(StructureSet.entry(Holder.direct(structure), 0)), decodedSet.placement())
                    : decodedSet;
            if (mode != StructureMode.MISSING_SET_REGISTRY && mode != StructureMode.EMPTY_SET_REGISTRY) {
                Registry.register(sets, METEORITE, structureSet);
            }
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
