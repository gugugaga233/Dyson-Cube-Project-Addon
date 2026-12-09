package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

final class OreProcessingCellSlot {
    private ItemStack stack = ItemStack.EMPTY;

    ItemStack stack() {
        return stack;
    }

    boolean insertFrom(Container inventory, int slot, Predicate<ItemStack> validator) {
        if (!stack.isEmpty() || slot < 0 || slot >= Math.min(36, inventory.getContainerSize())
                || !validator.test(inventory.getItem(slot))) return false;
        ItemStack removed = inventory.removeItem(slot, 1);
        if (removed.isEmpty()) return false;
        stack = removed;
        inventory.setChanged();
        return true;
    }

    ItemStack remove() {
        ItemStack removed = stack;
        stack = ItemStack.EMPTY;
        return removed;
    }

    void save(CompoundTag tag, HolderLookup.Provider provider) {
        if (!stack.isEmpty()) tag.put("processingCell", stack.save(provider));
        else tag.remove("processingCell");
    }

    void load(CompoundTag tag, HolderLookup.Provider provider) {
        stack = tag.contains("processingCell", Tag.TAG_COMPOUND)
                ? ItemStack.parseOptional(provider, tag.getCompound("processingCell")) : ItemStack.EMPTY;
    }
}
