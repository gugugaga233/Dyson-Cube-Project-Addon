package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

final class BiologicalBuiltinLootMatrices {
    private static final String DATA = """
            {
            "allay":{"drops":[]},
            "armadillo":{"drops":[]},
            "axolotl":{"drops":[]},
            "bat":{"drops":[]},
            "bee":{"drops":[]},
            "blaze":{"drops":[{"id":"minecraft:blaze_rod","count":1}]},
            "bogged":{"drops":[{"id":"minecraft:arrow","count":1},{"id":"minecraft:bone","count":1},{"id":"minecraft:tipped_arrow","count":1,"components":{"minecraft:potion_contents":{"potion":"minecraft:poison"}}}]},
            "breeze":{"drops":[{"id":"minecraft:breeze_rod","count":1}]},
            "camel":{"drops":[]},
            "cat":{"drops":[{"id":"minecraft:string","count":1}]},
            "cave_spider":{"drops":[{"id":"minecraft:spider_eye","count":1},{"id":"minecraft:string","count":1}]},
            "chicken":{"drops":[{"id":"minecraft:chicken","count":1},{"id":"minecraft:feather","count":1}]},
            "cod":{"drops":[{"id":"minecraft:bone_meal","count":1},{"id":"minecraft:cod","count":1}]},
            "cow":{"drops":[{"id":"minecraft:beef","count":1},{"id":"minecraft:leather","count":1}]},
            "creeper":{"drops":[{"id":"minecraft:gunpowder","count":1}]},
            "dolphin":{"drops":[{"id":"minecraft:cod","count":1}]},
            "donkey":{"drops":[{"id":"minecraft:leather","count":1}]},
            "drowned":{"drops":[{"id":"minecraft:copper_ingot","count":1},{"id":"minecraft:rotten_flesh","count":1}]},
            "elder_guardian":{"drops":[{"id":"minecraft:cod","count":1},{"id":"minecraft:prismarine_crystals","count":1},{"id":"minecraft:prismarine_shard","count":1},{"id":"minecraft:tide_armor_trim_smithing_template","count":1},{"id":"minecraft:wet_sponge","count":1}]},
            "ender_dragon":{"drops":[]},
            "enderman":{"drops":[{"id":"minecraft:ender_pearl","count":1}]},
            "endermite":{"drops":[]},
            "evoker":{"drops":[{"id":"minecraft:emerald","count":1},{"id":"minecraft:totem_of_undying","count":1}]},
            "fox":{"drops":[]},
            "frog":{"drops":[]},
            "ghast":{"drops":[{"id":"minecraft:ghast_tear","count":1},{"id":"minecraft:gunpowder","count":1}]},
            "glow_squid":{"drops":[{"id":"minecraft:glow_ink_sac","count":1}]},
            "goat":{"drops":[]},
            "guardian":{"drops":[{"id":"minecraft:cod","count":1},{"id":"minecraft:prismarine_crystals","count":1},{"id":"minecraft:prismarine_shard","count":1}]},
            "hoglin":{"drops":[{"id":"minecraft:leather","count":1},{"id":"minecraft:porkchop","count":1}]},
            "horse":{"drops":[{"id":"minecraft:leather","count":1}]},
            "husk":{"drops":[{"id":"minecraft:carrot","count":1},{"id":"minecraft:iron_ingot","count":1},{"id":"minecraft:potato","count":1},{"id":"minecraft:rotten_flesh","count":1}]},
            "iron_golem":{"drops":[{"id":"minecraft:iron_ingot","count":1},{"id":"minecraft:poppy","count":1}]},
            "llama":{"drops":[{"id":"minecraft:leather","count":1}]},
            "magma_cube":{"drops":[{"id":"minecraft:magma_cream","count":1},{"id":"minecraft:ochre_froglight","count":1},{"id":"minecraft:pearlescent_froglight","count":1},{"id":"minecraft:verdant_froglight","count":1}]},
            "mooshroom":{"drops":[{"id":"minecraft:beef","count":1},{"id":"minecraft:leather","count":1}]},
            "mule":{"drops":[{"id":"minecraft:leather","count":1}]},
            "ocelot":{"drops":[]},
            "panda":{"drops":[{"id":"minecraft:bamboo","count":1}]},
            "parrot":{"drops":[{"id":"minecraft:feather","count":1}]},
            "phantom":{"drops":[{"id":"minecraft:phantom_membrane","count":1}]},
            "pig":{"drops":[{"id":"minecraft:porkchop","count":1}]},
            "piglin_brute":{"drops":[]},
            "piglin":{"drops":[]},
            "pillager":{"drops":[]},
            "polar_bear":{"drops":[{"id":"minecraft:cod","count":1},{"id":"minecraft:salmon","count":1}]},
            "pufferfish":{"drops":[{"id":"minecraft:bone_meal","count":1},{"id":"minecraft:pufferfish","count":1}]},
            "rabbit":{"drops":[{"id":"minecraft:rabbit","count":1},{"id":"minecraft:rabbit_foot","count":1},{"id":"minecraft:rabbit_hide","count":1}]},
            "ravager":{"drops":[{"id":"minecraft:saddle","count":1}]},
            "salmon":{"drops":[{"id":"minecraft:bone_meal","count":1},{"id":"minecraft:salmon","count":1}]},
            "sheep":{"drops":[{"id":"minecraft:mutton","count":1},{"id":"minecraft:white_wool","count":1},{"id":"minecraft:orange_wool","count":1},{"id":"minecraft:magenta_wool","count":1},{"id":"minecraft:light_blue_wool","count":1},{"id":"minecraft:yellow_wool","count":1},{"id":"minecraft:lime_wool","count":1},{"id":"minecraft:pink_wool","count":1},{"id":"minecraft:gray_wool","count":1},{"id":"minecraft:light_gray_wool","count":1},{"id":"minecraft:cyan_wool","count":1},{"id":"minecraft:purple_wool","count":1},{"id":"minecraft:blue_wool","count":1},{"id":"minecraft:brown_wool","count":1},{"id":"minecraft:green_wool","count":1},{"id":"minecraft:red_wool","count":1},{"id":"minecraft:black_wool","count":1}]},
            "shulker":{"drops":[{"id":"minecraft:shulker_shell","count":1}]},
            "silverfish":{"drops":[]},
            "skeleton_horse":{"drops":[{"id":"minecraft:bone","count":1}]},
            "skeleton":{"drops":[{"id":"minecraft:arrow","count":1},{"id":"minecraft:bone","count":1}]},
            "slime":{"drops":[{"id":"minecraft:slime_ball","count":1}]},
            "sniffer":{"drops":[]},
            "snow_golem":{"drops":[{"id":"minecraft:snowball","count":1}]},
            "spider":{"drops":[{"id":"minecraft:spider_eye","count":1},{"id":"minecraft:string","count":1}]},
            "squid":{"drops":[{"id":"minecraft:ink_sac","count":1}]},
            "stray":{"drops":[{"id":"minecraft:arrow","count":1},{"id":"minecraft:bone","count":1},{"id":"minecraft:tipped_arrow","count":1,"nbt":"{Potion:'minecraft:slowness'}"}]},
            "strider":{"drops":[{"id":"minecraft:string","count":1}]},
            "tadpole":{"drops":[]},
            "trader_llama":{"drops":[{"id":"minecraft:leather","count":1}]},
            "tropical_fish":{"drops":[{"id":"minecraft:bone_meal","count":1},{"id":"minecraft:tropical_fish","count":1}]},
            "turtle":{"drops":[{"id":"minecraft:bowl","count":1},{"id":"minecraft:seagrass","count":1}]},
            "vex":{"drops":[]},
            "villager":{"drops":[]},
            "vindicator":{"drops":[{"id":"minecraft:emerald","count":1}]},
            "wandering_trader":{"drops":[]},
            "warden":{"drops":[{"id":"minecraft:sculk_catalyst","count":1}]},
            "witch":{"drops":[{"id":"minecraft:glass_bottle","count":1},{"id":"minecraft:glowstone_dust","count":1},{"id":"minecraft:gunpowder","count":1},{"id":"minecraft:redstone","count":1},{"id":"minecraft:spider_eye","count":1},{"id":"minecraft:stick","count":1},{"id":"minecraft:sugar","count":1}]},
            "wither_skeleton":{"drops":[{"id":"minecraft:bone","count":1},{"id":"minecraft:coal","count":1},{"id":"minecraft:wither_skeleton_skull","count":1}]},
            "wither":{"drops":[{"id":"minecraft:nether_star","count":1}]},
            "wolf":{"drops":[]},
            "zoglin":{"drops":[{"id":"minecraft:rotten_flesh","count":1}]},
            "zombie_horse":{"drops":[{"id":"minecraft:rotten_flesh","count":1}]},
            "zombie_villager":{"drops":[{"id":"minecraft:carrot","count":1},{"id":"minecraft:iron_ingot","count":1},{"id":"minecraft:potato","count":1},{"id":"minecraft:rotten_flesh","count":1}]},
            "zombie":{"drops":[{"id":"minecraft:carrot","count":1},{"id":"minecraft:iron_ingot","count":1},{"id":"minecraft:potato","count":1},{"id":"minecraft:rotten_flesh","count":1}]},
            "zombified_piglin":{"drops":[{"id":"minecraft:gold_ingot","count":1},{"id":"minecraft:gold_nugget","count":1},{"id":"minecraft:rotten_flesh","count":1}]}
            }
            """;

    private BiologicalBuiltinLootMatrices() {
    }

    static Map<ResourceLocation, JsonElement> definitions() {
        Map<ResourceLocation, JsonElement> definitions = new LinkedHashMap<>();
        JsonParser.parseString(DATA).getAsJsonObject().entrySet().forEach(entry ->
                definitions.put(new ResourceLocation("minecraft", entry.getKey()), entry.getValue()));
        return Map.copyOf(definitions);
    }
}

