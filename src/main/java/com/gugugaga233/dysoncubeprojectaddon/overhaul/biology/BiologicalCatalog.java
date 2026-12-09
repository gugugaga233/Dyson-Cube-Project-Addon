package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

/**
 * Runtime entity catalog. It is rebuilt only after a registry/tag reload so the
 * block entities never iterate the full entity registry during their tick.
 */
public final class BiologicalCatalog {
    private static volatile List<BiologicalTarget> cachedTargets = List.of();

    private BiologicalCatalog() {
    }

    public static List<BiologicalTarget> targets() {
        List<BiologicalTarget> snapshot = cachedTargets;
        if (!snapshot.isEmpty()) return snapshot;
        synchronized (BiologicalCatalog.class) {
            if (cachedTargets.isEmpty()) cachedTargets = scan();
            return cachedTargets;
        }
    }

    public static Optional<BiologicalTarget> find(ResourceLocation id) {
        if (id == null) return Optional.empty();
        return targets().stream().filter(target -> target.id().equals(id)).findFirst();
    }

    public static Optional<BiologicalTarget> findByEgg(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof SpawnEggItem egg)) {
            return Optional.empty();
        }
        EntityType<?> type = egg.getType(stack);
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return find(id);
    }

    public static void invalidate() {
        cachedTargets = List.of();
    }

    private static List<BiologicalTarget> scan() {
        List<BiologicalTarget> result = new ArrayList<>();
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            EntityType<?> type = entry.getValue();
            if (type.getCategory() == MobCategory.MISC) continue;
            SpawnEggItem egg = SpawnEggItem.byId(type);
            if (egg == null) continue;
            result.add(new BiologicalTarget(BuiltInRegistries.ENTITY_TYPE.getKey(type), type, egg,
                    type.getDescriptionId(), type.getDefaultLootTable()));
        }
        result.sort(Comparator.comparing(BiologicalTarget::id));
        return List.copyOf(result);
    }
}
