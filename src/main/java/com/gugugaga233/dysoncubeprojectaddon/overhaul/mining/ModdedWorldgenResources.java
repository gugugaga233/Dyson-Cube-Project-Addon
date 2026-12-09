package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

final class ModdedWorldgenResources {
    private static final Set<ResourceLocation> ORE_TARGET_PREDICATES = Set.of(
            ResourceLocation.parse("minecraft:block_match"),
            ResourceLocation.parse("minecraft:blockstate_match"),
            ResourceLocation.parse("minecraft:random_block_match"),
            ResourceLocation.parse("minecraft:tag_match"));
    private static final ResourceLocation ROCK_CRYSTAL = ResourceLocation.parse(
            "astralsorcery:rock_crystal_ore");
    private static final ResourceLocation RESOURCE_NODE = ResourceLocation.parse("oritech:resource_node");
    private static final ResourceLocation URANIUM_PATCH = ResourceLocation.parse("oritech:uranium_patch");
    private static final ResourceLocation SALT_DISK = ResourceLocation.parse("mekanism:disk");
    private static final Set<ResourceLocation> NATURAL_BASE_BLOCKS = Set.of(
            ResourceLocation.parse("mekanism:block_salt"),
            ResourceLocation.parse("mysticalagriculture:soulstone"));

    private ModdedWorldgenResources() {
    }

    static boolean supports(ResourceLocation featureType) {
        return ROCK_CRYSTAL.equals(featureType) || RESOURCE_NODE.equals(featureType)
                || URANIUM_PATCH.equals(featureType) || SALT_DISK.equals(featureType);
    }

    static Set<ResourceLocation> blockIds(ResourceLocation featureType, JsonElement config) {
        if (config == null || !config.isJsonObject()) return Set.of();
        JsonObject object = config.getAsJsonObject();
        Set<ResourceLocation> blocks = new LinkedHashSet<>();
        if (!object.has("size") || positive(object, "size")) {
            addOreTargets(object.get("targets"), blocks);
        }
        if (ROCK_CRYSTAL.equals(featureType)) {
            blocks.add(ROCK_CRYSTAL);
        } else if (RESOURCE_NODE.equals(featureType) && positive(object, "nodeSize")) {
            if (positive(object, "nodeOreChance")) addArray(object.get("nodeOres"), blocks);
            if (positive(object, "boulderRadius")) addArray(object.get("boulderOres"), blocks);
        } else if (URANIUM_PATCH.equals(featureType) && positive(object, "number")) {
            addId(object.get("blockId"), blocks);
            addId(object.get("crystalId"), blocks);
        } else if (SALT_DISK.equals(featureType)) {
            addDiskProvider(object.get("state_provider"), blocks);
        }
        return Set.copyOf(blocks);
    }

    static boolean isNaturalBaseBlock(ResourceLocation blockId) {
        return NATURAL_BASE_BLOCKS.contains(blockId);
    }

    private static void addOreTargets(JsonElement value, Set<ResourceLocation> blocks) {
        if (value == null || !value.isJsonArray()) return;
        for (JsonElement entry : value.getAsJsonArray()) {
            if (!entry.isJsonObject()) continue;
            JsonObject target = entry.getAsJsonObject();
            JsonElement predicate = target.get("target");
            if (predicate == null || !predicate.isJsonObject()) continue;
            ResourceLocation predicateType = id(predicate.getAsJsonObject().get("predicate_type"));
            if (predicateType == null || !ORE_TARGET_PREDICATES.contains(predicateType)) continue;
            addState(target.get("state"), blocks);
        }
    }

    private static void addDiskProvider(JsonElement value, Set<ResourceLocation> blocks) {
        if (value == null || !value.isJsonObject()) return;
        JsonObject provider = value.getAsJsonObject();
        addSimpleProvider(provider.get("fallback"), blocks);
        JsonElement rules = provider.get("rules");
        if (rules != null && rules.isJsonArray()) {
            for (JsonElement rule : rules.getAsJsonArray()) {
                if (rule.isJsonObject()) addSimpleProvider(rule.getAsJsonObject().get("then"), blocks);
            }
        }
    }

    private static void addSimpleProvider(JsonElement value, Set<ResourceLocation> blocks) {
        if (value == null || !value.isJsonObject()) return;
        JsonObject provider = value.getAsJsonObject();
        if (ResourceLocation.withDefaultNamespace("simple_state_provider").equals(id(provider.get("type")))) {
            addState(provider.get("state"), blocks);
        }
    }

    private static void addState(JsonElement state, Set<ResourceLocation> blocks) {
        if (state != null && state.isJsonObject()) addId(state.getAsJsonObject().get("Name"), blocks);
    }

    static boolean isResourceNode(ResourceLocation blockId) {
        return blockId != null && blockId.getNamespace().equals("oritech")
                && blockId.getPath().startsWith("resource_node_");
    }

    private static boolean positive(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                && value.getAsDouble() > 0.0D;
    }

    private static void addArray(JsonElement value, Set<ResourceLocation> blocks) {
        if (value != null && value.isJsonArray()) value.getAsJsonArray().forEach(entry -> addId(entry, blocks));
    }

    private static void addId(JsonElement value, Set<ResourceLocation> blocks) {
        ResourceLocation blockId = id(value);
        if (blockId != null) blocks.add(blockId);
    }

    private static ResourceLocation id(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return null;
        return ResourceLocation.tryParse(value.getAsString());
    }
}
