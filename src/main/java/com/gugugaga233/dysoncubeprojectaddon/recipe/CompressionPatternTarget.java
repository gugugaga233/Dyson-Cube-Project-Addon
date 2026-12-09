package com.gugugaga233.dysoncubeprojectaddon.recipe;

import com.mojang.serialization.Codec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

public final class CompressionPatternTarget {
    public static final Codec<CompressionPatternTarget> CODEC = ItemStack.CODEC.xmap(
            CompressionPatternTarget::new, CompressionPatternTarget::toStack);
    public static final StreamCodec<RegistryFriendlyByteBuf, CompressionPatternTarget> STREAM_CODEC =
            ItemStack.STREAM_CODEC.map(CompressionPatternTarget::new, CompressionPatternTarget::toStack);
    private final ItemStack target;

    public CompressionPatternTarget(ItemStack target) {
        this.target = target.isEmpty() ? ItemStack.EMPTY : target.copyWithCount(1);
    }

    public static CompressionPatternTarget empty() {
        return new CompressionPatternTarget(ItemStack.EMPTY);
    }

    public ItemStack toStack() {
        return target.copy();
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof CompressionPatternTarget value
                && ItemStack.isSameItemSameComponents(target, value.target);
    }

    @Override
    public int hashCode() {
        return ItemStack.hashItemAndComponents(target);
    }
}
