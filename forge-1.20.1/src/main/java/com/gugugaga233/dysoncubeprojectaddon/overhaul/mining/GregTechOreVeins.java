package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

final class GregTechOreVeins {
    private static final String API = "com.gregtechceu.gtceu.api.";
    private static final Logger LOGGER = LogUtils.getLogger();

    private GregTechOreVeins() {
    }

    static boolean available() {
        return ModList.get() != null && ModList.get().isLoaded("gtceu");
    }

    static boolean removesVanillaOres() {
        if (!available()) return false;
        try {
            Object config = Class.forName("com.gregtechceu.gtceu.config.ConfigHolder").getField("INSTANCE").get(null);
            Object worldGen = config.getClass().getField("worldgen").get(config);
            Object oreVeins = worldGen.getClass().getField("oreVeins").get(worldGen);
            return oreVeins.getClass().getField("removeVanillaOreGen").getBoolean(oreVeins);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Cannot read the GregTech vanilla ore switch", failure);
            return false;
        }
    }

    static Set<Block> scan(MinecraftServer server) {
        if (!available()) return Set.of();
        try {
            Object table = Class.forName(API + "registry.GTRegistries").getField("ORE_VEINS").get(null);
            Object entries = table.getClass().getMethod("entries").invoke(table);
            if (!(entries instanceof Iterable<?> registryEntries)) return Set.of();
            Class<?> prefixType = Class.forName(API + "data.tag.TagPrefix");
            Class<?> materialType = Class.forName(API + "data.chemical.material.Material");
            Object orePrefix = prefixType.getField("ore").get(null);
            Method getBlock = Class.forName(API + "data.chemical.ChemicalHelper")
                    .getMethod("getBlock", prefixType, materialType);
            Class<?> definition = Class.forName(API + "data.worldgen.GTOreDefinition");
            Method dimensions = definition.getMethod("dimensionFilter");
            Method biomes = definition.getMethod("biomes");
            Method weight = definition.getMethod("weight");
            Method density = definition.getMethod("density");
            Method generator = definition.getMethod("veinGenerator");
            Method allEntries = Class.forName(API + "data.worldgen.generator.VeinGenerator")
                    .getMethod("getAllEntries");
            Set<Block> blocks = new LinkedHashSet<>();
            Set<Object> activeBiomes = new HashSet<>();
            int eligibleVeins = 0;
            for (Object raw : registryEntries) {
                if (!(raw instanceof Map.Entry<?, ?> entry)) continue;
                Object vein = entry.getValue();
                try {
                    if (!(dimensions.invoke(vein) instanceof Set<?> allowed)
                            || !canGenerateInServer(allowed, biomes.invoke(vein), server, activeBiomes)
                            || ((Number) weight.invoke(vein)).intValue() <= 0
                            || !(((Number) density.invoke(vein)).floatValue() > 0)) continue;
                    Object generatorValue = generator.invoke(vein);
                    if (generatorValue == null || !(allEntries.invoke(generatorValue) instanceof Iterable<?> outputs)) continue;
                    eligibleVeins++;
                    for (Object output : outputs) {
                        if (!(output instanceof Map.Entry<?, ?> weighted)
                                || !(weighted.getValue() instanceof Number chance) || chance.intValue() <= 0
                                || !(weighted.getKey() instanceof Either<?, ?> value)) continue;
                        Object candidate = value.left().orElse(null);
                        if (candidate instanceof BlockState state) {
                            blocks.add(state.getBlock());
                        } else {
                            Object material = value.right().orElse(null);
                            if (material != null && getBlock.invoke(null, orePrefix, material) instanceof Block block) {
                                blocks.add(block);
                            }
                        }
                    }
                } catch (InvocationTargetException | RuntimeException | LinkageError failure) {
                    LOGGER.warn("Skipping unreadable GregTech ore vein {}", entry.getKey(), failure);
                }
            }
            LOGGER.info("Planetary resources read {} GregTech veins and {} distinct output blocks",
                    eligibleVeins, blocks.size());
            return Set.copyOf(blocks);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("GregTech ore vein catalog is unavailable", failure);
            return Set.of();
        }
    }

    static boolean matchesDimension(Set<?> allowed, Collection<ResourceKey<Level>> loadedDimensions) {
        return loadedDimensions.stream().anyMatch(allowed::contains);
    }

    static OreOutputs oreOutputs(Set<Block> blocks) {
        if (blocks.isEmpty() || !available()) return OreOutputs.EMPTY;
        Set<Item> ores = new HashSet<>();
        Map<Item, Item> drops = new HashMap<>();
        try {
            Class<?> oreType = Class.forName(API + "block.OreBlock");
            for (Block block : blocks) {
                if (oreType.isInstance(block)) ores.add(block.asItem());
            }
            var materialField = Class.forName(API + "block.MaterialBlock").getField("material");
            Class<?> prefixType = Class.forName(API + "data.tag.TagPrefix");
            Object rawOre = prefixType.getField("rawOre").get(null);
            Method getItem = Class.forName(API + "data.chemical.ChemicalHelper")
                    .getMethod("get", prefixType, materialField.getType());
            for (Block block : blocks) {
                if (!oreType.isInstance(block)) continue;
                Object material = materialField.get(block);
                if (getItem.invoke(null, rawOre, material) instanceof ItemStack stack && !stack.isEmpty()) {
                    String oreNamespace = BuiltInRegistries.ITEM.getKey(block.asItem()).getNamespace();
                    String rawNamespace = BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace();
                    if (rawNamespace.equals("gtceu") || !oreNamespace.equals("minecraft")
                            && rawNamespace.equals(oreNamespace)) {
                        drops.put(block.asItem(), stack.getItem());
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Cannot resolve GregTech raw ore outputs", failure);
        }
        return new OreOutputs(Set.copyOf(ores), Map.copyOf(drops));
    }

    record OreOutputs(Set<Item> ores, Map<Item, Item> rawDrops) {
        static final OreOutputs EMPTY = new OreOutputs(Set.of(), Map.of());
    }

    private static boolean canGenerateInServer(Set<?> dimensions, Object biomeSupplier, MinecraftServer server,
                                               Set<Object> possible) {
        if (!matchesDimension(dimensions, server.levelKeys())) return false;
        if (!(biomeSupplier instanceof Supplier<?> supplier) || !(supplier.get() instanceof HolderSet<?> biomes)
                || biomes.size() == 0) return true;
        possible.clear();
        for (var level : server.getAllLevels()) {
            if (dimensions.contains(level.dimension())) {
                possible.addAll(level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes());
            }
        }
        return biomes.stream().anyMatch(possible::contains);
    }
}
