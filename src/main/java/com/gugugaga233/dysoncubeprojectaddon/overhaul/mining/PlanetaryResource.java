package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.BlockColumnConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.BlockStateConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.GeodeConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.ReplaceBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class PlanetaryResource {
    private static final String C = "c";
    private static final String FORGE = "forge";
    private static final String NEOFORGE = "neoforge";
    private static final List<String> COMMON_TAG_NAMESPACES = List.of(C, FORGE, NEOFORGE);
    private static final int DICTIONARY_ORE_WEIGHT = 20;
    private static final List<TagKey<Item>> ORE_DICTIONARY_TAGS = itemTags("ores");
    private static final List<TagKey<Item>> RAW_MATERIAL_TAGS = itemTags("raw_materials");
    private static final List<TagKey<Item>> GEM_TAGS = itemTags("gems");
    private static final List<TagKey<Item>> CRYSTAL_TAGS = itemTags("crystals");
    private static final List<TagKey<Item>> DUST_TAGS = itemTags("dusts");
    private static final List<TagKey<Item>> CLUSTER_TAGS = itemTags("clusters");
    private static final List<TagKey<Block>> ORE_BLOCK_TAGS = blockTags("ores");
    private static final Set<Block> VANILLA_WORLDGEN_RESOURCE_BLOCKS = Set.of(
            Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE,
            Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
            Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
            Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE,
            Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
            Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
            Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE,
            Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
            Blocks.NETHER_QUARTZ_ORE, Blocks.ANCIENT_DEBRIS);
    private static final Map<RegistryAccess, Map<String, List<WeightedOutput>>> POOL_CACHE = new WeakHashMap<>();
    private static final Map<RegistryAccess, Set<Block>> WORLDGEN_RESOURCE_BLOCK_CACHE = new WeakHashMap<>();

    private PlanetaryResource() {
    }

    public static Output roll(PlanetType type, Random random) {
        return roll(type.id(), random);
    }

    public static Output roll(String planetId, Random random) {
        return roll(planetId, random, null);
    }

    public static Output roll(String planetId, Random random, RegistryAccess registryAccess) {
        List<WeightedOutput> pool = pool(planetId, registryAccess);
        long total = pool.stream().mapToLong(WeightedOutput::weight).sum();
        long selected = random.nextLong(Math.max(1L, total));
        for (WeightedOutput entry : pool) {
            selected -= entry.weight();
            if (selected < 0) {
                return entry.output().resolve(random);
            }
        }
        return item(C, "stone", Items.STONE).resolve(random);
    }

    public static ResourcePreview preview(PlanetType type) {
        return preview(type.id());
    }

    public static ResourcePreview preview(String planetId) {
        return preview(planetId, null);
    }

    public static ResourcePreview preview(String planetId, RegistryAccess registryAccess) {
        Set<ResourceLocation> items = new LinkedHashSet<>();
        Set<ResourceLocation> fluids = new LinkedHashSet<>();
        for (WeightedOutput entry : pool(planetId, registryAccess)) {
            for (Output output : entry.output().candidates()) {
                if (!output.item().isEmpty()) {
                    items.add(BuiltInRegistries.ITEM.getKey(output.item().getItem()));
                }
                if (!output.fluid().isEmpty()) {
                    fluids.add(BuiltInRegistries.FLUID.getKey(output.fluid().getFluid()));
                }
            }
        }
        return new ResourcePreview(List.copyOf(items), List.copyOf(fluids),
                lightningResources(PlanetDefinitionRegistry.byId(planetId).category()));
    }

    public static List<PlanetaryLightningResource> lightningResources(PlanetType.Category category) {
        return category == PlanetType.Category.GAS_GIANT
                ? List.of(PlanetaryLightningResource.HIGH_VOLTAGE,
                        PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE)
                : List.of();
    }

    public static BigNumber lightningYield(PlanetType.Category category, BigNumber resourceOutput,
                                           long unitsPerResource) {
        if (lightningResources(category).isEmpty() || resourceOutput == null
                || resourceOutput.signum() <= 0 || unitsPerResource <= 0) return new BigNumber(0);
        return resourceOutput.deepCopy().multiplySmallInteger(unitsPerResource);
    }

    public static ResourceDiagnostics diagnostics(String planetId, RegistryAccess registryAccess) {
        Set<Block> worldgenBlocks = worldgenResourceBlocks(registryAccess);
        Set<MineralColor> allowedColors = oreColors(PlanetDefinitionRegistry.byId(planetId).baseType());
        List<ResourceLocation> scannedResources = worldgenBlocks.stream()
                .map(Block::asItem)
                .filter(item -> item != Items.AIR)
                .map(BuiltInRegistries.ITEM::getKey)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        List<ResourceLocation> colorEligibleResources = worldgenBlocks.stream()
                .map(Block::asItem)
                .filter(item -> isAllowedNaturalOre(item, allowedColors))
                .map(BuiltInRegistries.ITEM::getKey)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        List<ResourceLocation> unknownColorResources = worldgenBlocks.stream()
                .map(Block::asItem)
                .filter(item -> item instanceof BlockItem && oreColor(item) == null)
                .map(BuiltInRegistries.ITEM::getKey)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        return new ResourceDiagnostics(scannedResources, colorEligibleResources, unknownColorResources,
                preview(planetId, registryAccess));
    }

    private static List<WeightedOutput> pool(String planetId, RegistryAccess registryAccess) {
        synchronized (POOL_CACHE) {
            return POOL_CACHE.computeIfAbsent(registryAccess, ignored -> new java.util.HashMap<>())
                    .computeIfAbsent(planetId, id -> buildPool(id, worldgenResourceBlocks(registryAccess)));
        }
    }

    public static void invalidateRuntimeCaches() {
        synchronized (POOL_CACHE) {
            POOL_CACHE.clear();
            WORLDGEN_RESOURCE_BLOCK_CACHE.clear();
        }
        PlanetDefinitionRegistry.invalidate();
    }

    private static List<WeightedOutput> buildPool(String planetId, Set<Block> worldgenBlocks) {
        PlanetDefinition definition = PlanetDefinitionRegistry.byId(planetId);
        PlanetType type = definition.baseType();
        List<WeightedOutput> entries = switch (type) {
            case SILICATE -> list(
                    w(40, item(C, "stone", Items.STONE)),
                    w(20, item(C, "cobblestone", Items.COBBLESTONE)),
                    w(10, item(C, "granite", Items.GRANITE)),
                    w(10, item(C, "diorite", Items.DIORITE)),
                    w(10, item(C, "andesite", Items.ANDESITE)),
                    w(5, item(C, "dirt", Items.DIRT)),
                    w(5, item(C, "sand", Items.SAND)));
            case CARBON -> list(
                    w(2, ore(Items.DIAMOND_ORE)),
                    w(8, ore(Items.LAPIS_ORE)),
                    w(60, item(C, "stone", Items.STONE)),
                    w(30, item(C, "deepslate", Items.DEEPSLATE)));
            case IRON_PLANET -> list(
                    w(50, ore(Items.IRON_ORE)),
                    w(20, ore(Items.GOLD_ORE)),
                    w(30, item(C, "stone", Items.STONE)));
            case LAVA_PLANET -> list(
                    w(20, fluid(Fluids.LAVA)), w(25, optionalFluids(type)),
                    w(15, item(C, "obsidian", Items.OBSIDIAN)), w(15, item(C, "basalt", Items.BASALT)),
                    w(10, item(C, "tuff", Items.TUFF)), w(5, ore(Items.REDSTONE_ORE)),
                    w(10, item(C, "netherrack", Items.NETHERRACK)));
            case DESERT_PLANET -> list(
                    w(35, item(C, "sand", Items.SAND)), w(20, item(C, "red_sand", Items.RED_SAND)),
                    w(15, item(C, "gravel", Items.GRAVEL)), w(10, item(C, "sandstone", Items.SANDSTONE)),
                    w(10, ore(Items.GOLD_ORE)), w(10, optionalFluids(type)));
            case OCEAN_PLANET -> list(
                    w(50, fluid(Fluids.WATER)), w(15, optionalFluids(type)),
                    w(15, item(C, "clay", Items.CLAY)), w(10, item(C, "sand", Items.SAND)),
                    w(5, item(C, "dirt", Items.DIRT)), w(5, item(C, "stone", Items.STONE)));
            case ICE_PLANET -> list(
                    w(20, fluid(Fluids.WATER)), w(10, optionalFluids(type)), w(25, direct(Items.ICE)),
                    w(15, direct(Items.PACKED_ICE)), w(5, direct(Items.BLUE_ICE)),
                    w(15, direct(Items.SNOW_BLOCK)), w(5, item(C, "stone", Items.STONE)),
                    w(5, item(C, "dirt", Items.DIRT)));
            case SUPER_EARTH -> list(
                    w(10, ore(Items.IRON_ORE)), w(5, ore(Items.GOLD_ORE)),
                    w(2, ore(Items.DIAMOND_ORE)), w(5, ore(Items.REDSTONE_ORE)),
                    w(5, ore(Items.LAPIS_ORE)), w(40, item(C, "stone", Items.STONE)),
                    w(20, item(C, "deepslate", Items.DEEPSLATE)), w(10, item(C, "dirt", Items.DIRT)),
                    w(3, item(C, "cobblestone", Items.COBBLESTONE)));
            case SUB_EARTH -> list(
                    w(50, item(C, "stone", Items.STONE)), w(20, item(C, "cobblestone", Items.COBBLESTONE)),
                    w(20, item(C, "dirt", Items.DIRT)), w(10, ore(Items.IRON_ORE)));
            case HOT_JUPITER, COLD_JUPITER, SUPER_JUPITER -> giantPool(type);
            case ICE_GIANT -> list(
                    w(35, fluid(Fluids.WATER)), w(15, optionalFluids(type)), w(15, direct(Items.ICE)),
                    w(10, item(C, "stone", Items.STONE)), w(2, ore(Items.DIAMOND_ORE)),
                    w(8, ore(Items.LAPIS_ORE)), w(10, ore(Items.IRON_ORE)),
                    w(5, direct(Items.SNOW_BLOCK)));
            case HOT_NEPTUNE -> list(
                    w(25, fluid(Fluids.WATER)), w(25, optionalFluids(type)),
                    w(15, ore(Items.IRON_ORE)), w(10, ore(Items.LAPIS_ORE)),
                    w(15, direct(Items.ICE)), w(10, item(C, "sand", Items.SAND)));
            case MINI_NEPTUNE -> list(
                    w(25, fluid(Fluids.WATER)), w(25, optionalFluids(type)),
                    w(15, ore(Items.IRON_ORE)), w(10, ore(Items.LAPIS_ORE)),
                    w(15, item(C, "stone", Items.STONE)), w(5, direct(Items.ICE)),
                    w(5, item(C, "dirt", Items.DIRT)));
            case SYMBIOTIC -> list(
                    w(5, ore(Items.IRON_ORE)), w(5, ore(Items.GOLD_ORE)),
                    w(5, ore(Items.COPPER_ORE)), w(5, ore(Items.REDSTONE_ORE)),
                    w(5, ore(Items.LAPIS_ORE)), w(5, ore(Items.DIAMOND_ORE)),
                    w(5, ore(Items.EMERALD_ORE)), w(5, ore(Items.COAL_ORE)),
                    w(30, item(C, "stone", Items.STONE)), w(20, item(C, "deepslate", Items.DEEPSLATE)),
                    w(10, item(C, "cobblestone", Items.COBBLESTONE)), w(10, item(C, "dirt", Items.DIRT)));
            case BINARY_RING -> list(
                    w(30, ore(Items.IRON_ORE)), w(20, ore(Items.GOLD_ORE)),
                    w(5, ore(Items.DIAMOND_ORE)), w(45, item(C, "stone", Items.STONE)));
            case ROGUE -> roguePool(type);
        };
        Set<MineralColor> colors = oreColors(type);
        List<WeightedOutput> colorFiltered = filterOreColors(entries, colors, worldgenBlocks);
        List<WeightedOutput> discovered = colors.isEmpty()
                ? colorFiltered : withNaturalOres(colorFiltered, colors, worldgenBlocks);
        return applyConfiguredResourceRules(planetId, withConfiguredFluidTags(planetId, discovered));
    }

    private static List<WeightedOutput> filterOreColors(List<WeightedOutput> entries,
                                                         Set<MineralColor> allowedColors,
                                                         Set<Block> worldgenBlocks) {
        List<WeightedOutput> filtered = new ArrayList<>(entries.size());
        for (WeightedOutput entry : entries) {
            List<Output> candidates = entry.output().candidates().stream()
                    .filter(output -> output.item().isEmpty()
                            || isAllowedDefaultItem(output.item().getItem(), allowedColors, worldgenBlocks))
                    .toList();
            if (candidates.isEmpty()) continue;
            filtered.add(new WeightedOutput(entry.weight(), fixedOutputs(candidates)));
        }
        return List.copyOf(filtered);
    }

    static boolean isAllowedDefaultItem(Item item, Set<MineralColor> allowedColors,
                                         Set<Block> worldgenBlocks) {
        if (!(item instanceof BlockItem blockItem)) return false;
        MineralColor color = oreColor(item);
        return color == null || allowedColors.contains(color)
                && worldgenBlocks.contains(blockItem.getBlock());
    }

    private static List<WeightedOutput> applyConfiguredResourceRules(String planetId,
                                                                      List<WeightedOutput> entries) {
        Set<ResourceLocation> disabledItems = readDisabledIds(DCPConfig.miningDisabledOres(), planetId);
        Set<ResourceLocation> disabledFluids = readDisabledIds(DCPConfig.miningDisabledFluids(), planetId);
        Map<ResourceLocation, Integer> itemOverrides = readWeightedIds(
                DCPConfig.miningOreOverrides(), planetId, disabledItems);
        Map<ResourceLocation, Integer> fluidOverrides = readWeightedIds(
                DCPConfig.miningFluidOverrides(), planetId, disabledFluids);
        Set<ResourceLocation> removeItems = new LinkedHashSet<>(disabledItems);
        removeItems.addAll(itemOverrides.keySet());
        Set<ResourceLocation> removeFluids = new LinkedHashSet<>(disabledFluids);
        removeFluids.addAll(fluidOverrides.keySet());

        List<WeightedOutput> result = new ArrayList<>();
        for (WeightedOutput entry : entries) {
            List<Output> candidates = entry.output().candidates().stream()
                    .filter(output -> isAllowedByConfiguration(output, removeItems, removeFluids))
                    .toList();
            if (candidates.isEmpty()) continue;
            if (candidates.size() == entry.output().candidates().size()) {
                result.add(entry);
            } else {
                result.add(new WeightedOutput(entry.weight(), fixedOutputs(candidates)));
            }
        }

        itemOverrides.forEach((id, weight) -> {
            Item item = BuiltInRegistries.ITEM.get(id);
            if (item != Items.AIR) result.add(w(weight, direct(item)));
        });
        fluidOverrides.forEach((id, weight) -> {
            Fluid fluid = BuiltInRegistries.FLUID.get(id);
            if (isSourceFluid(fluid)) {
                result.add(w(weight, fluid(fluid)));
            }
        });
        if (result.isEmpty()) return list(w(1, item(C, "stone", Items.STONE)));
        return List.copyOf(result);
    }

    private static List<WeightedOutput> withConfiguredFluidTags(String planetId,
                                                                 List<WeightedOutput> entries) {
        Map<ResourceLocation, Integer> tagWeights = readWeightedIds(
                DCPConfig.miningFluidTags(), planetId, Set.of());
        if (tagWeights.isEmpty()) return entries;

        Set<Fluid> represented = new LinkedHashSet<>();
        for (WeightedOutput entry : entries) {
            for (Output output : entry.output().candidates()) {
                if (!output.fluid().isEmpty()) represented.add(output.fluid().getFluid());
            }
        }

        List<WeightedOutput> expanded = new ArrayList<>(entries);
        tagWeights.forEach((tagId, weight) -> {
            TagKey<Fluid> tag = TagKey.create(Registries.FLUID, tagId);
            List<Fluid> fluids = new ArrayList<>();
            BuiltInRegistries.FLUID.getTag(tag).ifPresent(named -> named.forEach(holder -> {
                Fluid fluid = holder.value();
                ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
                if (isSourceFluid(fluid) && represented.add(fluid)) {
                    fluids.add(fluid);
                }
            }));
            if (!fluids.isEmpty()) expanded.add(w(weight, directFluids(fluids)));
        });
        return List.copyOf(expanded);
    }

    private static Set<ResourceLocation> readDisabledIds(List<? extends String> rules, String planetId) {
        Set<ResourceLocation> result = new LinkedHashSet<>();
        for (String rule : rules) {
            String[] parts = rule.split("\\|", -1);
            if (parts.length != 2 || !parts[0].equals(planetId)) continue;
            ResourceLocation id = ResourceLocation.tryParse(parts[1]);
            if (id != null) result.add(id);
        }
        return result;
    }

    private static Map<ResourceLocation, Integer> readWeightedIds(List<? extends String> rules,
                                                                   String planetId,
                                                                   Set<ResourceLocation> disabled) {
        Map<ResourceLocation, Integer> result = new java.util.LinkedHashMap<>();
        for (String rule : rules) {
            String[] parts = rule.split("\\|", -1);
            if (parts.length != 3 || !parts[0].equals(planetId)) continue;
            ResourceLocation id = ResourceLocation.tryParse(parts[1]);
            if (id == null || disabled.contains(id)) continue;
            try {
                int weight = Integer.parseInt(parts[2]);
                if (weight > 0 && weight <= 1_000_000) result.put(id, weight);
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    private static boolean isAllowedByConfiguration(Output output,
                                                     Set<ResourceLocation> removedItems,
                                                     Set<ResourceLocation> removedFluids) {
        if (!output.item().isEmpty()) {
            return !removedItems.contains(BuiltInRegistries.ITEM.getKey(output.item().getItem()));
        }
        if (!output.fluid().isEmpty()) {
            return !removedFluids.contains(BuiltInRegistries.FLUID.getKey(output.fluid().getFluid()));
        }
        return true;
    }

    private static OutputTemplate fixedOutputs(List<Output> outputs) {
        List<Output> fixed = List.copyOf(outputs);
        return template(random -> fixed.get(random.nextInt(fixed.size())), () -> fixed);
    }

    static Set<MineralColor> oreColors(PlanetType type) {
        return switch (type) {
            case SILICATE -> Set.of(MineralColor.METALLIC, MineralColor.CLEAR);
            case OCEAN_PLANET -> Set.of(MineralColor.BLUE, MineralColor.CLEAR,
                    MineralColor.METALLIC);
            case ICE_PLANET -> Set.of(MineralColor.BLUE, MineralColor.CLEAR);
            case CARBON -> Set.of(MineralColor.DARK, MineralColor.BLUE, MineralColor.CLEAR);
            case IRON_PLANET -> Set.of(MineralColor.METALLIC, MineralColor.GOLD);
            case LAVA_PLANET -> Set.of(MineralColor.RED, MineralColor.GOLD);
            case DESERT_PLANET -> Set.of(MineralColor.GOLD, MineralColor.CLEAR);
            case SUPER_EARTH, SYMBIOTIC -> EnumSet.allOf(MineralColor.class);
            case SUB_EARTH -> Set.of(MineralColor.DARK, MineralColor.METALLIC);
            case HOT_JUPITER -> Set.of(MineralColor.METALLIC, MineralColor.GOLD, MineralColor.RED);
            case COLD_JUPITER -> Set.of(MineralColor.METALLIC, MineralColor.GOLD);
            case SUPER_JUPITER -> Set.of(MineralColor.METALLIC, MineralColor.GOLD, MineralColor.RED);
            case ICE_GIANT -> Set.of(MineralColor.METALLIC, MineralColor.BLUE, MineralColor.CLEAR);
            case HOT_NEPTUNE, MINI_NEPTUNE -> Set.of(MineralColor.METALLIC, MineralColor.BLUE);
            case BINARY_RING -> Set.of(MineralColor.METALLIC, MineralColor.GOLD, MineralColor.CLEAR);
            case ROGUE -> Set.of(MineralColor.DARK, MineralColor.METALLIC, MineralColor.RED, MineralColor.GOLD);
        };
    }

    private static boolean isAllowedNaturalOre(Item item, Set<MineralColor> allowedColors) {
        if (!(item instanceof BlockItem)) return false;
        return isAllowedNaturalResourceColor(oreColor(item), allowedColors);
    }

    static boolean isAllowedNaturalResourceColor(MineralColor color, Set<MineralColor> allowedColors) {
        return allowedColors.contains(color == null ? MineralColor.METALLIC : color);
    }

    private static List<WeightedOutput> withNaturalOres(List<WeightedOutput> entries,
                                                        Set<MineralColor> allowedColors,
                                                        Set<Block> worldgenBlocks) {
        Set<Item> represented = new LinkedHashSet<>();
        for (WeightedOutput entry : entries) {
            for (Output output : entry.output().candidates()) {
                if (!output.item().isEmpty()) represented.add(output.item().getItem());
            }
        }

        Set<Item> naturalOres = new LinkedHashSet<>();
        worldgenBlocks.stream().map(Block::asItem)
                .filter(item -> item != Items.AIR && item instanceof BlockItem)
                .forEach(naturalOres::add);
        for (TagKey<Item> tag : ORE_DICTIONARY_TAGS) {
            BuiltInRegistries.ITEM.getTag(tag).ifPresent(named -> named.forEach(holder -> {
                if (isWorldgenOreCandidate(holder.value(), worldgenBlocks)) {
                    naturalOres.add(holder.value());
                }
            }));
        }
        for (TagKey<Block> tag : ORE_BLOCK_TAGS) {
            BuiltInRegistries.BLOCK.getTag(tag).ifPresent(named -> named.forEach(holder -> {
                Block block = holder.value();
                if (worldgenBlocks.contains(block) && isOreTagCandidate(block.asItem())) {
                    naturalOres.add(block.asItem());
                }
            }));
        }
        List<Item> extraOres = naturalOres.stream()
                .filter(item -> !represented.contains(item))
                .filter(item -> isAllowedNaturalOre(item, allowedColors))
                .toList();
        if (extraOres.isEmpty()) return entries;

        List<WeightedOutput> expanded = new ArrayList<>(entries);
        expanded.add(w(DICTIONARY_ORE_WEIGHT, directItems(extraOres)));
        return List.copyOf(expanded);
    }

    private static boolean isOreTagCandidate(Item item) {
        if (!(item instanceof BlockItem)) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (id == null) return false;
        String path = id.getPath().toLowerCase(Locale.ROOT);
        return path.endsWith("_ore") || path.endsWith("_ore_block") || path.startsWith("ore_");
    }

    static boolean isWorldgenOreCandidate(Item item, Set<Block> worldgenBlocks) {
        return item instanceof BlockItem blockItem && worldgenBlocks.contains(blockItem.getBlock())
                && isOreTagCandidate(item);
    }

    private static List<WeightedOutput> giantPool(PlanetType type) {
        return switch (type) {
            case HOT_JUPITER -> list(w(30, ore(Items.IRON_ORE)), w(20, ore(Items.GOLD_ORE)),
                    w(10, ore(Items.REDSTONE_ORE)), w(40, optionalFluids(type)));
            case COLD_JUPITER -> list(w(30, ore(Items.IRON_ORE)), w(20, ore(Items.GOLD_ORE)),
                    w(50, optionalFluids(type)));
            case SUPER_JUPITER -> list(w(20, ore(Items.IRON_ORE)), w(12, ore(Items.GOLD_ORE)),
                    w(8, ore(Items.REDSTONE_ORE)), w(60, optionalFluids(type)));
            default -> list(w(100, optionalFluids(type)));
        };
    }

    private static List<WeightedOutput> roguePool(PlanetType ignored) {
        return list(w(1, item(C, "stone", Items.STONE)), w(1, item(C, "deepslate", Items.DEEPSLATE)),
                w(1, ore(Items.IRON_ORE)), w(1, ore(Items.GOLD_ORE)),
                w(1, ore(Items.COAL_ORE)), w(1, direct(Items.ICE)));
    }

    private static OutputTemplate optionalFluids(PlanetType type) {
        return template(random -> {
            List<Fluid> fluids = compoundFluids(type);
            return new Output(ItemStack.EMPTY, new FluidStack(fluids.get(random.nextInt(fluids.size())), 1),
                    MassKind.FLUID);
        }, () -> {
            List<Fluid> fluids = compoundFluids(type);
            return fluids.stream().map(fluid -> new Output(ItemStack.EMPTY, new FluidStack(fluid, 1),
                    MassKind.FLUID)).toList();
        });
    }

    private static OutputTemplate item(String namespace, String path, Item fallback) {
        return template(random -> {
            List<Item> matches = matchingItems(namespace, path, fallback);
            return new Output(new ItemStack(matches.get(random.nextInt(matches.size()))),
                    FluidStack.EMPTY, massKind(fallback));
        }, () -> matchingItems(namespace, path, fallback).stream()
                .map(item -> new Output(new ItemStack(item), FluidStack.EMPTY, massKind(fallback)))
                .toList());
    }

    private static OutputTemplate ore(Item fallback) {
        return direct(fallback);
    }

    private static OutputTemplate direct(Item item) {
        return directItems(List.of(item));
    }

    private static OutputTemplate directItems(List<Item> items) {
        List<Item> stableItems = List.copyOf(items);
        return template(random -> {
            Item item = stableItems.get(random.nextInt(stableItems.size()));
            return new Output(new ItemStack(item), FluidStack.EMPTY, massKind(item));
        }, () -> stableItems.stream()
                .map(item -> new Output(new ItemStack(item), FluidStack.EMPTY, massKind(item)))
                .toList());
    }

    private static OutputTemplate directFluids(List<Fluid> fluids) {
        List<Fluid> stableFluids = List.copyOf(fluids);
        return template(random -> {
            Fluid fluid = stableFluids.get(random.nextInt(stableFluids.size()));
            return new Output(ItemStack.EMPTY, new FluidStack(fluid, 1), MassKind.FLUID);
        }, () -> stableFluids.stream()
                .map(fluid -> new Output(ItemStack.EMPTY, new FluidStack(fluid, 1), MassKind.FLUID))
                .toList());
    }

    private static OutputTemplate fluid(Fluid fluid) {
        return template(random -> new Output(ItemStack.EMPTY, new FluidStack(fluid, 1), MassKind.FLUID),
                () -> List.of(new Output(ItemStack.EMPTY, new FluidStack(fluid, 1), MassKind.FLUID)));
    }

    private static OutputTemplate template(Function<Random, Output> resolver, Supplier<List<Output>> candidates) {
        return new OutputTemplate() {
            @Override
            public Output resolve(Random random) {
                return resolver.apply(random);
            }

            @Override
            public List<Output> candidates() {
                return candidates.get();
            }
        };
    }

    private static List<Item> matchingItems(String namespace, String path, Item fallback) {
        TagKey<Item> tag = TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(namespace, path));
        Optional<? extends Iterable<Holder<Item>>> holders = BuiltInRegistries.ITEM.getTag(tag).map(named -> named);
        if (holders.isPresent()) {
            List<Item> matches = new ArrayList<>();
            holders.get().forEach(holder -> matches.add(holder.value()));
            if (!matches.isEmpty()) return matches;
        }
        return List.of(fallback);
    }

    private static Set<Block> worldgenResourceBlocks(RegistryAccess registryAccess) {
        synchronized (POOL_CACHE) {
            return WORLDGEN_RESOURCE_BLOCK_CACHE.computeIfAbsent(registryAccess,
                    PlanetaryResource::scanWorldgenResourceBlocks);
        }
    }

    private static Set<Block> scanWorldgenResourceBlocks(RegistryAccess registryAccess) {
        Set<Block> blocks = new LinkedHashSet<>(VANILLA_WORLDGEN_RESOURCE_BLOCKS);
        if (registryAccess != null) {
            NaturalResourceFeatureScan scanner = new NaturalResourceFeatureScan(
                    configured -> addWorldgenResourceBlocks(configured, blocks, registryAccess));
            registryAccess.registry(Registries.BIOME).ifPresent(biomes -> biomes.forEach(biome ->
                    biome.getGenerationSettings().features().forEach(featureStep ->
                            featureStep.forEach(placed -> scanner.scan(placed.value())))));
            registryAccess.registry(Registries.STRUCTURE_SET).ifPresent(sets -> {
                if (NaturalStructureResources.hasMeteorites(sets)) AeMeteoriteResources.addBlocks(blocks);
            });
        }
        return Set.copyOf(blocks);
    }

    static Set<Block> resourceBlocksFromFeatures(Iterable<? extends ConfiguredFeature<?, ?>> features) {
        Set<Block> blocks = new LinkedHashSet<>();
        NaturalResourceFeatureScan scanner = new NaturalResourceFeatureScan(
                configured -> addWorldgenResourceBlocks(configured, blocks, null));
        features.forEach(feature -> scanner.scan(new PlacedFeature(Holder.direct(feature), List.of())));
        return Set.copyOf(blocks);
    }

    private static void addWorldgenResourceBlocks(ConfiguredFeature<?, ?> feature, Set<Block> blocks,
                                                   RegistryAccess registryAccess) {
        Object config = feature.config();
        if (feature.feature() == Feature.GLOWSTONE_BLOB) {
            addWorldgenBlock(Blocks.GLOWSTONE, blocks);
        } else if (config instanceof OreConfiguration ore) {
            if (ore.size > 0) ore.targetStates.forEach(target -> addResourceBlock(target.state.getBlock(), blocks));
        } else if (config instanceof ReplaceBlockConfiguration replacement) {
            replacement.targetStates.forEach(target -> addResourceBlock(target.state.getBlock(), blocks));
        } else if (config instanceof GeodeConfiguration geode) {
            var settings = geode.geodeBlockSettings;
            settings.innerPlacements.forEach(state -> addResourceBlock(state.getBlock(), blocks));
            addProviderResourceBlock(settings.innerLayerProvider, blocks);
            addProviderResourceBlock(settings.alternateInnerLayerProvider, blocks);
            addProviderResourceBlock(settings.middleLayerProvider, blocks);
            addProviderResourceBlock(settings.outerLayerProvider, blocks);
        } else if (config instanceof BlockStateConfiguration state) {
            addResourceBlock(state.state.getBlock(), blocks);
        } else if (config instanceof SimpleBlockConfiguration simple) {
            addProviderResourceBlock(simple.toPlace(), blocks);
        } else if (config instanceof BlockColumnConfiguration column) {
            column.layers().forEach(layer -> addProviderResourceBlock(layer.state(), blocks));
        } else {
            addModdedWorldgenResources(feature, blocks, registryAccess);
        }
    }

    private static <FC extends FeatureConfiguration> void addModdedWorldgenResources(
            ConfiguredFeature<FC, ?> feature, Set<Block> blocks, RegistryAccess registryAccess) {
        ResourceLocation type = BuiltInRegistries.FEATURE.getKey(feature.feature());
        addModdedWorldgenResources(type, feature, blocks, registryAccess);
    }

    static <FC extends FeatureConfiguration> void addModdedWorldgenResources(ResourceLocation type,
            ConfiguredFeature<FC, ?> feature, Set<Block> blocks) {
        addModdedWorldgenResources(type, feature, blocks, null);
    }

    private static <FC extends FeatureConfiguration> void addModdedWorldgenResources(ResourceLocation type,
            ConfiguredFeature<FC, ?> feature, Set<Block> blocks, RegistryAccess registryAccess) {
        if (type != null && type.getNamespace().equals("minecraft")) return;
        RegistryAccess access = registryAccess == null
                ? RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY) : registryAccess;
        feature.feature().configuredCodec().codec().encodeStart(access.createSerializationContext(JsonOps.INSTANCE),
                new ConfiguredFeature<>(feature.feature(), feature.config())).result().ifPresent(encoded -> {
                    if (!encoded.isJsonObject()) return;
                    for (ResourceLocation id : ModdedWorldgenResources.blockIds(type,
                            encoded.getAsJsonObject().get("config"))) {
                        BuiltInRegistries.BLOCK.getOptional(id).ifPresent(block -> {
                            if (ModdedWorldgenResources.isResourceNode(id)) addWorldgenBlock(block, blocks);
                            else addResourceBlock(block, blocks);
                        });
                    }
                });
    }

    private static void addProviderResourceBlock(
            BlockStateProvider provider,
            Set<Block> blocks) {
        BlockStateProvider.CODEC.encodeStart(JsonOps.INSTANCE, provider).result()
                .ifPresent(encoded -> addProviderResourceBlocks(encoded, blocks));
    }

    private static void addProviderResourceBlocks(JsonElement encoded, Set<Block> blocks) {
        if (encoded.isJsonObject()) {
            var object = encoded.getAsJsonObject();
            if (object.has("weight") && object.get("weight").isJsonPrimitive()
                    && object.get("weight").getAsInt() <= 0) return;
            if (object.has("Name") && object.get("Name").isJsonPrimitive()) {
                ResourceLocation id = ResourceLocation.tryParse(object.get("Name").getAsString());
                if (id != null) BuiltInRegistries.BLOCK.getOptional(id)
                        .ifPresent(block -> addResourceBlock(block, blocks));
            } else {
                object.entrySet().forEach(entry -> addProviderResourceBlocks(entry.getValue(), blocks));
            }
        } else if (encoded.isJsonArray()) {
            encoded.getAsJsonArray().forEach(element -> addProviderResourceBlocks(element, blocks));
        }
    }

    private static void addResourceBlock(Block block, Set<Block> blocks) {
        if (isResourceItem(block.asItem())) addWorldgenBlock(block, blocks);
    }

    private static void addWorldgenBlock(Block block, Set<Block> blocks) {
        Item item = block.asItem();
        if (item instanceof BlockItem blockItem && blockItem.getBlock() == block
                && BuiltInRegistries.ITEM.getKey(item) != null) {
            blocks.add(block);
        }
    }

    private static final class AeMeteoriteResources {
        private static void addBlocks(Set<Block> blocks) {
            var config = appeng.core.AEConfig.instance();
            for (ResourceLocation id : NaturalStructureResources.meteoriteBlockIds(
                    config != null && config.isSpawnFlawlessOnlyEnabled())) {
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(block -> addWorldgenBlock(block, blocks));
            }
        }
    }

    private static boolean isResourceItem(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return item instanceof BlockItem && id != null && (isMineralResourcePath(id.getPath())
                || ModdedWorldgenResources.isNaturalBaseBlock(id)
                || id.getPath().equals("amethyst_block") || id.getPath().equals("budding_amethyst")
                || isTagged(item, ORE_DICTIONARY_TAGS) || isTagged(item, RAW_MATERIAL_TAGS)
                || isTagged(item, GEM_TAGS) || isTagged(item, CRYSTAL_TAGS)
                || isTagged(item, DUST_TAGS) || isTagged(item, CLUSTER_TAGS));
    }

    private static boolean isTagged(Item item, List<TagKey<Item>> tags) {
        for (TagKey<Item> tag : tags) {
            if (item.builtInRegistryHolder().is(tag)) return true;
        }
        return false;
    }

    private static List<TagKey<Item>> itemTags(String path) {
        return COMMON_TAG_NAMESPACES.stream().map(namespace -> TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(namespace, path))).toList();
    }

    private static List<TagKey<Block>> blockTags(String path) {
        return COMMON_TAG_NAMESPACES.stream().map(namespace -> TagKey.create(Registries.BLOCK,
                ResourceLocation.fromNamespaceAndPath(namespace, path))).toList();
    }

    private static List<Fluid> compoundFluids(PlanetType type) {
        Set<Fluid> fluids = new LinkedHashSet<>();
        Set<String> compounds = switch (type) {
            case LAVA_PLANET -> Set.of("sulfur_dioxide", "sulfur_trioxide", "sulfuric_acid",
                    "carbon_dioxide", "hydrogen_sulfide", "methane", "carbon_monoxide",
                    "nitrogen_dioxide", "nitrous_oxide", "ethanol", "propylene", "benzene",
                    "toluene", "acetone");
            case DESERT_PLANET -> Set.of("carbon_dioxide", "sulfur_dioxide", "methane", "brine", "oil",
                    "heavy_water", "ammonia", "nitrous_oxide", "ethanol", "ethane", "propane",
                    "butane", "acetic_acid", "formic_acid", "acetone");
            case OCEAN_PLANET -> Set.of("heavy_water", "brine", "oil", "sulfuric_acid", "hydrofluoric_acid",
                    "hydrogen_chloride", "hydrochloric_acid", "nitric_acid", "phosphoric_acid",
                    "hydrogen_peroxide", "ammonia", "acetic_acid", "formic_acid", "ethanol",
                    "ethylene_glycol", "sodium_hydroxide_solution");
            case ICE_PLANET, ICE_GIANT, HOT_NEPTUNE, MINI_NEPTUNE -> Set.of("heavy_water", "brine",
                    "ammonia", "methane", "carbon_dioxide", "hydrogen_chloride", "hydrochloric_acid",
                    "nitrogen_dioxide", "nitrous_oxide", "hydrogen_peroxide", "ethanol", "ethane",
                    "propylene", "acetic_acid", "formic_acid");
            case HOT_JUPITER, COLD_JUPITER, SUPER_JUPITER, SYMBIOTIC, BINARY_RING, ROGUE -> Set.of(
                    "methane", "ammonia", "carbon_dioxide", "sulfur_dioxide", "sulfur_trioxide",
                    "hydrogen_sulfide", "hydrogen_chloride", "hydrochloric_acid", "carbon_monoxide",
                    "nitrogen_dioxide", "nitrous_oxide", "nitric_acid", "sulfuric_acid",
                    "hydrofluoric_acid", "ethanol", "methanol", "ethylene", "propylene",
                    "ethane", "propane", "butane", "benzene", "toluene", "phenol", "acetone",
                    "acetic_acid", "formic_acid", "hydrogen_peroxide");
            default -> Set.of("methane", "carbon_dioxide", "ammonia", "heavy_water",
                    "nitrous_oxide", "ethanol", "hydrogen_peroxide", "methanol", "acetic_acid");
        };
        addRuntimeCompoundFluids(fluids, compounds);
        switch (type) {
            case LAVA_PLANET -> addCompoundFluids(fluids,
                    "sulfur_dioxide", "sulfur_trioxide", "sulfuric_acid", "carbon_dioxide",
                    "hydrogen_sulfide", "benzene", "toluene", "acetone");
            case DESERT_PLANET -> addCompoundFluids(fluids, "oil",
                    "carbon_dioxide", "sulfur_dioxide", "methane", "brine", "heavy_water",
                    "ethane", "propane", "butane", "acetic_acid", "formic_acid");
            case OCEAN_PLANET -> addCompoundFluids(fluids, "oil",
                    "heavy_water", "brine", "sulfuric_acid", "hydrofluoric_acid", "hydrogen_chloride",
                    "hydrochloric_acid", "nitric_acid", "phosphoric_acid", "acetic_acid",
                    "formic_acid", "ethylene_glycol", "sodium_hydroxide_solution");
            case ICE_PLANET, ICE_GIANT, HOT_NEPTUNE, MINI_NEPTUNE -> addCompoundFluids(fluids,
                    "heavy_water", "brine", "ammonia", "methane", "carbon_dioxide", "hydrogen_chloride",
                    "hydrochloric_acid", "ethane", "propylene", "acetic_acid", "formic_acid");
            case HOT_JUPITER, COLD_JUPITER, SUPER_JUPITER, SYMBIOTIC, BINARY_RING, ROGUE ->
                    addCompoundFluids(fluids, "methane", "ammonia", "carbon_dioxide", "sulfur_dioxide",
                            "sulfur_trioxide", "hydrogen_sulfide", "hydrogen_chloride", "hydrochloric_acid",
                            "methanol", "ethane", "propane", "butane", "benzene", "toluene", "phenol",
                            "acetone", "acetic_acid", "formic_acid");
            default -> addCompoundFluids(fluids, "methane", "carbon_dioxide", "ammonia", "heavy_water",
                    "methanol", "acetic_acid");
        }
        if (fluids.isEmpty()) fluids.add(Fluids.WATER);
        return List.copyOf(fluids);
    }

    private static void addRuntimeCompoundFluids(Set<Fluid> fluids, Set<String> compounds) {
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (!isSourceFluid(fluid)) continue;
            ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
            if (id == null || !isSourceFluidPath(id.getPath())) continue;
            String path = id.getPath().toLowerCase(java.util.Locale.ROOT);
            if (compounds.stream().anyMatch(compound -> containsName(path, compound))
                    || isFormulaAlias(path, compounds)) {
                fluids.add(fluid);
            }
        }
    }

    static boolean isSourceFluidPath(String path) {
        if (path == null) return false;
        String normalized = path.toLowerCase(Locale.ROOT);
        return !normalized.startsWith("flowing_") && !normalized.endsWith("_flowing");
    }

    private static boolean isSourceFluid(Fluid fluid) {
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        return fluid != Fluids.EMPTY && id != null && isSourceFluidPath(id.getPath())
                && (!(fluid instanceof FlowingFluid flowing) || flowing.getSource() == fluid);
    }

    static boolean isFormulaAlias(String path, Set<String> compounds) {
        return compounds.contains("sulfur_dioxide") && containsToken(path, "so2")
                || compounds.contains("sulfur_trioxide") && containsToken(path, "so3")
                || compounds.contains("sulfuric_acid") && containsToken(path, "h2so4")
                || compounds.contains("carbon_dioxide") && containsToken(path, "co2")
                || compounds.contains("hydrogen_sulfide") && containsToken(path, "h2s")
                || (compounds.contains("hydrogen_chloride") || compounds.contains("hydrochloric_acid"))
                && containsToken(path, "hcl")
                || compounds.contains("hydrofluoric_acid") && containsToken(path, "hf")
                || compounds.contains("nitrogen_dioxide") && containsToken(path, "no2")
                || compounds.contains("nitrous_oxide") && containsToken(path, "n2o")
                || compounds.contains("hydrogen_peroxide") && containsToken(path, "h2o2");
    }

    private static boolean containsName(String path, String compound) {
        String normalizedPath = path.replace('-', '_');
        return normalizedPath.equals(compound) || normalizedPath.startsWith(compound + "_")
                || normalizedPath.endsWith("_" + compound)
                || normalizedPath.contains("_" + compound + "_");
    }

    private static boolean containsToken(String path, String token) {
        for (String part : path.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (part.equals(token)) return true;
        }
        return false;
    }

    private static void addCompoundFluids(Set<Fluid> fluids, String... paths) {
        for (String path : paths) {
            for (String namespace : COMMON_TAG_NAMESPACES) {
                addFluidTag(fluids, ResourceLocation.fromNamespaceAndPath(namespace, path));
                addFluidTag(fluids, ResourceLocation.fromNamespaceAndPath(namespace, "fluids/" + path));
            }
            addFluid(fluids, "mekanism:" + path);
            addFluid(fluids, "gtceu:" + path);
        }
        if (List.of(paths).contains("hydrogen_chloride")) addFluid(fluids, "gtceu:hydrochloric_acid");
        if (List.of(paths).contains("hydrofluoric_acid")) addFluid(fluids, "gtceu:hydrofluoric_acid");
    }

    private static void addFluidTag(Set<Fluid> fluids, ResourceLocation tagLocation) {
        TagKey<Fluid> tag = TagKey.create(Registries.FLUID, tagLocation);
        BuiltInRegistries.FLUID.getTag(tag).ifPresent(named -> named.forEach(holder -> {
            Fluid fluid = holder.value();
            ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
            if (isSourceFluid(fluid)) fluids.add(fluid);
        }));
    }

    private static void addFluid(Set<Fluid> fluids, String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return;
        Fluid candidate = BuiltInRegistries.FLUID.get(location);
        if (isSourceFluid(candidate)) fluids.add(candidate);
    }

    static MineralColor oreColor(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (id == null) return null;
        MineralColor color = oreColorPath(id.getPath());
        if (color != null) return color;
        if (isTagged(item, ORE_DICTIONARY_TAGS) || isTagged(item, RAW_MATERIAL_TAGS)
                || isTagged(item, DUST_TAGS)) return MineralColor.METALLIC;
        if (isTagged(item, GEM_TAGS) || isTagged(item, CRYSTAL_TAGS)
                || isTagged(item, CLUSTER_TAGS)) return MineralColor.CLEAR;
        return null;
    }

    static boolean isMetallicOreName(String path) {
        return oreColorPath(path) == MineralColor.METALLIC;
    }

    static boolean isMineralResourcePath(String path) {
        String normalized = path.toLowerCase(Locale.ROOT);
        return hasResourceSuffix(normalized)
                || normalized.startsWith("raw_") && normalized.endsWith("_block")
                || normalized.equals("sky_stone");
    }

    private static boolean hasResourceSuffix(String path) {
        return List.of("_ore", "_ore_block", "_raw", "_raw_block", "_raw_material", "_gem",
                "_gemstone", "_crystal", "_crystals", "_dust", "_cluster", "_shard", "_chunk",
                "_clump").stream().anyMatch(path::endsWith);
    }

    static MineralColor oreColorPath(String path) {
        String normalized = path.toLowerCase(Locale.ROOT);
        if (normalized.equals("sky_stone") || normalized.startsWith("sky_stone_")) return MineralColor.DARK;
        if (normalized.equals("ancient_debris")) return MineralColor.METALLIC;
        for (String token : normalized.split("[^a-z0-9]+")) {
            MineralColor color = switch (token) {
                case "coal", "lignite", "graphite", "anthracite" -> MineralColor.DARK;
                case "redstone", "copper", "ruby", "cinnabar", "cuprite", "crocoite" -> MineralColor.RED;
                case "lapis", "lazurite", "sapphire", "cobalt", "azurite", "aquamarine", "fluix" ->
                        MineralColor.BLUE;
                case "emerald", "peridot", "malachite", "olivine" -> MineralColor.GREEN;
                case "iron", "nickel", "tin", "lead", "silver", "zinc", "aluminum", "aluminium",
                        "titanium", "uranium", "osmium", "platinum", "iridium", "palladium", "chromium",
                        "manganese", "tungsten", "molybdenum", "vanadium", "thorium", "bauxite", "galena",
                        "cassiterite", "sphalerite", "pentlandite", "rutile", "zirconium", "niobium",
                        "tantalum", "chromite", "wolframite", "ilmenite", "monazite", "allthemodium",
                        "vibranium", "unobtainium" -> MineralColor.METALLIC;
                case "gold", "sulfur", "sulphur", "pyrite", "topaz", "amber", "ember", "glowstone" -> MineralColor.GOLD;
                case "diamond", "quartz", "certus", "fluorite", "amethyst", "apatite", "calcite", "salt",
                        "gypsum", "opal" -> MineralColor.CLEAR;
                default -> null;
            };
            if (color != null) return color;
        }
        if (normalized.endsWith("_ore") || normalized.endsWith("_ore_block")
                || normalized.endsWith("_raw") || normalized.endsWith("_raw_block")
                || normalized.endsWith("_raw_material") || normalized.endsWith("_dust")
                || normalized.endsWith("_chunk") || normalized.endsWith("_clump")) {
            return MineralColor.METALLIC;
        }
        if (normalized.endsWith("_gem") || normalized.endsWith("_gemstone")
                || normalized.endsWith("_crystal") || normalized.endsWith("_crystals")
                || normalized.endsWith("_cluster") || normalized.endsWith("_shard")) {
            return MineralColor.CLEAR;
        }
        return null;
    }

    private static MassKind massKind(Item item) {
        if (item == Items.DIRT || item == Items.SAND || item == Items.RED_SAND || item == Items.GRAVEL
                || item == Items.CLAY) return MassKind.SOIL;
        if (item == Items.ICE || item == Items.PACKED_ICE || item == Items.BLUE_ICE || item == Items.SNOW_BLOCK)
            return MassKind.ICE;
        return MassKind.ROCK;
    }

    @SafeVarargs
    private static List<WeightedOutput> list(WeightedOutput... entries) {
        return List.of(entries);
    }

    private static WeightedOutput w(int weight, OutputTemplate output) {
        return new WeightedOutput(weight, output);
    }

    enum MineralColor {
        DARK,
        RED,
        BLUE,
        GREEN,
        METALLIC,
        GOLD,
        CLEAR
    }

    private record WeightedOutput(int weight, OutputTemplate output) {
    }

    private interface OutputTemplate {
        Output resolve(Random random);

        List<Output> candidates();
    }

    public record ResourcePreview(List<ResourceLocation> items, List<ResourceLocation> fluids,
                                  List<PlanetaryLightningResource> lightning) {
        public ResourcePreview(List<ResourceLocation> items, List<ResourceLocation> fluids) {
            this(items, fluids, List.of());
        }
    }

    public record ResourceDiagnostics(List<ResourceLocation> scannedWorldgenResources,
                                      List<ResourceLocation> colorEligibleNaturalResources,
                                      List<ResourceLocation> unknownColorWorldgenResources,
                                      ResourcePreview finalPreview) {
    }

    public record Output(ItemStack item, FluidStack fluid, MassKind massKind) {
        public boolean isFluid() {
            return !fluid.isEmpty();
        }
    }

    public enum MassKind {
        ROCK("2.0", 2000L), SOIL("1.5", 1500L), ICE("0.9", 900L), FLUID("0.001", 1L);

        private final java.math.BigDecimal kgPerUnit;
        private final long milliKgPerUnit;

        MassKind(String kgPerUnit, long milliKgPerUnit) {
            this.kgPerUnit = new java.math.BigDecimal(kgPerUnit);
            this.milliKgPerUnit = milliKgPerUnit;
        }

        public java.math.BigDecimal kgPerUnit() {
            return kgPerUnit;
        }

        public long milliKgPerUnit() {
            return milliKgPerUnit;
        }
    }
}
