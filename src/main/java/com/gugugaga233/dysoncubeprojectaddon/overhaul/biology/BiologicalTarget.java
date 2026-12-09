package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.storage.loot.LootTable;

/** Immutable runtime entry for one living entity that can be captured. */
public record BiologicalTarget(
        ResourceLocation id,
        EntityType<?> entityType,
        SpawnEggItem spawnEgg,
        String descriptionId,
        ResourceKey<LootTable> lootTable) {

    public String modId() {
        return id.getNamespace();
    }
}
