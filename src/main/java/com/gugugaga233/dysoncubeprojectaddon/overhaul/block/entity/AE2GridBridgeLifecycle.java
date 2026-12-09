package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class AE2GridBridgeLifecycle {
    private static Consumer<BlockEntity> initializer = ignored -> { };

    private AE2GridBridgeLifecycle() {
    }

    public static void registerInitializer(Consumer<BlockEntity> initializer) {
        AE2GridBridgeLifecycle.initializer = Objects.requireNonNull(initializer);
    }

    public static void initialize(BlockEntity owner) {
        if (owner != null && !owner.isRemoved() && owner.getLevel() != null
                && !owner.getLevel().isClientSide) {
            initializer.accept(owner);
        }
    }
}
