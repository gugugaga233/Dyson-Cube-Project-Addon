package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.slf4j.Logger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class AbsoluteMiningInventory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MINIMUM_ITEM_SLOTS = 9;
    private static final int MINIMUM_FLUID_TANKS = 256;

    private final Map<ResourceLocation, BigNumber> items = new LinkedHashMap<>();
    private final Map<ResourceLocation, BigNumber> fluids = new LinkedHashMap<>();

    public void addItem(ItemStack stack, BigNumber amount) {
        if (stack == null || stack.isEmpty()) return;
        add(items, BuiltInRegistries.ITEM.getKey(stack.getItem()), amount);
    }

    public void addItem(ItemStack stack, AbsoluteInteger amount) {
        addItem(stack, FluxMath8.toBigNumber(amount));
    }

    public void addFluid(FluidStack stack, BigNumber amount) {
        if (stack == null || stack.isEmpty()) return;
        add(fluids, BuiltInRegistries.FLUID.getKey(stack.getFluid()), amount);
    }

    public void addFluid(FluidStack stack, AbsoluteInteger amount) {
        addFluid(stack, FluxMath8.toBigNumber(amount));
    }

    private static void add(Map<ResourceLocation, BigNumber> entries,
                            ResourceLocation id, BigNumber amount) {
        if (id == null || amount == null || amount.signum() <= 0) return;
        entries.compute(id, (ignored, current) -> {
            BigNumber result = current == null ? new BigNumber(0) : current;
            result.add(amount.deepCopy());
            return result;
        });
    }

    public int getItemSlots() {
        return Math.max(MINIMUM_ITEM_SLOTS, items.size());
    }

    public int getFluidTanks() {
        return Math.max(MINIMUM_FLUID_TANKS, fluids.size());
    }

    public int getStoredFluidTypes() {
        return fluids.size();
    }

    public ItemStack getItemInSlot(int slot) {
        Map.Entry<ResourceLocation, BigNumber> entry = entryAt(items, slot);
        if (entry == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(entry.getKey());
        if (item == null) return ItemStack.EMPTY;
        int count = (int) quoteChunk(entry.getValue(), Integer.MAX_VALUE);
        return count <= 0 ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    public ItemStack extractItem(int slot, int requested, boolean simulate) {
        Map.Entry<ResourceLocation, BigNumber> entry = entryAt(items, slot);
        if (entry == null || requested <= 0) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(entry.getKey());
        if (item == null) return ItemStack.EMPTY;
        int extracted = (int) extractFinite(items, entry.getKey(), requested, simulate);
        if (extracted <= 0) return ItemStack.EMPTY;
        return new ItemStack(item, extracted);
    }

    public FluidStack getFluidInTank(int tank) {
        Map.Entry<ResourceLocation, BigNumber> entry = entryAt(fluids, tank);
        if (entry == null) return FluidStack.EMPTY;
        Fluid fluid = BuiltInRegistries.FLUID.get(entry.getKey());
        if (fluid == null || fluid == Fluids.EMPTY) return FluidStack.EMPTY;
        int amount = (int) quoteChunk(entry.getValue(), Integer.MAX_VALUE);
        return amount <= 0 ? FluidStack.EMPTY : new FluidStack(fluid, amount);
    }

    public FluidStack drainFluid(int tank, int requested, boolean simulate) {
        Map.Entry<ResourceLocation, BigNumber> entry = entryAt(fluids, tank);
        if (entry == null || requested <= 0) return FluidStack.EMPTY;
        Fluid fluid = BuiltInRegistries.FLUID.get(entry.getKey());
        if (fluid == null || fluid == Fluids.EMPTY) return FluidStack.EMPTY;
        int drained = (int) extractFinite(fluids, entry.getKey(), requested, simulate);
        if (drained <= 0) return FluidStack.EMPTY;
        return new FluidStack(fluid, drained);
    }

    public FluidStack drainFluid(FluidStack requested, boolean simulate) {
        if (requested == null || requested.isEmpty()) return FluidStack.EMPTY;
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(requested.getFluid());
        int tank = indexOf(fluids, id);
        return tank < 0 ? FluidStack.EMPTY : drainFluid(tank, requested.getAmount(), simulate);
    }

    public BigNumber getItemAmount(int slot) {
        Map.Entry<ResourceLocation, BigNumber> entry = entryAt(items, slot);
        return entry == null ? new BigNumber(0) : entry.getValue().deepCopy();
    }

    public BigNumber getFluidAmount(int tank) {
        Map.Entry<ResourceLocation, BigNumber> entry = entryAt(fluids, tank);
        return entry == null ? new BigNumber(0) : entry.getValue().deepCopy();
    }

    public BigNumber getItemAmount(ResourceLocation id) {
        return amountFor(items, id);
    }

    void replaceItemBalances(Map<ResourceLocation, BigNumber> balances) {
        balances.forEach((id, balance) -> {
            if (balance.signum() == 0) items.remove(id);
            else items.put(id, balance.deepCopy());
        });
    }

    public BigNumber getFluidAmount(ResourceLocation id) {
        return amountFor(fluids, id);
    }

    public long quoteItem(ResourceLocation id, long maximum) {
        return quoteFiniteTransfer(items.get(id), maximum);
    }

    public long quoteFluid(ResourceLocation id, long maximum) {
        return quoteFiniteTransfer(fluids.get(id), maximum);
    }

    public boolean exportItem(ResourceLocation id, ItemStack stack, IItemHandler target) {
        int available = (int) quoteItem(id, stack.getMaxStackSize());
        if (available <= 0 || quoteItem(id, 1) == 0) return false;
        ItemStack offer = stack.copyWithCount(available);
        int simulated = available - ItemHandlerHelper.insertItemStacked(target, offer, true).getCount();
        return exportFinite(id, true, Math.min(available, simulated), reserved ->
                reserved - ItemHandlerHelper.insertItemStacked(target, stack.copyWithCount(reserved), false).getCount());
    }

    public boolean exportFluid(ResourceLocation id, Fluid fluid, IFluidHandler target) {
        int available = (int) quoteFluid(id, Integer.MAX_VALUE);
        if (available <= 0 || quoteFluid(id, 1) == 0) return false;
        int simulated = target.fill(new FluidStack(fluid, available), IFluidHandler.FluidAction.SIMULATE);
        return exportFinite(id, false, Math.min(available, simulated), reserved ->
                target.fill(new FluidStack(fluid, reserved), IFluidHandler.FluidAction.EXECUTE));
    }

    private boolean exportFinite(ResourceLocation id, boolean item, int offered, IntUnaryOperator insert) {
        int reserved = (int) (item ? extractItem(id, offered, false) : extractFluid(id, offered, false));
        if (reserved <= 0) return false;
        try {
            int received = insert.applyAsInt(reserved);
            if (received < 0 || received > reserved) {
                throw new IllegalStateException("Invalid native export receipt: " + received);
            }
            if (received < reserved && !restoreMeasured(id, item, BigNumber.valueOf(reserved - received))) {
                throw new IllegalStateException("Native export remainder cannot be restored");
            }
            return received > 0;
        } catch (RuntimeException exception) {
            LOGGER.error("Native export of {} failed after reserving {}", id, reserved, exception);
            return true;
        }
    }

    public long extractItem(ResourceLocation id, long maximum, boolean simulate) {
        return extractFinite(items, id, maximum, simulate);
    }

    public long extractFluid(ResourceLocation id, long maximum, boolean simulate) {
        return extractFinite(fluids, id, maximum, simulate);
    }

    public BigNumber extractItemExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return extractExact(items, id, maximum, simulate);
    }

    public BigNumber extractFluidExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return extractExact(fluids, id, maximum, simulate);
    }

    public boolean extractMeasured(ResourceLocation id, boolean item, BigNumber requested) {
        Map<ResourceLocation, BigNumber> entries = item ? items : fluids;
        BigNumber stored = entries.get(id);
        if (stored == null || requested.signum() <= 0 || stored.compareTo(requested) < 0) return false;
        BigNumber remaining = measuredRemainder(stored, requested);
        if (remaining == null) return false;
        if (remaining.signum() == 0) entries.remove(id);
        else entries.put(id, remaining);
        return true;
    }

    public boolean restoreMeasured(ResourceLocation id, boolean item, BigNumber amount) {
        if (id == null || amount.signum() <= 0) return false;
        Map<ResourceLocation, BigNumber> entries = item ? items : fluids;
        BigNumber before = entries.get(id);
        if (before == null) {
            entries.put(id, amount.deepCopy());
            return true;
        }
        BigNumber after = before.deepCopy().add(amount.deepCopy());
        if (after.compareTo(before) <= 0
                || after.deepCopy().subtract(before.deepCopy()).compareTo(amount) != 0
                || after.deepCopy().subtract(amount.deepCopy()).compareTo(before) != 0) return false;
        entries.put(id, after);
        return true;
    }

    public List<ExactEntry> itemEntries() {
        return exactEntries(items);
    }

    public List<ExactEntry> fluidEntries() {
        return exactEntries(fluids);
    }

    public BigNumber getTotalItemAmount() {
        return total(items);
    }

    public BigNumber getTotalFluidAmount() {
        return total(fluids);
    }

    public List<ItemSnapshot> itemSnapshots() {
        List<ItemSnapshot> snapshots = new ArrayList<>(items.size());
        items.forEach((id, amount) -> snapshots.add(new ItemSnapshot(id, display(amount))));
        return snapshots;
    }

    public List<FluidSnapshot> fluidSnapshots() {
        List<FluidSnapshot> snapshots = new ArrayList<>(fluids.size());
        fluids.forEach((id, amount) -> snapshots.add(new FluidSnapshot(id, display(amount))));
        return snapshots;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("storageVersion", 2);
        tag.put("items", saveEntries(items));
        tag.put("fluids", saveEntries(fluids));
        return tag;
    }

    public void load(CompoundTag tag) {
        items.clear();
        fluids.clear();
        loadEntries(tag.getList("items", Tag.TAG_COMPOUND), items);
        loadEntries(tag.getList("fluids", Tag.TAG_COMPOUND), fluids);
    }

    public void migrateLegacyItems(net.minecraftforge.items.IItemHandler legacy) {
        for (int slot = 0; slot < legacy.getSlots(); slot++) {
            ItemStack stack = legacy.getStackInSlot(slot);
            if (!stack.isEmpty()) addItem(stack, BigNumber.valueOf(stack.getCount()));
        }
    }

    public void migrateLegacyFluid(FluidStack stack) {
        if (stack != null && !stack.isEmpty()) {
            addFluid(stack, BigNumber.valueOf(stack.getAmount()));
        }
    }

    public void loadLegacyBigNumber(CompoundTag tag) {
        items.clear();
        fluids.clear();
        loadEntries(tag.getList("items", Tag.TAG_COMPOUND), items);
        loadEntries(tag.getList("fluids", Tag.TAG_COMPOUND), fluids);
    }

    private static ListTag saveEntries(Map<ResourceLocation, BigNumber> entries) {
        ListTag list = new ListTag();
        entries.forEach((id, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.put("amount", amount.toTag());
            list.add(entry);
        });
        return list;
    }

    private static void loadEntries(ListTag list, Map<ResourceLocation, BigNumber> target) {
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            if (id == null || !entry.contains("amount", Tag.TAG_COMPOUND)) continue;
            CompoundTag amountTag = entry.getCompound("amount");
            BigNumber amount;
            try {
                amount = amountTag.contains("compactAbsoluteIntegerVersion")
                        ? FluxMath8.toBigNumber(FluxMath8.fromCompactTag(amountTag))
                        : BigNumber.fromTag(amountTag);
            } catch (RuntimeException exception) {
                LOGGER.error("Cannot load mining amount for {}", id, exception);
                continue;
            }
            if (amount.signum() > 0) target.put(id, amount);
        }
    }

    private static BigNumber total(Map<ResourceLocation, BigNumber> entries) {
        BigNumber total = new BigNumber(0);
        entries.values().forEach(value -> total.add(value.deepCopy()));
        return total;
    }

    private static BigNumber amountFor(Map<ResourceLocation, BigNumber> entries, ResourceLocation id) {
        BigNumber amount = id == null ? null : entries.get(id);
        return amount == null ? new BigNumber(0) : amount.deepCopy();
    }

    public static long quoteFiniteTransfer(BigNumber stored, long maximum) {
        FiniteDebit debit = finiteDebit(stored, maximum);
        return debit == null ? 0 : debit.amount();
    }

    private static long extractFinite(Map<ResourceLocation, BigNumber> entries,
                                      ResourceLocation id, long maximum, boolean simulate) {
        FiniteDebit debit = finiteDebit(entries.get(id), maximum);
        if (debit == null) return 0;
        if (!simulate) {
            if (debit.remaining().signum() == 0) entries.remove(id);
            else entries.put(id, debit.remaining());
        }
        return debit.amount();
    }

    private static FiniteDebit finiteDebit(BigNumber stored, long maximum) {
        long amount = quoteChunk(stored, maximum);
        if (amount <= 0) return null;
        BigNumber requested = BigNumber.valueOf(amount);
        BigNumber remaining = measuredRemainder(stored, requested);
        return remaining == null ? null : new FiniteDebit(amount, remaining);
    }

    private static BigNumber measuredRemainder(BigNumber stored, BigNumber requested) {
        if (!BigNumber.isWithinPrecision(stored, requested)) return null;
        BigNumber remaining = stored.deepCopy().subtract(requested.deepCopy());
        if (remaining.signum() < 0 || remaining.compareTo(stored) >= 0) return null;
        BigNumber actual = stored.deepCopy().subtract(remaining.deepCopy());
        return actual.compareTo(requested) == 0 ? remaining : null;
    }

    private record FiniteDebit(long amount, BigNumber remaining) {
    }

    private static BigNumber extractExact(Map<ResourceLocation, BigNumber> entries,
                                          ResourceLocation id, BigNumber maximum,
                                          boolean simulate) {
        BigNumber stored = id == null ? null : entries.get(id);
        if (stored == null || maximum == null || maximum.signum() <= 0) {
            return new BigNumber(0);
        }
        BigNumber extracted = stored.compareTo(maximum) <= 0
                ? stored.deepCopy() : maximum.deepCopy();
        if (!simulate && extracted.signum() > 0) {
            stored.subtract(extracted.deepCopy());
            removeEmpty(entries);
        }
        return extracted;
    }

    private static long quoteChunk(BigNumber value, long maximum) {
        if (value == null || value.signum() <= 0 || maximum <= 0) return 0;
        BigNumber limit = BigNumber.valueOf(maximum);
        if (value.compareTo(limit) >= 0) return maximum;
        return Math.max(0L, value.getEnergyStoredLong());
    }

    private static List<ExactEntry> exactEntries(Map<ResourceLocation, BigNumber> entries) {
        List<ExactEntry> result = new ArrayList<>(entries.size());
        entries.forEach((id, amount) -> result.add(new ExactEntry(id, amount.deepCopy())));
        return result;
    }

    private static String display(BigNumber amount) {
        return amount == null ? "0" : amount.toScientificString().replaceFirst(" FE$", "");
    }

    private static <T> Map.Entry<ResourceLocation, T> entryAt(Map<ResourceLocation, T> entries, int index) {
        if (index < 0 || index >= entries.size()) return null;
        Iterator<Map.Entry<ResourceLocation, T>> iterator = entries.entrySet().iterator();
        for (int current = 0; current < index; current++) iterator.next();
        return iterator.next();
    }

    private static <T> int indexOf(Map<ResourceLocation, T> entries, ResourceLocation id) {
        int index = 0;
        for (ResourceLocation candidate : entries.keySet()) {
            if (candidate.equals(id)) return index;
            index++;
        }
        return -1;
    }

    private static void removeEmpty(Map<ResourceLocation, BigNumber> entries) {
        entries.values().removeIf(value -> value == null || value.signum() <= 0);
    }

    public record ItemSnapshot(ResourceLocation id, String amount) {
    }

    public record FluidSnapshot(ResourceLocation id, String amount) {
    }

    public record ExactEntry(ResourceLocation id, BigNumber amount) {
    }
}
