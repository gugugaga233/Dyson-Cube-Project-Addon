package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Temporarily replaces the global config and fluid registry tags")
class PlanetaryResourceRuntimeTest {
    private static final Field REGISTRY_TAGS_FIELD = registryTagsField();
    private static final TagKey<Fluid> TEST_FLUID_TAG = TagKey.create(Registries.FLUID,
            ResourceLocation.fromNamespaceAndPath("dysoncubeprojectaddon", "runtime_test_planetary_fluids"));
    private static final TagKey<Item> TEST_ITEM_ORE_TAG = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "ores"));
    private static final TagKey<Block> TEST_BLOCK_ORE_TAG = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("c", "ores"));
    private static final ResourceLocation WATER_ID = BuiltInRegistries.FLUID.getKey(Fluids.WATER);
    private static final ResourceLocation LAVA_ID = BuiltInRegistries.FLUID.getKey(Fluids.LAVA);

    @Test
    void fluidTagSourcesReachPreviewAndRollWhileFlowingMembersAreDeduplicated() {
        try (RuntimeState ignored = captureRuntimeState()) {
            installRuntimeConfig(List.of("silicate|dysoncubeprojectaddon:runtime_test_planetary_fluids|1000000"),
                    List.of(), List.of());
            bindTestFluidTag(Fluids.WATER, Fluids.FLOWING_WATER, Fluids.LAVA, Fluids.FLOWING_LAVA);
            PlanetaryResource.invalidateRuntimeCaches();

            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(PlanetType.SILICATE);
            assertEquals(Set.of(WATER_ID, LAVA_ID), new HashSet<>(preview.fluids()));
            assertEquals(preview.fluids().size(), new HashSet<>(preview.fluids()).size());

            PlanetaryResource.Output output = PlanetaryResource.roll(
                    PlanetType.SILICATE, new LastCandidateRandom());
            assertTrue(output.isFluid());
            assertEquals(LAVA_ID, BuiltInRegistries.FLUID.getKey(output.fluid().getFluid()));
        }
    }

    @Test
    void explicitFluidOverrideIsPreviewedAndRolledUnlessDisabled() {
        try (RuntimeState ignored = captureRuntimeState()) {
            installRuntimeConfig(List.of(), List.of("ocean_planet|minecraft:lava|1000000"), List.of());
            PlanetaryResource.invalidateRuntimeCaches();

            assertTrue(PlanetaryResource.preview(PlanetType.OCEAN_PLANET).fluids().contains(LAVA_ID));
            PlanetaryResource.Output enabledOutput = PlanetaryResource.roll(
                    PlanetType.OCEAN_PLANET, new LastCandidateRandom());
            assertTrue(enabledOutput.isFluid());
            assertEquals(LAVA_ID, BuiltInRegistries.FLUID.getKey(enabledOutput.fluid().getFluid()));

            installRuntimeConfig(List.of(), List.of("ocean_planet|minecraft:lava|1000000"),
                    List.of("ocean_planet|minecraft:lava"));
            PlanetaryResource.invalidateRuntimeCaches();

            assertFalse(PlanetaryResource.preview(PlanetType.OCEAN_PLANET).fluids().contains(LAVA_ID));
            assertFalse(PlanetaryResource.roll(PlanetType.OCEAN_PLANET, new LastCandidateRandom()).isFluid());
        }
    }

    @Test
    void invalidatingRuntimeCachesRefreshesPreviewAfterFluidTagMembershipChanges() {
        try (RuntimeState ignored = captureRuntimeState()) {
            installRuntimeConfig(List.of("silicate|dysoncubeprojectaddon:runtime_test_planetary_fluids|1000000"),
                    List.of(), List.of());
            bindTestFluidTag(Fluids.WATER);
            PlanetaryResource.invalidateRuntimeCaches();

            assertEquals(List.of(WATER_ID), PlanetaryResource.preview(PlanetType.SILICATE).fluids());

            bindTestFluidTag(Fluids.LAVA);
            PlanetaryResource.invalidateRuntimeCaches();

            assertEquals(List.of(LAVA_ID), PlanetaryResource.preview(PlanetType.SILICATE).fluids());
            PlanetaryResource.Output output = PlanetaryResource.roll(
                    PlanetType.SILICATE, new LastCandidateRandom());
            assertEquals(LAVA_ID, BuiltInRegistries.FLUID.getKey(output.fluid().getFluid()));
        }
    }

    @Test
    void oreTagsDoNotTurnCrystalClustersIntoNaturalOreCandidates() {
        try (RuntimeState ignored = captureRuntimeState()) {
            installRuntimeConfig(List.of(), List.of(), List.of());
            bindTestOreTags(Blocks.AMETHYST_CLUSTER);
            PlanetaryResource.invalidateRuntimeCaches();

            PlanetaryResource.ResourcePreview preview = PlanetaryResource.preview(PlanetType.SYMBIOTIC);
            assertFalse(preview.items().contains(BuiltInRegistries.ITEM.getKey(Blocks.AMETHYST_CLUSTER.asItem())));
        }
    }

    @Test
    void oilSourceTagsReachFluidPlanetsWithoutAddingFluidsToEveryPlanet() {
        try (RuntimeState ignored = captureRuntimeState()) {
            installRuntimeConfig(List.of(), List.of(), List.of());
            Map<TagKey<Fluid>, List<Holder<Fluid>>> tags = snapshotFluidTags();
            tags.put(TagKey.create(Registries.FLUID, ResourceLocation.parse("c:oil")), List.of(
                    BuiltInRegistries.FLUID.getHolder(LAVA_ID).orElseThrow(),
                    BuiltInRegistries.FLUID.getHolder(BuiltInRegistries.FLUID.getKey(Fluids.FLOWING_LAVA))
                            .orElseThrow()));
            BuiltInRegistries.FLUID.bindTags(tags);
            PlanetaryResource.invalidateRuntimeCaches();

            assertTrue(PlanetaryResource.preview(PlanetType.OCEAN_PLANET).fluids().contains(LAVA_ID));
            assertTrue(PlanetaryResource.preview(PlanetType.DESERT_PLANET).fluids().contains(LAVA_ID));
            assertFalse(PlanetaryResource.preview(PlanetType.OCEAN_PLANET).fluids().contains(
                    BuiltInRegistries.FLUID.getKey(Fluids.FLOWING_LAVA)));
            assertTrue(PlanetaryResource.preview(PlanetType.SILICATE).fluids().isEmpty());
        }
    }

    @Test
    void explicitOreOverrideIsHonoredUnlessTheSameOreIsDisabled() {
        try (RuntimeState ignored = captureRuntimeState()) {
            ResourceLocation diamondId = BuiltInRegistries.ITEM.getKey(net.minecraft.world.item.Items.DIAMOND);
            installRuntimeConfig(List.of(), List.of(), List.of(),
                    List.of("silicate|" + diamondId + "|10"), List.of());
            PlanetaryResource.invalidateRuntimeCaches();

            assertTrue(PlanetaryResource.preview(PlanetType.SILICATE).items().contains(diamondId));

            installRuntimeConfig(List.of(), List.of(), List.of(),
                    List.of("silicate|" + diamondId + "|10"), List.of("silicate|" + diamondId));
            PlanetaryResource.invalidateRuntimeCaches();

            assertFalse(PlanetaryResource.preview(PlanetType.SILICATE).items().contains(diamondId));
        }
    }

    private static void installRuntimeConfig(List<String> fluidTags, List<String> fluidOverrides,
                                             List<String> disabledFluids) {
        installRuntimeConfig(fluidTags, fluidOverrides, disabledFluids, List.of(), List.of());
    }

    private static void installRuntimeConfig(List<String> fluidTags, List<String> fluidOverrides,
                                             List<String> disabledFluids, List<String> oreOverrides,
                                             List<String> disabledOres) {
        CommentedConfig root = CommentedConfig.inMemory();
        CommentedConfig planetaryResources = CommentedConfig.inMemory();
        planetaryResources.set("fluidTags", fluidTags);
        planetaryResources.set("fluidOverrides", fluidOverrides);
        planetaryResources.set("disabledFluids", disabledFluids);
        planetaryResources.set("oreOverrides", oreOverrides);
        planetaryResources.set("disabledOres", disabledOres);
        root.set("planetaryResources", planetaryResources);
        DCPConfig.SPEC.correct(root);
        assertTrue(DCPConfig.SPEC.isCorrect(root));
        DCPConfig.SPEC.acceptConfig(loadedConfig(root));
    }

    private static ILoadedConfig loadedConfig(CommentedConfig config) {
        try {
            Class<?> loadedConfigType = Class.forName("net.neoforged.fml.config.LoadedConfig");
            var constructor = loadedConfigType.getDeclaredConstructor(CommentedConfig.class,
                    java.nio.file.Path.class,
                    Class.forName("net.neoforged.fml.config.ModConfig"));
            constructor.setAccessible(true);
            return (ILoadedConfig) constructor.newInstance(config, null, null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not create a temporary loaded config", exception);
        }
    }

    private static void bindTestFluidTag(Fluid... fluids) {
        Map<TagKey<Fluid>, List<Holder<Fluid>>> tags = snapshotFluidTags();
        List<Holder<Fluid>> members = new ArrayList<>(fluids.length);
        for (Fluid fluid : fluids) {
            members.add(BuiltInRegistries.FLUID.getHolder(BuiltInRegistries.FLUID.getKey(fluid)).orElseThrow());
        }
        tags.put(TEST_FLUID_TAG, List.copyOf(members));
        BuiltInRegistries.FLUID.bindTags(tags);
    }

    private static void bindTestOreTags(Block... blocks) {
        Map<TagKey<Item>, List<Holder<Item>>> itemTags = snapshotTags(BuiltInRegistries.ITEM);
        Map<TagKey<Block>, List<Holder<Block>>> blockTags = snapshotTags(BuiltInRegistries.BLOCK);
        List<Holder<Item>> itemMembers = new ArrayList<>(blocks.length);
        List<Holder<Block>> blockMembers = new ArrayList<>(blocks.length);
        for (Block block : blocks) {
            itemMembers.add(BuiltInRegistries.ITEM.getHolder(BuiltInRegistries.ITEM.getKey(block.asItem()))
                    .orElseThrow());
            blockMembers.add(BuiltInRegistries.BLOCK.getHolder(BuiltInRegistries.BLOCK.getKey(block))
                    .orElseThrow());
        }
        itemTags.put(TEST_ITEM_ORE_TAG, List.copyOf(itemMembers));
        blockTags.put(TEST_BLOCK_ORE_TAG, List.copyOf(blockMembers));
        BuiltInRegistries.ITEM.bindTags(itemTags);
        BuiltInRegistries.BLOCK.bindTags(blockTags);
    }

    private static <T> Map<TagKey<T>, List<Holder<T>>> snapshotTags(Registry<T> registry) {
        Map<TagKey<T>, List<Holder<T>>> tags = new LinkedHashMap<>();
        registry.getTags().forEach(pair -> {
            List<Holder<T>> members = new ArrayList<>();
            pair.getSecond().forEach(members::add);
            tags.put(pair.getFirst(), List.copyOf(members));
        });
        return tags;
    }

    private static Map<TagKey<Fluid>, List<Holder<Fluid>>> snapshotFluidTags() {
        Map<TagKey<Fluid>, List<Holder<Fluid>>> tags = new LinkedHashMap<>();
        BuiltInRegistries.FLUID.getTags().forEach(pair -> {
            List<Holder<Fluid>> members = new ArrayList<>();
            pair.getSecond().forEach(members::add);
            tags.put(pair.getFirst(), List.copyOf(members));
        });
        return tags;
    }

    private static ILoadedConfig currentLoadedConfig() {
        try {
            Field field = ModConfigSpec.class.getDeclaredField("loadedConfig");
            field.setAccessible(true);
            return (ILoadedConfig) field.get(DCPConfig.SPEC);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not preserve the original config state", exception);
        }
    }

    private static Field registryTagsField() {
        try {
            Field field = MappedRegistry.class.getDeclaredField("tags");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not preserve the original fluid registry tags", exception);
        }
    }

    private static RuntimeState captureRuntimeState() {
        Map<TagKey<Fluid>, List<Holder<Fluid>>> originalTags = snapshotFluidTags();
        try {
            return new RuntimeState(currentLoadedConfig(), originalTags,
                    REGISTRY_TAGS_FIELD.get(BuiltInRegistries.FLUID),
                    snapshotTags(BuiltInRegistries.ITEM), REGISTRY_TAGS_FIELD.get(BuiltInRegistries.ITEM),
                    snapshotTags(BuiltInRegistries.BLOCK), REGISTRY_TAGS_FIELD.get(BuiltInRegistries.BLOCK));
        } catch (IllegalAccessException exception) {
            throw new AssertionError("Could not preserve the original fluid registry tags", exception);
        }
    }

    private static final class RuntimeState implements AutoCloseable {
        private final ILoadedConfig originalConfig;
        private final Map<TagKey<Fluid>, List<Holder<Fluid>>> originalTags;
        private final Object originalRegistryTags;
        private final Map<TagKey<Item>, List<Holder<Item>>> originalItemTags;
        private final Object originalItemRegistryTags;
        private final Map<TagKey<Block>, List<Holder<Block>>> originalBlockTags;
        private final Object originalBlockRegistryTags;

        private RuntimeState(ILoadedConfig originalConfig,
                             Map<TagKey<Fluid>, List<Holder<Fluid>>> originalTags,
                             Object originalRegistryTags,
                             Map<TagKey<Item>, List<Holder<Item>>> originalItemTags,
                             Object originalItemRegistryTags,
                             Map<TagKey<Block>, List<Holder<Block>>> originalBlockTags,
                             Object originalBlockRegistryTags) {
            this.originalConfig = originalConfig;
            this.originalTags = originalTags;
            this.originalRegistryTags = originalRegistryTags;
            this.originalItemTags = originalItemTags;
            this.originalItemRegistryTags = originalItemRegistryTags;
            this.originalBlockTags = originalBlockTags;
            this.originalBlockRegistryTags = originalBlockRegistryTags;
        }

        @Override
        public void close() {
            try {
                BuiltInRegistries.FLUID.bindTags(originalTags);
            } finally {
                try {
                    REGISTRY_TAGS_FIELD.set(BuiltInRegistries.FLUID, originalRegistryTags);
                } catch (IllegalAccessException exception) {
                    throw new AssertionError("Could not restore the original fluid registry tags", exception);
                } finally {
                    try {
                        BuiltInRegistries.ITEM.bindTags(originalItemTags);
                    } finally {
                        try {
                            REGISTRY_TAGS_FIELD.set(BuiltInRegistries.ITEM, originalItemRegistryTags);
                            BuiltInRegistries.BLOCK.bindTags(originalBlockTags);
                            REGISTRY_TAGS_FIELD.set(BuiltInRegistries.BLOCK, originalBlockRegistryTags);
                        } catch (IllegalAccessException exception) {
                            throw new AssertionError("Could not restore the original item/block registry tags",
                                    exception);
                        } finally {
                            try {
                                DCPConfig.SPEC.acceptConfig(originalConfig);
                            } finally {
                                PlanetaryResource.invalidateRuntimeCaches();
                            }
                        }
                    }
                }
            }
        }
    }

    private static final class LastCandidateRandom extends Random {
        private static final long serialVersionUID = 1L;

        @Override
        public long nextLong(long bound) {
            return bound - 1;
        }

        @Override
        public int nextInt(int bound) {
            return bound - 1;
        }
    }
}
