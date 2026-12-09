package com.gugugaga233.dysoncubeprojectaddon;

import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.MappedRegistry;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;

/** Registers real NBT-round-trippable item fixtures inside the isolated test JVM. */
public final class TestItems {
    private TestItems() { }

    public static Item compressed(String name) {
        return register(name, () -> new CompressedItem(new Item.Properties(), "0.015625"));
    }

    public static <T extends Item> T register(String name, java.util.function.Supplier<T> factory) {
        ForgeRegistry<Item> registry = (ForgeRegistry<Item>) ForgeRegistries.ITEMS;
        registry.unfreeze();
        ((MappedRegistry<Item>) BuiltInRegistries.ITEM).unfreeze();
        try {
            T item = factory.get();
            var id = name.contains(":") ? new ResourceLocation(name) : new ResourceLocation("dcp_test", name);
            registry.register(id, item);
            return item;
        } finally {
            BuiltInRegistries.ITEM.freeze();
            registry.freeze();
        }
    }
}
