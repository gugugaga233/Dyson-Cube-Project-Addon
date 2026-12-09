package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.helpers.externalstorage.GenericStackItemStorage;
import appeng.helpers.patternprovider.PatternProviderLogic;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

public final class DysonPatternProviderItemHandler implements IItemHandler {
    private final IItemHandler patterns;
    private final IItemHandler returns;

    public DysonPatternProviderItemHandler(PatternProviderLogic logic) {
        patterns = logic.getPatternInv().toItemHandler();
        returns = new GenericStackItemStorage(logic.getReturnInv());
    }

    @Override
    public int getSlots() {
        return patterns.getSlots() + returns.getSlots();
    }

    private IItemHandler inventory(int slot) {
        if (slot < 0 || slot >= getSlots()) throw new IndexOutOfBoundsException(slot);
        return slot < patterns.getSlots() ? patterns : returns;
    }

    private int offset(int slot) {
        return slot < patterns.getSlots() ? slot : slot - patterns.getSlots();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return inventory(slot).getStackInSlot(offset(slot));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        return inventory(slot).insertItem(offset(slot), stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return inventory(slot).extractItem(offset(slot), amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return inventory(slot).getSlotLimit(offset(slot));
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return inventory(slot).isItemValid(offset(slot), stack);
    }
}
