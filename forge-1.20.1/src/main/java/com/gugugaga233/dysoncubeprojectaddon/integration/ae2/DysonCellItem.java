package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.items.AEBaseItem;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

abstract class DysonCellItem extends AEBaseItem {
    DysonCellItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public CompoundTag getShareTag(ItemStack stack) {
        return DCPAttachments.cellShareTag(super.getShareTag(stack));
    }
}
