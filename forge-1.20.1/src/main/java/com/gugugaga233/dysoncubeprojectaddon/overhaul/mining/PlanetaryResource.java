package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.config.ModConfigEvent;

public final class PlanetaryResource {
    private static final String C = "c";
    private static final List<String> COMMON_TAG_NAMESPACES = List.of(C, "forge", "neoforge");
    private static final Set<PlanetType> GAS_FLUID_PLANETS = EnumSet.of(PlanetType.HOT_JUPITER,
            PlanetType.COLD_JUPITER, PlanetType.SUPER_JUPITER, PlanetType.ICE_GIANT, PlanetType.HOT_NEPTUNE,
            PlanetType.MINI_NEPTUNE);
    private static final List<String> LEGACY_GAS_FLUID_IDS = List.of("mekanism:hydrogen", "mekanism:oxygen",
            "mekanism:chlorine", "gtceu:hydrogen", "gtceu:helium", "gtceu:oxygen", "gtceu:nitrogen", "gtceu:methane");
    private static final int NATURAL_ORE_POOL_WEIGHT = 20;
    private static final Output EMPTY_OUTPUT = new Output(ItemStack.EMPTY, FluidStack.EMPTY, MassKind.ROCK);
    private static volatile ServerCatalog cachedCatalog;
    private static final java.util.concurrent.atomic.AtomicLong CONFIG_REVISION =
            new java.util.concurrent.atomic.AtomicLong();

    private PlanetaryResource() {
    }

    public static Output roll(PlanetType type, Random random) {
        return roll(pool(type), random);
    }

    public static Output roll(PlanetType type, Random random, MinecraftServer server, MiningOreMode mode) {
        return miningPools(type, server).roll(mode, random);
    }

    private static WeightedOutput select(List<WeightedOutput> pool, long total, Random random) {
        if (pool.isEmpty()) return null;
        long selected = total > Integer.MAX_VALUE
                ? random.nextLong(total) : random.nextInt((int) Math.max(1L, total));
        for (WeightedOutput entry : pool) {
            selected -= entry.weight();
            if (selected < 0) {
                return entry;
            }
        }
        return null;
    }

    private static Output roll(List<WeightedOutput> pool, Random random) {
        WeightedOutput entry = select(pool, pool.stream().mapToLong(WeightedOutput::weight).sum(), random);
        return entry == null ? EMPTY_OUTPUT : entry.output().resolve(random);
    }

    public static ResourcePreview preview(PlanetType type) {
        return preview(pool(type));
    }

    public static ResourcePreview preview(PlanetType type, MinecraftServer server, MiningOreMode mode) {
        return miningPools(type, server).preview(mode);
    }

    public static boolean hasResources(PlanetType type, MinecraftServer server, MiningOreMode mode) {
        ResourcePreview preview = preview(type, server, mode);
        return !preview.items().isEmpty() || !preview.fluids().isEmpty();
    }

    public static boolean isGregTechMiningAvailable() {
        return GregTechOreVeins.available();
    }

    private static MiningPools miningPools(PlanetType type, MinecraftServer server) {
        return server == null ? miningPools(pool(type), type.id(), ResourceRules.EMPTY, GregTechOreVeins.OreOutputs.EMPTY)
                : catalog(server).resources().get(type);
    }

    static ResourceDiagnostics diagnostics(PlanetType type, MinecraftServer server) {
        ServerCatalog catalog = catalog(server);
        List<ResourceLocation> eligible = catalog.naturalOres().stream()
                .filter(item -> oreColors(type).contains(oreColor(item)))
                .map(BuiltInRegistries.ITEM::getKey).toList();
        MiningPools pools = catalog.resources().get(type);
        return new ResourceDiagnostics(eligible, pools.preview(MiningOreMode.NORMAL),
                pools.preview(MiningOreMode.GREGTECH));
    }

    static List<ResourceLocation> scannedOres(MinecraftServer server) {
        return catalog(server).naturalOres().stream().map(BuiltInRegistries.ITEM::getKey).toList();
    }

