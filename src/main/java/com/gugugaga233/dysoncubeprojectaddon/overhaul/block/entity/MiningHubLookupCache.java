package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

final class MiningHubLookupCache<T> {
    private static final long CACHE_TICKS = 5;

    private UUID owner;
    private T value;
    private long validThrough = Long.MIN_VALUE;

    T get(long gameTime, UUID ownerUuid, Function<UUID, T> lookup) {
        if (gameTime > validThrough || !Objects.equals(owner, ownerUuid)) {
            owner = ownerUuid;
            value = lookup.apply(ownerUuid);
            validThrough = gameTime + CACHE_TICKS - 1;
        }
        return value;
    }

    void invalidate() {
        owner = null;
        value = null;
        validThrough = Long.MIN_VALUE;
    }
}
