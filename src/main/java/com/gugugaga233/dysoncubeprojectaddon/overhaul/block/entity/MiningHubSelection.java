package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

final class MiningHubSelection {
    private MiningHubSelection() {
    }

    static <T> T firstAdjacent(BlockPos center, Predicate<BlockPos> loaded,
                               Function<BlockPos, T> lookup, Predicate<? super T> acceptable) {
        if (center == null || loaded == null || lookup == null || acceptable == null) return null;
        for (Direction direction : Direction.values()) {
            BlockPos adjacent = center.relative(direction);
            if (!loaded.test(adjacent)) continue;
            T candidate = lookup.apply(adjacent);
            if (candidate != null && acceptable.test(candidate)) return candidate;
        }
        return null;
    }

    static <T> T unique(Collection<? extends T> candidates, UUID ownerUuid,
                        Predicate<? super T> active, Function<? super T, UUID> owner) {
        Set<T> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        T match = null;
        for (T candidate : candidates) {
            if (candidate == null || !visited.add(candidate) || !active.test(candidate)) continue;
            UUID candidateOwner = owner.apply(candidate);
            if (candidateOwner == null || ownerUuid != null && !ownerUuid.equals(candidateOwner)) continue;
            if (match != null && match != candidate) return null;
            match = candidate;
        }
        return match;
    }

    /**
     * Selects one hub for a known owner while allowing a single legacy hub to
     * be claimed by that owner. Legacy block entities did not persist an owner
     * UUID, so treating them as inactive here makes an otherwise valid old
     * world impossible to recover.
     */
    static <T> T uniqueOrLegacyOwnerless(Collection<? extends T> candidates, UUID ownerUuid,
                                         Predicate<? super T> active,
                                         Function<? super T, UUID> owner) {
        Set<T> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        T match = null;
        for (T candidate : candidates) {
            if (candidate == null || !visited.add(candidate)) continue;
            UUID candidateOwner = owner.apply(candidate);
            if (ownerUuid != null && candidateOwner != null && !ownerUuid.equals(candidateOwner)) continue;
            if (!active.test(candidate) && !(candidateOwner == null && ownerUuid != null)) continue;
            if (match != null && match != candidate) return null;
            match = candidate;
        }
        return match;
    }
}
