package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public record DysonPatternRecipeSelection(ResourceLocation recipeId, List<ItemStack> inputs) {
    private static final int MAX_PAYLOAD = 16_384;

    public static String encode(Level level, ResourceLocation recipeId, List<ItemStack> inputs) {
        if (level == null || recipeId == null || inputs == null || inputs.isEmpty() || inputs.size() > 9) {
            return null;
        }
        var operations = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var values = new JsonArray();
        for (ItemStack input : inputs) {
            if (input == null || !input.isEmpty() && input.getCount() != 1) return null;
            var encoded = ItemStack.OPTIONAL_CODEC.encodeStart(operations, input).result().orElse(null);
            if (encoded == null) return null;
            values.add(encoded);
        }
        var payload = new JsonObject();
        payload.addProperty("recipe", recipeId.toString());
        payload.add("inputs", values);
        String result = payload.toString();
        return result.length() <= MAX_PAYLOAD ? result : null;
    }

    public static DysonPatternRecipeSelection decode(Level level, String payload) {
        if (level == null || payload == null || payload.length() > MAX_PAYLOAD) return null;
        try {
            var object = JsonParser.parseString(payload).getAsJsonObject();
            var rawId = object.get("recipe").getAsString();
            var recipeId = rawId.isBlank() ? null : ResourceLocation.tryParse(rawId);
            var values = object.getAsJsonArray("inputs");
            if (recipeId == null || values == null || values.isEmpty() || values.size() > 9) return null;
            var operations = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            List<ItemStack> inputs = new ArrayList<>(values.size());
            for (var value : values) {
                var stack = ItemStack.OPTIONAL_CODEC.parse(operations, value).result().orElse(null);
                if (stack == null || !stack.isEmpty() && stack.getCount() != 1) return null;
                inputs.add(stack);
            }
            return new DysonPatternRecipeSelection(recipeId, List.copyOf(inputs));
        } catch (RuntimeException invalid) {
            return null;
        }
    }
}
