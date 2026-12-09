package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;
import sonar.fluxnetworks.api.energy.BigNumber;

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

    public static void register(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) resources -> reload(resources, event.getRegistryAccess()));
    }

    public static void reload(ResourceManager resources, HolderLookup.Provider registries) {
        Map<ResourceLocation, BiologicalLootSimulator.Result> next = new LinkedHashMap<>();
        var files = resources.listResources(DIRECTORY, id -> id.getPath().endsWith(".json"));
        for (var entry : files.entrySet()) {
            ResourceLocation file = entry.getKey();
            String path = file.getPath();
            if (!path.startsWith(DIRECTORY + "/") || path.length() <= DIRECTORY.length() + 6) continue;
            ResourceLocation entity = ResourceLocation.fromNamespaceAndPath(file.getNamespace(),
                    path.substring(DIRECTORY.length() + 1, path.length() - 5));
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(entity)) {
                LOGGER.warn("Ignoring biological loot matrix {} for unknown entity {}", file, entity);
                continue;
            }
            try (var reader = entry.getValue().openAsReader()) {
                List<BiologicalLootSimulator.PredictedDrop> drops = decode(JsonParser.parseReader(reader), registries);
                next.put(entity, drops.isEmpty()
                        ? BiologicalLootSimulator.Result.failure("fixed_matrix_empty")
                        : BiologicalLootSimulator.Result.success(drops));
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Invalid biological loot matrix {}; eggs will be preserved", file, failure);
                next.put(entity, BiologicalLootSimulator.Result.failure("fixed_matrix_invalid"));
            }
        }
        BiologicalLootConfig current = configuration;
        if (current != null && !current.apply(next, registries)) return;
        matrices = Map.copyOf(next);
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

    static List<BiologicalLootSimulator.PredictedDrop> decode(
            JsonElement encoded, HolderLookup.Provider registries) {
        if (encoded == null || !encoded.isJsonObject()
                || !encoded.getAsJsonObject().has("drops")
                || !encoded.getAsJsonObject().get("drops").isJsonArray()) {
            throw new IllegalArgumentException("A biological loot matrix requires a drops array");
        }
        List<BiologicalLootSimulator.PredictedDrop> drops = new ArrayList<>();
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        for (JsonElement element : encoded.getAsJsonObject().getAsJsonArray("drops")) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("A fixed drop must be an item object");
            JsonObject drop = element.getAsJsonObject().deepCopy();
            JsonElement encodedCount = drop.get("count");
            int count = 1;
            if (encodedCount != null) {
                if (!encodedCount.isJsonPrimitive() || !encodedCount.getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("A fixed drop count must be a positive integer");
                }
                count = encodedCount.getAsBigDecimal().intValueExact();
            }
            if (count <= 0) throw new IllegalArgumentException("A fixed drop count must be positive");
            drop.addProperty("count", 1);
            ItemStack stack = ItemStack.CODEC.parse(ops, drop).getOrThrow();
            if (stack.isEmpty()) throw new IllegalArgumentException("A fixed drop cannot be empty");
            if (drops.stream().anyMatch(existing -> ItemStack.isSameItemSameComponents(existing.stack(), stack))) {
                throw new IllegalArgumentException("A fixed matrix cannot contain duplicate output identities");
            }
            drops.add(new BiologicalLootSimulator.PredictedDrop(stack, BigNumber.valueOf(count)));
        }
        return List.copyOf(drops);
    }
}
