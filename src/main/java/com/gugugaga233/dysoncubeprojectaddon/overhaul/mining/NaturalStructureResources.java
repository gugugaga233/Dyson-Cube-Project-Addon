package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.StructureSet;

final class NaturalStructureResources {
    private NaturalStructureResources() {
    }

    static boolean hasMeteorites(Iterable<StructureSet> sets) {
        for (StructureSet set : sets) {
            for (StructureSet.StructureSelectionEntry entry : set.structures()) {
                var structure = entry.structure().value();
                if (entry.weight() > 0 && structure.biomes().size() > 0
                        && structure.getClass().getName().equals("appeng.worldgen.meteorite.MeteoriteStructure")) {
                    return true;
                }
            }
        }
        return false;
    }

    static Set<ResourceLocation> meteoriteBlockIds(boolean flawlessOnly) {
        Set<ResourceLocation> blocks = new LinkedHashSet<>();
        for (String path : new String[]{"sky_stone_block", "flawless_budding_quartz", "small_quartz_bud",
                "medium_quartz_bud", "large_quartz_bud"}) {
            blocks.add(ResourceLocation.fromNamespaceAndPath("ae2", path));
        }
        if (!flawlessOnly) {
            for (String path : new String[]{"quartz_block", "damaged_budding_quartz", "chipped_budding_quartz",
                    "flawed_budding_quartz"}) {
                blocks.add(ResourceLocation.fromNamespaceAndPath("ae2", path));
            }
        }
        return Set.copyOf(blocks);
    }
}
