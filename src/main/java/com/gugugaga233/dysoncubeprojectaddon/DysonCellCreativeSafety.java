package com.gugugaga233.dysoncubeprojectaddon;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public final class DysonCellCreativeSafety {
    private DysonCellCreativeSafety() {
    }

    public static boolean blocksUpdate(ItemStack current, ItemStack incoming) {
        return blocksUpdate(current, incoming, DCPAttachments.DYSON_AE_CELL_CONTENTS.get());
    }

    static boolean blocksUpdate(ItemStack current, ItemStack incoming,
                                DataComponentType<CompoundTag> contentsType) {
        CompoundTag received = incoming.get(contentsType);
        if (received != null && received.getBoolean("networkSummary")) return true;
        CompoundTag existing = current.get(contentsType);
        return existing != null && DCPAttachments.requiresCellNetworkSummary(existing);
    }
}
