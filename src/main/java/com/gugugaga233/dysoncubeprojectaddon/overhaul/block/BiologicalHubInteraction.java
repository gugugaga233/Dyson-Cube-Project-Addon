package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import java.util.function.BooleanSupplier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;

public final class BiologicalHubInteraction {
    private BiologicalHubInteraction() {
    }

    public static InteractionResult useWithoutItem(boolean clientSide, BooleanSupplier serverInteraction) {
        if (clientSide) return InteractionResult.SUCCESS;
        return serverInteraction.getAsBoolean() ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    public static ItemInteractionResult useItemOn(boolean clientSide, BooleanSupplier serverInteraction) {
        if (clientSide) return ItemInteractionResult.SUCCESS;
        return serverInteraction.getAsBoolean()
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.CONSUME_PARTIAL;
    }
}
