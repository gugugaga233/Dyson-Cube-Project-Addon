package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

class PlanetaryResourceTest {
    @Test
    void worldgenCandidatesReachTheSamePoolForPreviewAndActualRolls() {
        var configured = List.of(Items.NETHER_QUARTZ_ORE, Items.NETHER_QUARTZ_ORE, Items.DEEPSLATE_IRON_ORE,
                Items.ANCIENT_DEBRIS, Items.DIAMOND);
        var carbon = PlanetaryResource.snapshot(PlanetType.CARBON, configured);
        var metal = PlanetaryResource.snapshot(PlanetType.IRON_PLANET, configured);
        assertTrue(carbon.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.NETHER_QUARTZ_ORE)));
        assertFalse(carbon.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE)));
        assertFalse(carbon.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.DEEPSLATE_IRON_ORE)));
        assertFalse(carbon.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND)));
        assertTrue(metal.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.DEEPSLATE_IRON_ORE)));
        assertTrue(metal.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.ANCIENT_DEBRIS)));
        var random = new Random(9183L);
        var harvested = new HashSet<ResourceLocation>();
        for (int attempt = 0; attempt < 1024; attempt++) {
            harvested.add(BuiltInRegistries.ITEM.getKey(carbon.roll(random).item().getItem()));
        }
        assertEquals(Set.copyOf(carbon.preview().items()), harvested);
        var reloaded = PlanetaryResource.snapshot(PlanetType.CARBON, List.of());
        assertFalse(reloaded.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.NETHER_QUARTZ_ORE)));
        assertTrue(carbon.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.NETHER_QUARTZ_ORE)));
    }

    @Test
    void oreModesPartitionPreviewAndDropsAndKeepUnmappedGregTechOres() {
        var gregTech = new GregTechOreVeins.OreOutputs(Set.of(Items.LAPIS_ORE, Items.DIAMOND_ORE),
                Map.of(Items.LAPIS_ORE, Items.LAPIS_LAZULI));
        var rawId = BuiltInRegistries.ITEM.getKey(Items.LAPIS_LAZULI);
        var diamondOreId = BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE);
        var quartzOreId = BuiltInRegistries.ITEM.getKey(Items.NETHER_QUARTZ_ORE);
        var naturalOres = List.of(Items.LAPIS_ORE, Items.DIAMOND_ORE, Items.NETHER_QUARTZ_ORE);
        var pools = PlanetaryResource.miningPools(PlanetType.CARBON, naturalOres,
                PlanetaryResource.ResourceRules.EMPTY, gregTech);
        assertEquals(Set.of(rawId, diamondOreId), Set.copyOf(pools.preview(MiningOreMode.GREGTECH).items()));
        assertTrue(pools.preview(MiningOreMode.NORMAL).items().contains(quartzOreId));
        assertFalse(pools.preview(MiningOreMode.NORMAL).items().contains(BuiltInRegistries.ITEM.getKey(Items.LAPIS_ORE)));
        assertTrue(java.util.Collections.disjoint(pools.preview(MiningOreMode.NORMAL).items(),
                pools.preview(MiningOreMode.GREGTECH).items()));
        for (MiningOreMode mode : MiningOreMode.values()) {
            var random = new Random(9183L);
            var harvested = new HashSet<ResourceLocation>();
            for (int attempt = 0; attempt < 1024; attempt++) {
                harvested.add(BuiltInRegistries.ITEM.getKey(pools.roll(mode, random).item().getItem()));
            }
            assertEquals(Set.copyOf(pools.preview(mode).items()), harvested);
        }
        var absent = PlanetaryResource.miningPools(PlanetType.CARBON, List.of(Items.NETHER_QUARTZ_ORE),
                PlanetaryResource.ResourceRules.EMPTY, gregTech);
        assertTrue(absent.preview(MiningOreMode.GREGTECH).items().isEmpty());
        assertTrue(absent.roll(MiningOreMode.GREGTECH, new Random(1L)).item().isEmpty());
    }

    @Test
    void oreModeKeepsTheSameFluidDrawEvenWithoutGregTechOres() {
        var type = PlanetType.LAVA_PLANET;
        var rules = new PlanetaryResource.ResourceRules(List.of(),
                List.of(), List.of("lava_planet|minecraft:water|45"), List.of(), List.of());
        var naturalOres = List.of(Items.REDSTONE_ORE);
        var base = PlanetaryResource.snapshot(type, naturalOres, rules);
        var pools = PlanetaryResource.miningPools(type, naturalOres, rules, GregTechOreVeins.OreOutputs.EMPTY);
        assertFalse(PlanetaryResource.isGregTechMiningAvailable());
        assertTrue(pools.preview(MiningOreMode.GREGTECH).items().isEmpty());
        assertEquals(base.preview().fluids(), pools.preview(MiningOreMode.NORMAL).fluids());
        assertEquals(base.preview().fluids(), pools.preview(MiningOreMode.GREGTECH).fluids());
        var seeds = new Random(328190L);
        int fluidDraws = 0;
        for (int attempt = 0; attempt < 1024; attempt++) {
            long seed = seeds.nextLong();
            var expected = base.roll(new Random(seed));
            for (MiningOreMode mode : MiningOreMode.values()) {
                var actual = pools.roll(mode, new Random(seed));
                assertEquals(expected.fluid().getFluid(), actual.fluid().getFluid());
                assertEquals(expected.fluid().getAmount(), actual.fluid().getAmount());
            }
            if (expected.isFluid()) fluidDraws++;
        }
        assertTrue(fluidDraws > 0 && fluidDraws < 1024);
    }

    @Test
    void disabledOreAndDisabledRawDropBothSuppressAutomaticGregTechOutput() {
        var gregTech = new GregTechOreVeins.OreOutputs(Set.of(Items.LAPIS_ORE),
                Map.of(Items.LAPIS_ORE, Items.LAPIS_LAZULI));
        for (String disabled : List.of("minecraft:lapis_ore", "minecraft:lapis_lazuli")) {
            var rules = new PlanetaryResource.ResourceRules(List.of(), List.of("carbon|" + disabled),
                    List.of(), List.of(), List.of());
            var pools = PlanetaryResource.miningPools(PlanetType.CARBON, List.of(Items.LAPIS_ORE), rules, gregTech);
            assertTrue(pools.preview(MiningOreMode.GREGTECH).items().isEmpty());
            assertFalse(pools.preview(MiningOreMode.NORMAL).items().contains(BuiltInRegistries.ITEM.getKey(Items.LAPIS_ORE)));
        }
    }

    @Test
    void scriptedVeinsRequireAnExistingDimension() {
        ResourceKey<Level> scriptedDimension = ResourceKey.create(Registries.DIMENSION,
                new ResourceLocation("kubejs", "ancient_world"));
        assertFalse(GregTechOreVeins.matchesDimension(Set.of(scriptedDimension), Set.of(Level.OVERWORLD)));
        assertTrue(GregTechOreVeins.matchesDimension(Set.of(scriptedDimension), Set.of(Level.OVERWORLD, scriptedDimension)));
        assertFalse(GregTechOreVeins.matchesDimension(Set.of(), Set.of(Level.OVERWORLD)));
    }

    @Test
    void resourceRulesReplaceWeightsAndDisabledEntriesCannotReturnThroughOverrides() {
        var rules = new PlanetaryResource.ResourceRules(
                List.of("carbon|minecraft:iron_ore|1000000", "carbon|minecraft:diamond_ore|100",
                        "iron_planet|minecraft:stone|100"),
                List.of("carbon|minecraft:diamond_ore"),
                List.of("carbon|minecraft:water|100", "carbon|minecraft:flowing_lava|100"), List.of(),
                List.of("carbon|minecraft:water"));
        var pool = PlanetaryResource.snapshot(PlanetType.CARBON, List.of(Items.DIAMOND_ORE), rules);
        assertTrue(pool.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.IRON_ORE)));
        assertFalse(pool.preview().items().contains(BuiltInRegistries.ITEM.getKey(Items.DIAMOND_ORE)));
        assertTrue(pool.preview().fluids().isEmpty());
        assertEquals(Items.IRON_ORE, pool.roll(new Random(551L)).item().getItem());
    }

    @Test
    void disablingTheWholePoolDoesNotProduceAnInvisibleFallback() {
        var rules = new PlanetaryResource.ResourceRules(List.of(),
                List.of("carbon|minecraft:stone", "carbon|minecraft:deepslate"), List.of(), List.of(), List.of());
        var pool = PlanetaryResource.snapshot(PlanetType.CARBON, List.of(), rules);
        assertTrue(pool.preview().items().isEmpty());
        assertTrue(pool.roll(new Random(1L)).item().isEmpty());
    }

    @Test
    void stablePlanetFluidEntriesReachPreviewAndHarvestInBothOreModes() {
        var water = BuiltInRegistries.FLUID.getKey(Fluids.WATER);
        var lava = BuiltInRegistries.FLUID.getKey(Fluids.LAVA);
        for (var type : List.of(PlanetType.DESERT_PLANET, PlanetType.ICE_PLANET, PlanetType.HOT_JUPITER,
                PlanetType.COLD_JUPITER, PlanetType.SUPER_JUPITER, PlanetType.HOT_NEPTUNE, PlanetType.MINI_NEPTUNE)) {
            var pools = PlanetaryResource.miningPools(type, List.of(), PlanetaryResource.ResourceRules.EMPTY,
                    GregTechOreVeins.OreOutputs.EMPTY);
            assertTrue(pools.preview(MiningOreMode.NORMAL).fluids().contains(water), type.name());
            assertEquals(pools.preview(MiningOreMode.NORMAL).fluids(), pools.preview(MiningOreMode.GREGTECH).fluids());
            int harvested = 0;
            for (int seed = 0; seed < 256; seed++) {
                var normal = pools.roll(MiningOreMode.NORMAL, new Random(seed * 3331L));
                var gregTech = pools.roll(MiningOreMode.GREGTECH, new Random(seed * 3331L));
                assertEquals(normal.fluid().getFluid(), gregTech.fluid().getFluid(), type.name());
                if (normal.isFluid()) harvested++;
            }
            assertTrue(harvested > 0, type.name());
        }
        var lavaPreview = PlanetaryResource.preview(PlanetType.LAVA_PLANET);
        assertTrue(lavaPreview.fluids().contains(lava));
        assertTrue(lavaPreview.fluids().contains(water));
    }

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
}