    private static ResourcePreview preview(List<WeightedOutput> pool) {
        Set<ResourceLocation> items = new LinkedHashSet<>();
        Set<ResourceLocation> fluids = new LinkedHashSet<>();
        for (WeightedOutput entry : pool) {
            for (Output output : entry.output().candidates()) {
                if (!output.item().isEmpty()) {
                    items.add(BuiltInRegistries.ITEM.getKey(output.item().getItem()));
                }
                if (!output.fluid().isEmpty()) {
                    fluids.add(BuiltInRegistries.FLUID.getKey(output.fluid().getFluid()));
                }
            }
        }
        return new ResourcePreview(List.copyOf(items), List.copyOf(fluids));
    }

    public static void registerReloadHooks(IEventBus bus, IEventBus modBus) {
        bus.addListener(PlanetaryResource::onDatapackSync);
        bus.addListener(PlanetaryResource::onLevelLoad);
        bus.addListener(PlanetaryResource::onServerStopped);
        modBus.addListener(PlanetaryResource::onConfigReload);
    }

    private static void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == DCPConfig.SPEC) CONFIG_REVISION.incrementAndGet();
    }

    private static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) cachedCatalog = null;
    }

    private static void onLevelLoad(LevelEvent.Load event) {
        if (!event.getLevel().isClientSide()) cachedCatalog = null;
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        cachedCatalog = null;
    }

    private static ServerCatalog catalog(MinecraftServer server) {
        boolean scanGt = !DCPConfig.SPEC.isLoaded() || DCPConfig.SCAN_GREGTECH_ORES.get();
        long revision = CONFIG_REVISION.get();
        ServerCatalog current = cachedCatalog;
        if (current != null && current.server() == server && current.scanGt() == scanGt
                && current.configRevision() == revision) return current;

        ResourceRules rules = ResourceRules.load();
        Set<Block> resourceBlocks = scanBiomeOres(server);
        int biomeCount = resourceBlocks.size();
        boolean removeVanilla = GregTechOreVeins.removesVanillaOres();
        if (removeVanilla) resourceBlocks.removeIf(block -> isVanillaRegularOre(block.asItem()));
        Set<Block> gtBlocks = scanGt ? GregTechOreVeins.scan(server) : Set.of();
        resourceBlocks.addAll(gtBlocks);
        GregTechOreVeins.OreOutputs gregTech = GregTechOreVeins.oreOutputs(resourceBlocks);
        List<Item> ores = resourceBlocks.stream().map(Block::asItem)
                .filter(item -> isNaturalOreItem(item) || gregTech.ores().contains(item))
                .distinct().sorted(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString())).toList();
        Map<PlanetType, MiningPools> resources = new EnumMap<>(PlanetType.class);
        for (PlanetType type : PlanetType.values()) {
            resources.put(type, miningPools(type, ores, rules, gregTech));
        }
        LogUtils.getLogger().info("Planetary resources rebuilt: biome ore blocks={}, GregTech output blocks={}, "
                        + "accepted ores={}, GregTech scan={}, vanilla ores disabled={}",
                biomeCount, gtBlocks.size(), ores.size(), scanGt, removeVanilla);
        current = new ServerCatalog(server, scanGt, revision, ores, Map.copyOf(resources));
        cachedCatalog = current;
        return current;
    }

    private static Set<Block> scanBiomeOres(MinecraftServer server) {
        Set<Block> blocks = new HashSet<>();
        NaturalResourceFeatureScan scan = new NaturalResourceFeatureScan(feature -> {
            if (feature.config() instanceof OreConfiguration ore) {
                ore.targetStates.forEach(target -> blocks.add(target.state.getBlock()));
            }
        });
        Set<Holder<Biome>> biomes = new HashSet<>();
        for (var level : server.getAllLevels()) {
            biomes.addAll(level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes());
        }
        for (Holder<Biome> biome : biomes) {
            biome.value().getGenerationSettings().features().forEach(features ->
                    features.forEach(feature -> scan.scan(feature.value())));
        }
        return blocks;
    }

    static PoolSnapshot snapshot(PlanetType type, List<Item> naturalOres) {
        return snapshot(type, naturalOres, ResourceRules.EMPTY);
    }

    static PoolSnapshot snapshot(PlanetType type, List<Item> naturalOres, ResourceRules rules) {
        return new PoolSnapshot(configuredEntries(type, naturalOres, rules, Set.of()));
    }

    static MiningPools miningPools(PlanetType type, List<Item> naturalOres, ResourceRules rules,
                                   GregTechOreVeins.OreOutputs gregTech) {
        return miningPools(configuredEntries(type, naturalOres, rules, gregTech.ores()), type.id(), rules, gregTech);
    }

    private static List<WeightedOutput> configuredEntries(PlanetType type, List<Item> naturalOres, ResourceRules rules,
                                                          Set<Item> gregTechOres) {
        Set<Item> ores = new LinkedHashSet<>(naturalOres);
        Set<MineralColor> colors = oreColors(type);
        Set<Item> represented = new HashSet<>();
        List<WeightedOutput> entries = new ArrayList<>();
        for (WeightedOutput entry : pool(type)) {
            List<Output> candidates = entry.output().candidates().stream()
                    .filter(output -> output.isFluid() || !isNaturalOreItem(output.item().getItem())
                            && !gregTechOres.contains(output.item().getItem())
                            || ores.contains(output.item().getItem()) && colors.contains(oreColor(output.item().getItem())))
                    .toList();
            if (candidates.isEmpty()) continue;
            candidates.stream().filter(output -> !output.item().isEmpty())
                    .forEach(output -> represented.add(output.item().getItem()));
            entries.add(w(entry.weight(), snapshotTemplate(candidates)));
        }
        List<Output> additional = ores.stream()
                .filter(item -> !represented.contains(item) && colors.contains(oreColor(item))
                        && (isNaturalOreItem(item) || gregTechOres.contains(item)))
                .distinct()
                .map(item -> new Output(new ItemStack(item), FluidStack.EMPTY, MassKind.ROCK))
                .toList();
        if (!additional.isEmpty()) entries.add(w(NATURAL_ORE_POOL_WEIGHT, snapshotTemplate(additional)));
        return applyResourceRules(type.id(), entries, rules);
    }

    private static MiningPools miningPools(List<WeightedOutput> configured, String planet, ResourceRules rules,
                                           GregTechOreVeins.OreOutputs gregTech) {
        Set<ResourceLocation> disabled = disabledIds(planet, rules.disabledOres());
        Set<ResourceLocation> overridden = weightedIds(planet, rules.oreOverrides(), disabled).keySet();
        Set<Item> rawItems = new HashSet<>(gregTech.rawDrops().values());
        List<WeightedOutput> normal = new ArrayList<>();
        List<WeightedOutput> gt = new ArrayList<>();
        for (WeightedOutput entry : configured) {
            List<Output> normalChoices = new ArrayList<>();
            Map<Item, Output> gtChoices = new LinkedHashMap<>();
            for (Output output : entry.output().candidates()) {
                if (output.isFluid()) continue;
                Item item = output.item().getItem();
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
                boolean gtItem = id.getNamespace().equals("gtceu") || gregTech.ores().contains(item)
                        || rawItems.contains(item);
                if (!gtItem) {
                    normalChoices.add(output);
                    continue;
                }
                if (!gregTech.ores().contains(item) && !rawItems.contains(item) && !isNaturalOreItem(item)
                        && !id.getPath().startsWith("raw_")) continue;
                Item raw = gregTech.rawDrops().get(item);
                if (raw == null) {
                    gtChoices.putIfAbsent(item, output);
                } else {
                    ResourceLocation rawId = BuiltInRegistries.ITEM.getKey(raw);
                    if (!disabled.contains(rawId) && !overridden.contains(rawId)) {
                        gtChoices.putIfAbsent(raw, new Output(new ItemStack(raw), FluidStack.EMPTY, output.massKind()));
                    }
                }
            }
            if (!normalChoices.isEmpty()) normal.add(w(entry.weight(), snapshotTemplate(List.copyOf(normalChoices))));
            if (!gtChoices.isEmpty()) gt.add(w(entry.weight(), snapshotTemplate(List.copyOf(gtChoices.values()))));
        }
        return new MiningPools(new PoolSnapshot(configured), new PoolSnapshot(normal), new PoolSnapshot(gt));
    }

    private static List<WeightedOutput> applyResourceRules(String planet, List<WeightedOutput> entries,
                                                          ResourceRules rules) {
        Set<ResourceLocation> disabledItems = disabledIds(planet, rules.disabledOres());
        Set<ResourceLocation> disabledFluids = disabledIds(planet, rules.disabledFluids());
        Map<ResourceLocation, Integer> items = weightedIds(planet, rules.oreOverrides(), disabledItems);
        Map<ResourceLocation, Integer> fluids = weightedIds(planet, rules.fluidOverrides(), disabledFluids);
        Set<Fluid> represented = new HashSet<>();
        List<WeightedOutput> result = new ArrayList<>();
        for (WeightedOutput entry : entries) {
            List<Output> kept = entry.output().candidates().stream().filter(output -> {
                if (!output.isFluid()) {
                    ResourceLocation id = BuiltInRegistries.ITEM.getKey(output.item().getItem());
                    return !disabledItems.contains(id) && !items.containsKey(id);
                }
                Fluid fluid = output.fluid().getFluid();
                ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
                if (disabledFluids.contains(id) || fluids.containsKey(id)) return false;
                represented.add(fluid);
                return true;
            }).toList();
            if (!kept.isEmpty()) result.add(w(entry.weight(), snapshotTemplate(kept)));
        }
        items.forEach((id, weight) -> {
            Item item = BuiltInRegistries.ITEM.get(id);
            if (item != Items.AIR) result.add(w(weight, direct(item)));
        });
        fluids.forEach((id, weight) -> {
            Fluid fluid = BuiltInRegistries.FLUID.get(id);
            if (isSourceFluid(fluid)) {
                represented.add(fluid);
                result.add(w(weight, fluid(fluid)));
            }
        });
        weightedIds(planet, rules.fluidTags(), Set.of()).forEach((id, weight) -> {
            TagKey<Fluid> tag = TagKey.create(Registries.FLUID, id);
            BuiltInRegistries.FLUID.getTag(tag).ifPresent(members -> {
                List<Output> tagged = new ArrayList<>();
                for (Holder<Fluid> member : members) {
                    Fluid fluid = member.value();
                    if (isSourceFluid(fluid) && !disabledFluids.contains(BuiltInRegistries.FLUID.getKey(fluid))
                            && represented.add(fluid)) {
                        tagged.add(new Output(ItemStack.EMPTY, new FluidStack(fluid, 1), MassKind.FLUID));
                    }
                }
                if (!tagged.isEmpty()) result.add(w(weight, snapshotTemplate(tagged)));
            });
        });
        return List.copyOf(result);
    }

    private static boolean isSourceFluid(Fluid fluid) {
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        return fluid != Fluids.EMPTY && id != null && isSourceFluidPath(id.getPath())
                && (!(fluid instanceof FlowingFluid flowing) || flowing.getSource() == fluid);
    }

    private static Set<ResourceLocation> disabledIds(String planet, List<? extends String> configured) {
        Set<ResourceLocation> ids = new HashSet<>();
        for (String rule : configured) {
            String[] parts = rule.split("\\|", -1);
            if (parts.length != 2 || !planet.equals(parts[0]) || parts[1].isEmpty()) continue;
            ResourceLocation id = ResourceLocation.tryParse(parts[1]);
            if (id != null) ids.add(id);
        }
        return ids;
    }

    private static Map<ResourceLocation, Integer> weightedIds(String planet, List<? extends String> configured,
                                                              Set<ResourceLocation> disabled) {
        Map<ResourceLocation, Integer> weights = new LinkedHashMap<>();
        for (String rule : configured) {
            String[] parts = rule.split("\\|", -1);
            if (parts.length != 3 || !planet.equals(parts[0]) || parts[1].isEmpty()) continue;
            ResourceLocation id = ResourceLocation.tryParse(parts[1]);
            if (id == null || disabled.contains(id)) continue;
            try {
                int weight = Integer.parseInt(parts[2]);
                if (weight > 0 && weight <= 1_000_000) weights.put(id, weight);
            } catch (NumberFormatException invalid) {
                LogUtils.getLogger().debug("Invalid planetary resource weight in {}", rule);
            }
        }
        return weights;
    }

    private static OutputTemplate snapshotTemplate(List<Output> candidates) {
        return template(random -> {
            Output selected = candidates.get(random.nextInt(candidates.size()));
            return new Output(selected.item().copy(), selected.fluid().copy(), selected.massKind());
        }, () -> candidates);
    }

    private static boolean isVanillaRegularOre(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return "minecraft".equals(id.getNamespace()) && id.getPath().endsWith("_ore")
                && item != Items.NETHER_GOLD_ORE && item != Items.NETHER_QUARTZ_ORE;
    }

    private static boolean isNaturalOreItem(Item item) {
        if (!(item instanceof BlockItem)) return false;
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        return path.endsWith("_ore") || path.endsWith("_ore_block") || path.startsWith("ore_")
                || path.startsWith("raw_") && path.endsWith("_block") || path.equals("ancient_debris")
                || item.builtInRegistryHolder().is(TagKey.create(Registries.ITEM, new ResourceLocation("forge", "ores")))
                || item.builtInRegistryHolder().is(TagKey.create(Registries.ITEM, new ResourceLocation("c", "ores")));
    }

    private static Set<MineralColor> oreColors(PlanetType type) {
        return switch (type) {
            case SILICATE -> EnumSet.of(MineralColor.METALLIC, MineralColor.CLEAR);
            case OCEAN_PLANET, ICE_GIANT -> EnumSet.of(MineralColor.BLUE, MineralColor.CLEAR, MineralColor.METALLIC);
            case ICE_PLANET -> EnumSet.of(MineralColor.BLUE, MineralColor.CLEAR);
            case CARBON -> EnumSet.of(MineralColor.DARK, MineralColor.BLUE, MineralColor.CLEAR);
            case IRON_PLANET, COLD_JUPITER -> EnumSet.of(MineralColor.METALLIC, MineralColor.GOLD);
            case LAVA_PLANET -> EnumSet.of(MineralColor.RED, MineralColor.GOLD);
            case DESERT_PLANET -> EnumSet.of(MineralColor.GOLD, MineralColor.CLEAR);
            case SUPER_EARTH, SYMBIOTIC -> EnumSet.allOf(MineralColor.class);
            case SUB_EARTH -> EnumSet.of(MineralColor.DARK, MineralColor.METALLIC);
            case HOT_JUPITER, SUPER_JUPITER -> EnumSet.of(MineralColor.METALLIC, MineralColor.GOLD, MineralColor.RED);
            case HOT_NEPTUNE, MINI_NEPTUNE -> EnumSet.of(MineralColor.METALLIC, MineralColor.BLUE);
            case BINARY_RING -> EnumSet.of(MineralColor.METALLIC, MineralColor.GOLD, MineralColor.CLEAR);
            case ROGUE -> EnumSet.of(MineralColor.DARK, MineralColor.METALLIC, MineralColor.RED, MineralColor.GOLD);
        };
    }

    private static MineralColor oreColor(Item item) {
        String path = BuiltInRegistries.ITEM.getKey(item).getPath().toLowerCase(Locale.ROOT);
        for (String token : path.split("[^a-z0-9]+")) {
            MineralColor color = switch (token) {
                case "coal", "lignite", "graphite", "anthracite" -> MineralColor.DARK;
                case "redstone", "copper", "ruby", "cinnabar", "cuprite", "crocoite" -> MineralColor.RED;
                case "lapis", "lazurite", "sapphire", "cobalt", "azurite", "aquamarine", "fluix", "blue" ->
                        MineralColor.BLUE;
                case "emerald", "peridot", "malachite", "olivine" -> MineralColor.GREEN;
                case "gold", "sulfur", "sulphur", "pyrite", "topaz", "amber", "ember", "glowstone" ->
                        MineralColor.GOLD;
                case "diamond", "quartz", "quartzite", "certus", "fluorite", "amethyst", "apatite", "calcite",
                     "salt", "gypsum", "opal" -> MineralColor.CLEAR;
                default -> null;
            };
            if (color != null) return color;
        }
        return MineralColor.METALLIC;
    }

    private enum MineralColor { DARK, RED, BLUE, GREEN, METALLIC, GOLD, CLEAR }

    private record ServerCatalog(MinecraftServer server, boolean scanGt, long configRevision, List<Item> naturalOres,
                                 Map<PlanetType, MiningPools> resources) {
    }

    record ResourceDiagnostics(List<ResourceLocation> colorEligible, ResourcePreview preview,
                               ResourcePreview gregTechPreview) {
    }

    record ResourceRules(List<? extends String> oreOverrides, List<? extends String> disabledOres,
                         List<? extends String> fluidOverrides, List<? extends String> fluidTags,
                         List<? extends String> disabledFluids) {
        static final ResourceRules EMPTY = new ResourceRules(List.of(), List.of(), List.of(), List.of(), List.of());

        static ResourceRules load() {
            return !DCPConfig.SPEC.isLoaded() ? EMPTY : new ResourceRules(DCPConfig.ORE_OVERRIDES.get(),
                    DCPConfig.DISABLED_ORES.get(), DCPConfig.FLUID_OVERRIDES.get(), DCPConfig.FLUID_TAGS.get(),
                    DCPConfig.DISABLED_FLUIDS.get());
        }
    }

    record PoolSnapshot(List<WeightedOutput> entries, ResourcePreview preview, long totalWeight) {
        PoolSnapshot(List<WeightedOutput> entries) {
            this(List.copyOf(entries), PlanetaryResource.preview(entries),
                    entries.stream().mapToLong(WeightedOutput::weight).sum());
        }

        WeightedOutput select(Random random) {
            return PlanetaryResource.select(entries, totalWeight, random);
        }

        Output roll(Random random) {
            WeightedOutput entry = select(random);
            return entry == null ? EMPTY_OUTPUT : entry.output().resolve(random);
        }
    }

    static final class MiningPools {
        private final PoolSnapshot base;
        private final PoolSnapshot normal;
        private final PoolSnapshot gregTech;
        private final ResourcePreview normalPreview;
        private final ResourcePreview gregTechPreview;

        MiningPools(PoolSnapshot base, PoolSnapshot normal, PoolSnapshot gregTech) {
            this.base = base;
            this.normal = normal;
            this.gregTech = gregTech;
            this.normalPreview = new ResourcePreview(normal.preview().items(), base.preview().fluids());
            this.gregTechPreview = new ResourcePreview(gregTech.preview().items(), base.preview().fluids());
        }

        ResourcePreview preview(MiningOreMode mode) {
            return mode == MiningOreMode.GREGTECH ? gregTechPreview : normalPreview;
        }

        Output roll(MiningOreMode mode, Random random) {
            PoolSnapshot items = mode == MiningOreMode.GREGTECH ? gregTech : normal;
            if (base.preview().fluids().isEmpty()) return items.roll(random);
            WeightedOutput entry = base.select(random);
            if (entry != null && entry.output().candidates().get(0).isFluid()) {
                return entry.output().resolve(random);
            }
            return items.roll(random);
        }
    }

    private static List<WeightedOutput> pool(PlanetType type) {
        return switch (type) {
            case SILICATE -> list(
                    w(40, item(C, "stone", Items.STONE)),
                    w(20, item(C, "cobblestone", Items.COBBLESTONE)),
                    w(10, item(C, "granite", Items.GRANITE)),
                    w(10, item(C, "diorite", Items.DIORITE)),
                    w(10, item(C, "andesite", Items.ANDESITE)),
                    w(5, item(C, "dirt", Items.DIRT)),
                    w(5, item(C, "sand", Items.SAND)));
            case CARBON -> list(
                    w(2, ore("diamond", Items.DIAMOND_ORE)),
                    w(8, ore("lapis", Items.LAPIS_ORE)),
                    w(60, item(C, "stone", Items.STONE)),
                    w(30, item(C, "deepslate", Items.DEEPSLATE)));
            case IRON_PLANET -> list(
                    w(50, ore("iron", Items.IRON_ORE)),
                    w(20, ore("gold", Items.GOLD_ORE)),
                    w(30, item(C, "stone", Items.STONE)));
            case LAVA_PLANET -> list(
                    w(20, fluid(Fluids.LAVA)), w(25, optionalFluids(type)),
                    w(15, item(C, "obsidian", Items.OBSIDIAN)), w(15, item(C, "basalt", Items.BASALT)),
                    w(10, item(C, "tuff", Items.TUFF)), w(5, ore("redstone", Items.REDSTONE_ORE)),
                    w(10, item(C, "netherrack", Items.NETHERRACK)));
            case DESERT_PLANET -> list(
                    w(35, item(C, "sand", Items.SAND)), w(20, item(C, "red_sand", Items.RED_SAND)),
                    w(15, item(C, "gravel", Items.GRAVEL)), w(10, item(C, "sandstone", Items.SANDSTONE)),
                    w(10, ore("gold", Items.GOLD_ORE)), w(10, optionalFluids(type)));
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
                    w(10, ore("iron", Items.IRON_ORE)), w(5, ore("gold", Items.GOLD_ORE)),
                    w(2, ore("diamond", Items.DIAMOND_ORE)), w(5, ore("redstone", Items.REDSTONE_ORE)),
                    w(5, ore("lapis", Items.LAPIS_ORE)), w(40, item(C, "stone", Items.STONE)),
                    w(20, item(C, "deepslate", Items.DEEPSLATE)), w(10, item(C, "dirt", Items.DIRT)),
                    w(3, item(C, "cobblestone", Items.COBBLESTONE)));
            case SUB_EARTH -> list(
                    w(50, item(C, "stone", Items.STONE)), w(20, item(C, "cobblestone", Items.COBBLESTONE)),
                    w(20, item(C, "dirt", Items.DIRT)), w(10, ore("iron", Items.IRON_ORE)));
            case HOT_JUPITER, COLD_JUPITER, SUPER_JUPITER -> giantPool(type);
            case ICE_GIANT -> list(
                    w(35, fluid(Fluids.WATER)), w(15, optionalFluids(type)), w(15, direct(Items.ICE)),
                    w(10, item(C, "stone", Items.STONE)), w(2, ore("diamond", Items.DIAMOND_ORE)),
                    w(8, ore("lapis", Items.LAPIS_ORE)), w(10, ore("iron", Items.IRON_ORE)),
                    w(5, direct(Items.SNOW_BLOCK)));
            case HOT_NEPTUNE -> list(
                    w(25, fluid(Fluids.WATER)), w(25, optionalFluids(type)),
                    w(15, ore("iron", Items.IRON_ORE)), w(10, ore("lapis", Items.LAPIS_ORE)),
                    w(15, direct(Items.ICE)), w(10, item(C, "sand", Items.SAND)));
            case MINI_NEPTUNE -> list(
                    w(25, fluid(Fluids.WATER)), w(25, optionalFluids(type)),
                    w(15, ore("iron", Items.IRON_ORE)), w(10, ore("lapis", Items.LAPIS_ORE)),
                    w(15, item(C, "stone", Items.STONE)), w(5, direct(Items.ICE)),
                    w(5, item(C, "dirt", Items.DIRT)));
            case SYMBIOTIC -> list(
                    w(5, ore("iron", Items.IRON_ORE)), w(5, ore("gold", Items.GOLD_ORE)),
                    w(5, ore("copper", Items.COPPER_ORE)), w(5, ore("redstone", Items.REDSTONE_ORE)),
                    w(5, ore("lapis", Items.LAPIS_ORE)), w(5, ore("diamond", Items.DIAMOND_ORE)),
                    w(5, ore("emerald", Items.EMERALD_ORE)), w(5, ore("coal", Items.COAL_ORE)),
                    w(30, item(C, "stone", Items.STONE)), w(20, item(C, "deepslate", Items.DEEPSLATE)),
                    w(10, item(C, "cobblestone", Items.COBBLESTONE)), w(10, item(C, "dirt", Items.DIRT)));
            case BINARY_RING -> list(
                    w(30, ore("iron", Items.IRON_ORE)), w(20, ore("gold", Items.GOLD_ORE)),
                    w(5, ore("diamond", Items.DIAMOND_ORE)), w(45, item(C, "stone", Items.STONE)));
            case ROGUE -> roguePool(type);
        };
    }

    private static List<WeightedOutput> giantPool(PlanetType type) {
        return switch (type) {
            case HOT_JUPITER -> list(w(30, ore("iron", Items.IRON_ORE)), w(20, ore("gold", Items.GOLD_ORE)),
                    w(10, ore("redstone", Items.REDSTONE_ORE)), w(40, optionalFluids(type)));
            case COLD_JUPITER -> list(w(30, ore("iron", Items.IRON_ORE)), w(20, ore("gold", Items.GOLD_ORE)),
                    w(50, optionalFluids(type)));
            case SUPER_JUPITER -> list(w(20, ore("iron", Items.IRON_ORE)), w(12, ore("gold", Items.GOLD_ORE)),
                    w(8, ore("redstone", Items.REDSTONE_ORE)), w(60, optionalFluids(type)));
            default -> list(w(100, optionalFluids(type)));
        };
    }

    private static List<WeightedOutput> roguePool(PlanetType ignored) {
        return list(w(1, item(C, "stone", Items.STONE)), w(1, item(C, "deepslate", Items.DEEPSLATE)),
                w(1, ore("iron", Items.IRON_ORE)), w(1, ore("gold", Items.GOLD_ORE)),
                w(1, ore("coal", Items.COAL_ORE)), w(1, direct(Items.ICE)));
    }

    private static OutputTemplate optionalFluids(PlanetType type) {
        var candidates = compoundFluids(type).stream()
                .map(fluid -> new Output(ItemStack.EMPTY, new FluidStack(fluid, 1), MassKind.FLUID)).toList();
        return snapshotTemplate(candidates);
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

    private static OutputTemplate ore(String name, Item fallback) {
        return item(C, "ores/" + name, fallback);
    }

    private static OutputTemplate direct(Item item) {
        return template(random -> new Output(new ItemStack(item), FluidStack.EMPTY, massKind(item)),
                () -> List.of(new Output(new ItemStack(item), FluidStack.EMPTY, massKind(item))));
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
                new ResourceLocation(namespace, path));
        Optional<? extends Iterable<Holder<Item>>> holders = BuiltInRegistries.ITEM.getTag(tag).map(named -> named);
        if (holders.isPresent()) {
            List<Item> matches = new ArrayList<>();
            holders.get().forEach(holder -> matches.add(holder.value()));
            if (!matches.isEmpty()) return matches;
        }
        return List.of(fallback);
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
        if (GAS_FLUID_PLANETS.contains(type)) {
            for (String gas : LEGACY_GAS_FLUID_IDS) addFluid(fluids, gas);
        }
        if (fluids.isEmpty()) fluids.add(Fluids.WATER);
        return List.copyOf(fluids);
    }

    private static void addRuntimeCompoundFluids(Set<Fluid> fluids, Set<String> compounds) {
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (!isSourceFluid(fluid)) continue;
            ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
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
                addFluidTag(fluids, new ResourceLocation(namespace, path));
                addFluidTag(fluids, new ResourceLocation(namespace, "fluids/" + path));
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
            if (isSourceFluid(fluid)) fluids.add(fluid);
        }));
    }

    private static void addFluid(Set<Fluid> fluids, String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return;
        Fluid candidate = BuiltInRegistries.FLUID.get(location);
        if (isSourceFluid(candidate)) fluids.add(candidate);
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

    private record WeightedOutput(int weight, OutputTemplate output) {
    }

    private interface OutputTemplate {
        Output resolve(Random random);

        List<Output> candidates();
    }

    public record ResourcePreview(List<ResourceLocation> items, List<ResourceLocation> fluids) {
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
