package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;

public record BiologicalTarget(
        ResourceLocation id,
        EntityType<?> entityType,
        SpawnEggItem spawnEgg,
        String descriptionId,
        ResourceLocation lootTable) {

    public String modId() {
        return id.getNamespace();
    }
}
