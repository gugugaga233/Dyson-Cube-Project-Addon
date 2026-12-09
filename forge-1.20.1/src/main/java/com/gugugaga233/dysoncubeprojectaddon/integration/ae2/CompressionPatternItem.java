package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.crafting.pattern.EncodedPatternItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Uses AE2 15's encoded-pattern behavior, including tooltips and clearing. */
public final class CompressionPatternItem extends EncodedPatternItem {
    public CompressionPatternItem(Properties properties) {
        super(properties);
    }

    @Override
    @Nullable
    public IPatternDetails decode(ItemStack stack, Level level, boolean autoRecovery) {
        AEItemKey key = AEItemKey.of(stack);
        return key == null ? null : decode(key, level);
    }

    @Override
    @Nullable
    public IPatternDetails decode(AEItemKey key, Level level) {
        return CompressionPatternDetails.decode(key, level);
    }
}
