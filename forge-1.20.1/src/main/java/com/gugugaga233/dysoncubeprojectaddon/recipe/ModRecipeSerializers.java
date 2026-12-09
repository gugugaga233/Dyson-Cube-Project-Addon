package com.gugugaga233.dysoncubeprojectaddon.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModRecipeSerializers {
    public static final DeferredRegister<RecipeSerializer<?>> DR =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, "dysoncubeproject");

    public static final RegistryObject<RecipeSerializer<CompressionRecipe>> COMPRESSION_RECIPE =
            DR.register("compression", CompressionRecipeSerializer::new);

    private ModRecipeSerializers() {
    }

    public static final class CompressionRecipeSerializer implements RecipeSerializer<CompressionRecipe> {
        private final java.util.function.Function<ResourceLocation, Item> items;

        public CompressionRecipeSerializer() { this(BuiltInRegistries.ITEM::get); }

        public CompressionRecipeSerializer(java.util.function.Function<ResourceLocation, Item> items) {
            this.items = items;
        }
        @Override
        public CompressionRecipe fromJson(ResourceLocation id, JsonObject json) {
            String categoryName = GsonHelper.getAsString(json, "category", "misc")
                    .toUpperCase(Locale.ROOT);
            CraftingBookCategory category;
            try {
                category = CraftingBookCategory.valueOf(categoryName);
            } catch (IllegalArgumentException exception) {
                throw new JsonParseException("Unknown crafting category: " + categoryName);
            }

            Item item = itemFromJson(json, "item");
            Item baseItem = json.has("base_item") ? itemFromJson(json, "base_item") : null;
            boolean baseOnly = GsonHelper.getAsBoolean(json, "base_only", false);
            return new CompressionRecipe(id, category, item, Optional.ofNullable(baseItem), baseOnly);
        }

        @Override
        public CompressionRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            CraftingBookCategory category = CraftingBookCategory.valueOf(buffer.readUtf().toUpperCase(Locale.ROOT));
            Item item = BuiltInRegistries.ITEM.get(buffer.readResourceLocation());
            Item baseItem = buffer.readBoolean()
                    ? BuiltInRegistries.ITEM.get(buffer.readResourceLocation())
                    : null;
            return new CompressionRecipe(id, category, item, Optional.ofNullable(baseItem), buffer.readBoolean());
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, CompressionRecipe recipe) {
            buffer.writeUtf(recipe.category().getSerializedName());
            buffer.writeResourceLocation(BuiltInRegistries.ITEM.getKey(recipe.item()));
            buffer.writeBoolean(recipe.baseItem() != null);
            if (recipe.baseItem() != null) {
                buffer.writeResourceLocation(BuiltInRegistries.ITEM.getKey(recipe.baseItem()));
            }
            buffer.writeBoolean(recipe.baseOnly());
        }

        private Item itemFromJson(JsonObject json, String key) {
            ResourceLocation itemId = new ResourceLocation(GsonHelper.getAsString(json, key));
            Item item = items.apply(itemId);
            if (item == null) throw new JsonParseException("Unknown item: " + itemId);
            return item;
        }
    }
}
