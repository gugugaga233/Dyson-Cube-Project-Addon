package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import sonar.fluxnetworks.api.energy.BigNumber;

/** Big-number item inventory that keeps item components from loot drops. */
public final class BiologicalLootInventory {
    private static final int MINIMUM_SLOTS = 9;
    private final List<Entry> entries = new ArrayList<>();

    public void add(ItemStack stack, BigNumber amount) {
        if (stack == null || stack.isEmpty() || amount == null || amount.signum() <= 0) return;
        for (Entry entry : entries) {
            if (ItemStack.isSameItemSameComponents(entry.stack, stack)) {
                entry.amount.add(amount.deepCopy());
                return;
            }
        }
        entries.add(new Entry(stack.copyWithCount(1), amount.deepCopy()));
    }

    public int getSlots() {
        return Math.max(MINIMUM_SLOTS, entries.size());
    }

    public ItemStack getStackInSlot(int slot) {
        Entry entry = entry(slot);
        if (entry == null) return ItemStack.EMPTY;
        long count = entry.amount.quoteChunk(Integer.MAX_VALUE);
        return count <= 0 ? ItemStack.EMPTY : entry.stack.copyWithCount((int) count);
    }

    public ItemStack extract(int slot, int requested, boolean simulate) {
        if (requested <= 0) return ItemStack.EMPTY;
        Entry entry = entry(slot);
        if (entry == null) return ItemStack.EMPTY;
        long count = entry.amount.quoteChunk(requested);
        if (count <= 0) return ItemStack.EMPTY;
        if (!simulate) {
            entry.amount.subtract(BigNumber.valueOf(count));
            if (entry.amount.signum() <= 0) entries.remove(entry);
        }
        return entry.stack.copyWithCount((int) count);
    }

    public int transferStack(int slot, Consumer<ItemStack> insertion) {
        Entry entry = entry(slot);
        if (entry == null || insertion == null) return 0;
        int reserved = (int) entry.amount.quoteChunk(entry.stack.getMaxStackSize());
        if (reserved <= 0) return 0;
        ItemStack remainder = entry.stack.copyWithCount(reserved);
        entry.amount.subtract(BigNumber.valueOf(reserved));
        try {
            insertion.accept(remainder);
        } finally {
            if (!remainder.isEmpty()) entry.amount.add(BigNumber.valueOf(remainder.getCount()));
            if (entry.amount.signum() <= 0) entries.remove(entry);
        }
        return reserved - remainder.getCount();
    }

    public int transferFirstInsertable(Consumer<ItemStack> insertion) {
        if (insertion == null) return 0;
        for (int slot = 0; slot < entries.size(); slot++) {
            int transferred = transferStack(slot, insertion);
            if (transferred > 0) return transferred;
        }
        return 0;
    }

    public BigNumber extractExact(int slot, BigNumber maximum, boolean simulate) {
        Entry entry = entry(slot);
        if (entry == null || maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        BigNumber amount = entry.amount.compareTo(maximum) <= 0
                ? entry.amount.deepCopy() : maximum.deepCopy();
        if (!simulate) {
            entry.amount.subtract(amount.deepCopy());
            if (entry.amount.signum() <= 0) entries.remove(entry);
        }
        return amount;
    }

    public BigNumber extractMatching(ItemStack prototype, BigNumber maximum, boolean simulate) {
        if (prototype == null || prototype.isEmpty() || maximum == null || maximum.signum() <= 0) {
            return new BigNumber(0);
        }
        for (int slot = 0; slot < entries.size(); slot++) {
            Entry entry = entries.get(slot);
            if (ItemStack.isSameItemSameComponents(entry.stack, prototype)) {
                return extractExact(slot, maximum, simulate);
            }
        }
        return new BigNumber(0);
    }

    public List<EntrySnapshot> entries() {
        return entries.stream().map(entry -> new EntrySnapshot(entry.stack.copy(), entry.amount.deepCopy())).toList();
    }

    public BigNumber total() {
        BigNumber total = new BigNumber(0);
        for (Entry entry : entries) total.add(entry.amount.deepCopy());
        return total;
    }

    public CompoundTag save(HolderLookup.Provider provider) {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        for (Entry entry : entries) {
            CompoundTag value = new CompoundTag();
            value.put("stack", entry.stack.save(provider));
            value.put("amount", entry.amount.toTag());
            list.add(value);
        }
        root.put("entries", list);
        return root;
    }

    public void load(HolderLookup.Provider provider, CompoundTag root) {
        entries.clear();
        if (root == null || !root.contains("entries", Tag.TAG_LIST)) return;
        ListTag list = root.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag value = list.getCompound(i);
            if (!value.contains("stack", Tag.TAG_COMPOUND)
                    || !value.contains("amount", Tag.TAG_COMPOUND)) continue;
            ItemStack stack = ItemStack.parseOptional(provider, value.getCompound("stack"));
            BigNumber amount;
            try {
                amount = BigNumber.fromTag(value.getCompound("amount"));
            } catch (RuntimeException exception) {
                continue;
            }
            if (!stack.isEmpty() && amount != null && amount.signum() > 0) add(stack, amount);
        }
    }

    private Entry entry(int slot) {
        return slot < 0 || slot >= entries.size() ? null : entries.get(slot);
    }

    private static final class Entry {
        private final ItemStack stack;
        private final BigNumber amount;

        private Entry(ItemStack stack, BigNumber amount) {
            this.stack = stack;
            this.amount = amount;
        }
    }

    public record EntrySnapshot(ItemStack stack, BigNumber amount) {
    }
}
