package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.worldgen.meteorite.MeteoriteStructure;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasureStructure;
import org.junit.jupiter.api.Test;

class NaturalStructureResourcesTest {
    @Test
    void actualAe2MeteoriteClassRequiresAnEnabledStructureSetAndNonemptyBiomes() {
        Structure meteorite = new MeteoriteStructure(settings(true));
        assertTrue(NaturalStructureResources.hasMeteorites(List.of(structureSet(meteorite, 1))));
        assertFalse(NaturalStructureResources.hasMeteorites(List.of()));
        assertFalse(NaturalStructureResources.hasMeteorites(List.of(structureSet(meteorite, 0))));
        assertFalse(NaturalStructureResources.hasMeteorites(List.of(
                structureSet(new MeteoriteStructure(settings(false)), 1))));
        assertFalse(NaturalStructureResources.hasMeteorites(List.of(
                structureSet(new BuriedTreasureStructure(settings(true)), 1))));
    }

    @Test
    void meteoriteOutputsMatchAe2PlacerAndRespectFlawlessOnlyWithoutInventingCraftedBlocks() {
        Set<ResourceLocation> flawless = NaturalStructureResources.meteoriteBlockIds(true);
        Set<ResourceLocation> ordinary = NaturalStructureResources.meteoriteBlockIds(false);
        assertEquals(Set.of(ae("sky_stone_block"), ae("flawless_budding_quartz"), ae("small_quartz_bud"),
                ae("medium_quartz_bud"), ae("large_quartz_bud")), flawless);
        assertEquals(9, ordinary.size());
        assertTrue(ordinary.containsAll(flawless));
        assertTrue(ordinary.containsAll(Set.of(ae("quartz_block"), ae("damaged_budding_quartz"),
                ae("chipped_budding_quartz"), ae("flawed_budding_quartz"))));
        for (String synthetic : List.of("fluix_block", "fluix_crystal", "certus_quartz_crystal",
                "sky_stone_chest", "sky_stone_brick", "inscriber", "quartz_cluster")) {
            assertFalse(ordinary.contains(ae(synthetic)));
        }
    }

    private static ResourceLocation ae(String path) {
        return ResourceLocation.fromNamespaceAndPath("ae2", path);
    }

    private static StructureSet structureSet(Structure structure, int weight) {
        return new StructureSet(List.of(StructureSet.entry(Holder.direct(structure), weight)),
                new RandomSpreadStructurePlacement(32, 8, RandomSpreadType.LINEAR, 124895654));
    }

    private static Structure.StructureSettings settings(boolean withBiome) {
        Biome biome = new Biome.BiomeBuilder().hasPrecipitation(false).temperature(0.5F).downfall(0.0F)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                        .skyColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
        return new Structure.StructureSettings(withBiome ? HolderSet.direct(Holder.direct(biome)) : HolderSet.empty());
    }
}
