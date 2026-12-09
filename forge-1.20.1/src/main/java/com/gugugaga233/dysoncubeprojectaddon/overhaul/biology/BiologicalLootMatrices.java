package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class BiologicalLootMatrices {
    public static final String DIRECTORY = "dyson_biology/loot_matrices";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<ResourceLocation, BiologicalLootSimulator.Result> matrices = Map.of();
    private static volatile BiologicalLootConfig configuration;

    private BiologicalLootMatrices() {
    }

    public static void configure(Path directory) {
        configuration = directory == null ? null : new BiologicalLootConfig(directory.resolve(BiologicalLootConfig.FILE_NAME));
    }

    public static void register(IEventBus bus) {
        configure(FMLPaths.CONFIGDIR.get());
        bus.addListener(BiologicalLootMatrices::registerReloadListener);
        bus.addListener(BiologicalLootMatrices::onServerStopped);
    }

    private static void registerReloadListener(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) BiologicalLootMatrices::reload);
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        matrices = Map.of();
        BiologicalCatalog.invalidate();
    }

    static void reload(ResourceManager resources) {
        Map<ResourceLocation, BiologicalLootSimulator.Result> next = new LinkedHashMap<>();
        BiologicalBuiltinLootMatrices.definitions().forEach((entity, encoded) -> {
            if (BuiltInRegistries.ENTITY_TYPE.containsKey(entity)) {
                next.put(entity, decodeResult(encoded));
            }
        });
        var files = resources.listResources(DIRECTORY, id -> id.getPath().endsWith(".json"));
        for (var entry : files.entrySet()) {
            ResourceLocation file = entry.getKey();
            String path = file.getPath();
            if (!path.startsWith(DIRECTORY + "/") || path.length() <= DIRECTORY.length() + 6) continue;
            ResourceLocation entity = new ResourceLocation(file.getNamespace(),
                    path.substring(DIRECTORY.length() + 1, path.length() - 5));
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(entity)) {
                LOGGER.warn("Ignoring biological loot matrix {} for unknown entity {}", file, entity);
                continue;
            }
            try (var reader = entry.getValue().openAsReader()) {
                next.put(entity, decodeResult(JsonParser.parseReader(reader)));
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Invalid biological loot matrix {}; eggs will be preserved", file, failure);
                next.put(entity, BiologicalLootSimulator.Result.failure("fixed_matrix_invalid"));
            }
        }
        BiologicalLootConfig current = configuration;
        if (current != null && !current.apply(next) && !matrices.isEmpty()) return;
        matrices = Map.copyOf(next);
        BiologicalCatalog.invalidate();
    }

    public static BiologicalLootSimulator.Result predict(ResourceLocation entity) {
        if (entity == null) return BiologicalLootSimulator.Result.failure("missing_context");
        BiologicalLootSimulator.Result matrix = matrices.get(entity);
        if (matrix == null) return BiologicalLootSimulator.Result.failure("fixed_matrix_missing");
        if (!matrix.supported()) return BiologicalLootSimulator.Result.failure(matrix.reason());
        return BiologicalLootSimulator.Result.success(matrix.drops().stream()
                .map(drop -> new BiologicalLootSimulator.PredictedDrop(drop.stack(), drop.amountPerInput()))
                .toList());
    }

    private static BiologicalLootSimulator.Result decodeResult(JsonElement encoded) {
        var drops = decode(encoded);
        return drops.isEmpty() ? BiologicalLootSimulator.Result.failure("fixed_matrix_empty")
                : BiologicalLootSimulator.Result.success(drops);
    }

    static List<BiologicalLootSimulator.PredictedDrop> decode(JsonElement encoded) {
        if (encoded == null || !encoded.isJsonObject()
                || !encoded.getAsJsonObject().has("drops")
                || !encoded.getAsJsonObject().get("drops").isJsonArray()) {
            throw new IllegalArgumentException("A biological loot matrix requires a drops array");
        }
        List<BiologicalLootSimulator.PredictedDrop> drops = new ArrayList<>();
        for (JsonElement element : encoded.getAsJsonObject().getAsJsonArray("drops")) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("A fixed drop must be an item object");
            JsonObject drop = element.getAsJsonObject();
            ResourceLocation id = ResourceLocation.tryParse(drop.get("id").getAsString());
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                throw new IllegalArgumentException("Unknown fixed drop item " + id);
            }
            JsonElement encodedCount = drop.get("count");
            int count = 1;
            if (encodedCount != null) {
                if (!encodedCount.isJsonPrimitive() || !encodedCount.getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("A fixed drop count must be a positive integer");
                }
                count = encodedCount.getAsBigDecimal().intValueExact();
            }
            if (count <= 0) throw new IllegalArgumentException("A fixed drop count must be positive");
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
            if (stack.isEmpty()) throw new IllegalArgumentException("A fixed drop cannot be empty");
            if (drop.has("nbt")) {
                if (!drop.get("nbt").isJsonPrimitive() || !drop.get("nbt").getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("The 1.20.1 nbt field requires an SNBT string");
                }
                try {
                    stack.setTag(TagParser.parseTag(drop.get("nbt").getAsString()));
                } catch (CommandSyntaxException invalid) {
                    throw new IllegalArgumentException("Invalid fixed drop NBT", invalid);
                }
            }
            if (drop.has("components")) {
                throw new IllegalArgumentException("Use 1.20.1 item NBT rather than data components");
            }
            if (drops.stream().anyMatch(existing -> ItemStack.isSameItemSameTags(existing.stack(), stack))) {
                throw new IllegalArgumentException("A fixed matrix cannot contain duplicate output identities");
            }
            drops.add(new BiologicalLootSimulator.PredictedDrop(stack, BigNumber.valueOf(count)));
        }
        return List.copyOf(drops);
    }
}
