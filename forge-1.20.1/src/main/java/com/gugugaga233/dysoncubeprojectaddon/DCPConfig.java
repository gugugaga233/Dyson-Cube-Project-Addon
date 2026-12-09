package com.gugugaga233.dysoncubeprojectaddon;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

public final class DCPConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ORE_PROCESSING_ENABLED;
    public static final ForgeConfigSpec.LongValue ORE_PROCESSING_COST;
    public static final ForgeConfigSpec.BooleanValue AE_NETWORK_ENABLED;
    public static final ForgeConfigSpec.BooleanValue SCAN_GREGTECH_ORES;
    public static final ForgeConfigSpec.LongValue GAS_GIANT_LIGHTNING_PER_RESOURCE;
    public static final ForgeConfigSpec.BooleanValue BOTANIA_MANA_ENABLED;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BOTANIA_MANA_PLANETS;
    public static final ForgeConfigSpec.IntValue BOTANIA_MANA_PER_RESOURCE;
    public static final ForgeConfigSpec.IntValue BOTANIA_MANA_OUTPUT_PER_CYCLE;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ORE_OVERRIDES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DISABLED_ORES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FLUID_OVERRIDES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FLUID_TAGS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DISABLED_FLUIDS;
    public static final ForgeConfigSpec.BooleanValue VMP_PERFORMANCE_LOGGING;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("oreProcessing");
        ORE_PROCESSING_ENABLED = builder
                .comment("Enable the integrated grinding, washing and thermal processing chain.")
                .define("enabled", true);
        ORE_PROCESSING_COST = builder
                .comment("Total FE charged per input ore. The three UI stages are visual only.")
                .defineInRange("Cost", 12_000L, 0L, Long.MAX_VALUE);
        builder.pop();
        builder.push("planetaryResources");
        SCAN_GREGTECH_ORES = builder
                .comment("Include naturally generated ores from the final GregTech and KubeJS vein registry.")
                .define("scanGregTechOres", true);
        ORE_OVERRIDES = builder.comment("Entries: planet_id|item_id|weight.")
                .defineListAllowEmpty("oreOverrides", List.of(), value -> validResourceRule(value, true));
        DISABLED_ORES = builder.comment("Entries: planet_id|item_id. Takes precedence over overrides.")
                .defineListAllowEmpty("disabledOres", List.of(), value -> validResourceRule(value, false));
        FLUID_OVERRIDES = builder.comment("Entries: planet_id|source_fluid_id|weight.")
                .defineListAllowEmpty("fluidOverrides", List.of(), value -> validResourceRule(value, true));
        FLUID_TAGS = builder.comment("Entries: planet_id|fluid_tag_id|weight.")
                .defineListAllowEmpty("fluidTags", List.of(), value -> validResourceRule(value, true));
        DISABLED_FLUIDS = builder.comment("Entries: planet_id|fluid_id. Takes precedence over overrides and tags.")
                .defineListAllowEmpty("disabledFluids", List.of(), value -> validResourceRule(value, false));
        builder.pop();
        builder.push("botaniaMana");
        BOTANIA_MANA_ENABLED = builder.define("enabled", true);
        BOTANIA_MANA_PLANETS = builder.defineListAllowEmpty("planetIds", List.of("symbiotic"),
                value -> value instanceof String id && ResourceLocation.tryParse(id) != null);
        BOTANIA_MANA_PER_RESOURCE = builder.defineInRange("manaPerResourceUnit", 1, 0, Integer.MAX_VALUE);
        BOTANIA_MANA_OUTPUT_PER_CYCLE = builder.defineInRange("maxManaOutputPerCycle", 1_000_000, 0, Integer.MAX_VALUE);
        builder.pop();
        builder.push("lightningGeneration");
        GAS_GIANT_LIGHTNING_PER_RESOURCE = builder
                .comment("Units of each lightning tier produced per mined resource unit on gas giant planets.")
                .defineInRange("gasGiantLightningPerResourceUnit", 1L, 0L, Long.MAX_VALUE);
        builder.pop();
        builder.push("integration");
        AE_NETWORK_ENABLED = builder
                .comment("Enable AE2 network integration when an AE2 network is present.")
                .define("aeNetworkEnabled", true);
        VMP_PERFORMANCE_LOGGING = builder
                .comment("Enable sampled server performance logs tagged [VMP] when VMP is installed.")
                .define("vmpPerformanceLogging", false);
        builder.pop();
        SPEC = builder.build();
    }

    private DCPConfig() {
    }

    private static boolean validResourceRule(Object value, boolean weighted) {
        if (!(value instanceof String rule)) return false;
        String[] parts = rule.split("\\|", -1);
        if (parts.length != (weighted ? 3 : 2) || parts[0].isEmpty()
                || parts[1].isEmpty() || ResourceLocation.tryParse(parts[1]) == null) return false;
        if (!weighted) return true;
        try {
            int weight = Integer.parseInt(parts[2]);
            return weight > 0 && weight <= 1_000_000;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }
}

