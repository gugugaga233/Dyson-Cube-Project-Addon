package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.slf4j.Logger;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class AbsoluteMiningInventory implements OreProcessingInputInventory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MINIMUM_ITEM_SLOTS = 9;
    private static final int MINIMUM_FLUID_TANKS = 256;

    private final Map<ResourceLocation, BigNumber> items = new LinkedHashMap<>();
    private final Map<ResourceLocation, BigNumber> fluids = new LinkedHashMap<>();
    private UUID processingIdentity = UUID.randomUUID();
    private Tag unreadableProcessingIdentity;
    private OreProcessingInputTransactions processingTransactions = new OreProcessingInputTransactions();
    private Tag unreadableProcessingTransactions;
    private List<ResourceLocation> itemSlotIds = List.of();
    private List<ResourceLocation> fluidSlotIds = List.of();
    private Map<ResourceLocation, Integer> itemSlotIndexes = Map.of();
    private Map<ResourceLocation, Integer> fluidSlotIndexes = Map.of();
    private boolean itemSlotIndexDirty = true;
    private boolean fluidSlotIndexDirty = true;

    public void addItem(ItemStack stack, BigNumber amount) {
        if (stack == null || stack.isEmpty()) return;
        add(items, BuiltInRegistries.ITEM.getKey(stack.getItem()), amount, true);
    }

    public void addItem(ItemStack stack, AbsoluteInteger amount) {
        addItem(stack, FluxMath8.toBigNumber(amount));
    }

    public void addFluid(FluidStack stack, BigNumber amount) {
        if (stack == null || stack.isEmpty()) return;
        add(fluids, BuiltInRegistries.FLUID.getKey(stack.getFluid()), amount, false);
    }

    public void addFluid(FluidStack stack, AbsoluteInteger amount) {
        addFluid(stack, FluxMath8.toBigNumber(amount));
    }

    private void add(Map<ResourceLocation, BigNumber> entries,
                     ResourceLocation id, BigNumber amount, boolean itemEntries) {
        if (id == null || amount == null || amount.signum() <= 0) return;
        if (!entries.containsKey(id)) invalidateSlotIndex(itemEntries);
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
        ResourceLocation id = itemIdAt(slot);
        BigNumber amount = id == null ? null : items.get(id);
        if (amount == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == null) return ItemStack.EMPTY;
        int count = (int) quoteChunk(amount, Integer.MAX_VALUE);
        return count <= 0 ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    public ItemStack extractItem(int slot, int requested, boolean simulate) {
        ResourceLocation id = itemIdAt(slot);
        if (id == null || requested <= 0) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == null) return ItemStack.EMPTY;
        int extracted = (int) extractFinite(items, id, requested, simulate, true);
        if (extracted <= 0) return ItemStack.EMPTY;
        return new ItemStack(item, extracted);
    }

    public FluidStack getFluidInTank(int tank) {
        ResourceLocation id = fluidIdAt(tank);
        BigNumber amountValue = id == null ? null : fluids.get(id);
        if (amountValue == null) return FluidStack.EMPTY;
        Fluid fluid = BuiltInRegistries.FLUID.get(id);
        if (fluid == null || fluid == Fluids.EMPTY) return FluidStack.EMPTY;
        int amount = (int) quoteChunk(amountValue, Integer.MAX_VALUE);
        return amount <= 0 ? FluidStack.EMPTY : new FluidStack(fluid, amount);
    }

    public FluidStack drainFluid(int tank, int requested, boolean simulate) {
        ResourceLocation id = fluidIdAt(tank);
        if (id == null || requested <= 0) return FluidStack.EMPTY;
        Fluid fluid = BuiltInRegistries.FLUID.get(id);
        if (fluid == null || fluid == Fluids.EMPTY) return FluidStack.EMPTY;
        int drained = (int) extractFinite(fluids, id, requested, simulate, false);
        if (drained <= 0) return FluidStack.EMPTY;
        return new FluidStack(fluid, drained);
    }

    public FluidStack drainFluid(FluidStack requested, boolean simulate) {
        if (requested == null || requested.isEmpty()) return FluidStack.EMPTY;
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(requested.getFluid());
        int tank = fluidSlotIndex(id);
        return tank < 0 ? FluidStack.EMPTY : drainFluid(tank, requested.getAmount(), simulate);
    }

    public BigNumber getItemAmount(int slot) {
        ResourceLocation id = itemIdAt(slot);
        BigNumber amount = id == null ? null : items.get(id);
        return amount == null ? new BigNumber(0) : amount.deepCopy();
    }

    public BigNumber getFluidAmount(int tank) {
        ResourceLocation id = fluidIdAt(tank);
        BigNumber amount = id == null ? null : fluids.get(id);
        return amount == null ? new BigNumber(0) : amount.deepCopy();
    }

    public BigNumber getItemAmount(ResourceLocation id) {
        return amountFor(items, id);
    }

    public void restoreItemAmount(ResourceLocation id, BigNumber amount) {
        if (id == null) return;
        if (amount == null || amount.signum() <= 0) {
            if (items.remove(id) != null) invalidateSlotIndex(true);
        } else {
            if (!items.containsKey(id)) invalidateSlotIndex(true);
            items.put(id, amount.deepCopy());
        }
    }

    public BigNumber getFluidAmount(ResourceLocation id) {
        return amountFor(fluids, id);
    }

    public long quoteItem(ResourceLocation id, long maximum) {
        return quote(items, id, maximum);
    }

    public long quoteFluid(ResourceLocation id, long maximum) {
        return quote(fluids, id, maximum);
    }

    public long extractItem(ResourceLocation id, long maximum, boolean simulate) {
        return extractFinite(items, id, maximum, simulate, true);
    }

    public long extractFluid(ResourceLocation id, long maximum, boolean simulate) {
        return extractFinite(fluids, id, maximum, simulate, false);
    }

    public BigNumber extractItemExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return extractExact(items, id, maximum, simulate, true, false);
    }

    public BigNumber extractFluidExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return extractExact(fluids, id, maximum, simulate, false, false);
    }

    public List<ExactEntry> itemEntries() {
        return exactEntries(items);
    }

    @Override
    public boolean restoreItems(Map<ResourceLocation, BigNumber> amounts) {
        amounts.forEach(this::restoreItemAmount);
        return true;
    }

    @Override
    public synchronized UUID processingInputIdentity() {
        return unreadableProcessingIdentity == null && unreadableProcessingTransactions == null
                ? processingIdentity : null;
    }

    @Override
    public synchronized OreProcessingInputTransactions.Receipt processingInputReceipt(UUID transactionId) {
        return processingInputIdentity() != null ? processingTransactions.get(transactionId) : null;
    }

    @Override
    public synchronized boolean retainProcessingInput(UUID transactionId, boolean protect) {
        return processingInputIdentity() != null && (protect
                ? processingTransactions.protect(transactionId) : processingTransactions.release(transactionId));
    }

    @Override
    public synchronized boolean applyProcessingInput(UUID transactionId, ResourceLocation input, BigNumber amount,
                                                      OreProcessingInputTransactions.Action action) {
        if (processingInputIdentity() == null
                || !processingTransactions.apply(items, transactionId, input, amount, action)) return false;
        invalidateSlotIndex(true);
        return true;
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
        if (unreadableProcessingIdentity == null) tag.putUUID("processingInputIdentity", processingIdentity);
        else tag.put("processingInputIdentity", unreadableProcessingIdentity.copy());
        tag.put("processingInputTransactions", unreadableProcessingTransactions == null
                ? processingTransactions.save() : unreadableProcessingTransactions.copy());
        return tag;
    }

    public void load(CompoundTag tag) {
        readProcessingIdentity(tag);
        readProcessingTransactions(tag);
        items.clear();
        fluids.clear();
        invalidateSlotIndex(true);
        invalidateSlotIndex(false);
        loadEntries(tag.getList("items", Tag.TAG_COMPOUND), items);
        loadEntries(tag.getList("fluids", Tag.TAG_COMPOUND), fluids);
    }

    public void migrateLegacyItems(net.neoforged.neoforge.items.IItemHandler legacy) {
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
        load(tag);
    }

    private void readProcessingIdentity(CompoundTag tag) {
        Tag encoded = tag.get("processingInputIdentity");
        unreadableProcessingIdentity = null;
        if (encoded == null) {
            processingIdentity = UUID.randomUUID();
        } else if (tag.hasUUID("processingInputIdentity")) {
            processingIdentity = tag.getUUID("processingInputIdentity");
        } else {
            processingIdentity = null;
            unreadableProcessingIdentity = encoded.copy();
            LOGGER.error("Preserved unreadable ore processing input identity; input transactions are disabled");
        }
    }

    private void readProcessingTransactions(CompoundTag tag) {
        Tag encoded = tag.get("processingInputTransactions");
        processingTransactions = new OreProcessingInputTransactions();
        unreadableProcessingTransactions = null;
        if (encoded == null) return;
        try {
            if (!(encoded instanceof CompoundTag journal)) {
                throw new IllegalStateException("Invalid ore processing input transaction data");
            }
            processingTransactions = OreProcessingInputTransactions.load(journal);
        } catch (RuntimeException exception) {
            unreadableProcessingTransactions = encoded.copy();
            LOGGER.error("Preserved unreadable ore processing receipts; new input transactions are disabled", exception);
        }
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

    private static long quote(Map<ResourceLocation, BigNumber> entries,
                              ResourceLocation id, long maximum) {
        BigNumber amount = id == null ? null : entries.get(id);
        return quoteChunk(amount, maximum);
    }

    private long extractFinite(Map<ResourceLocation, BigNumber> entries,
                               ResourceLocation id, long maximum, boolean simulate,
                               boolean itemEntries) {
        if (maximum <= 0) return 0;
        BigNumber extracted = extractExact(
                entries, id, BigNumber.valueOf(maximum), simulate, itemEntries, true);
        return extracted.getExactEnergyLong().orElse(0L);
    }

    private BigNumber extractExact(Map<ResourceLocation, BigNumber> entries,
                                   ResourceLocation id, BigNumber maximum,
                                   boolean simulate, boolean itemEntries, boolean requireFiniteProgress) {
        BigNumber stored = id == null ? null : entries.get(id);
        if (stored == null || maximum == null || maximum.signum() <= 0) {
            return new BigNumber(0);
        }
        BigNumber extracted = stored.compareTo(maximum) <= 0
                ? stored.deepCopy() : maximum.deepCopy();
        if (extracted.signum() <= 0) return new BigNumber(0);
        BigNumber remaining = stored.deepCopy().subtract(extracted.deepCopy());
        if (remaining.signum() < 0 || remaining.compareTo(stored) > 0) return new BigNumber(0);
        if (requireFiniteProgress) {
            if (remaining.compareTo(stored) == 0) return new BigNumber(0);
            BigNumber actual = stored.deepCopy().subtract(remaining.deepCopy());
            if (actual.compareTo(extracted) != 0) return new BigNumber(0);
        }
        if (!simulate) {
            if (remaining.signum() <= 0) {
                entries.remove(id);
                invalidateSlotIndex(itemEntries);
            } else {
                entries.put(id, remaining);
            }
        }
        return extracted;
    }

    private static long quoteChunk(BigNumber value, long maximum) {
        if (value == null || value.signum() <= 0 || maximum <= 0) return 0;
        BigNumber limit = BigNumber.valueOf(maximum);
        long quoted = value.compareTo(limit) >= 0 ? maximum : Math.max(0L, value.getEnergyStoredLong());
        return quoted > 0 && BigNumber.isWithinPrecision(value, BigNumber.valueOf(quoted)) ? quoted : 0;
    }

    private static List<ExactEntry> exactEntries(Map<ResourceLocation, BigNumber> entries) {
        List<ExactEntry> result = new ArrayList<>(entries.size());
        entries.forEach((id, amount) -> result.add(new ExactEntry(id, amount.deepCopy())));
        return result;
    }

    private static String display(BigNumber amount) {
        return amount == null ? "0" : amount.toScientificString().replaceFirst(" FE$", "");
    }

    private ResourceLocation itemIdAt(int slot) {
        rebuildSlotIndexIfNeeded(true);
        return slot < 0 || slot >= itemSlotIds.size() ? null : itemSlotIds.get(slot);
    }

    private ResourceLocation fluidIdAt(int slot) {
        rebuildSlotIndexIfNeeded(false);
        return slot < 0 || slot >= fluidSlotIds.size() ? null : fluidSlotIds.get(slot);
    }

    private int fluidSlotIndex(ResourceLocation id) {
        rebuildSlotIndexIfNeeded(false);
        return id == null ? -1 : fluidSlotIndexes.getOrDefault(id, -1);
    }

    private void invalidateSlotIndex(boolean itemEntries) {
        if (itemEntries) itemSlotIndexDirty = true;
        else fluidSlotIndexDirty = true;
    }

    private void rebuildSlotIndexIfNeeded(boolean itemEntries) {
        if (itemEntries ? !itemSlotIndexDirty : !fluidSlotIndexDirty) return;
        Map<ResourceLocation, BigNumber> entries = itemEntries ? items : fluids;
        List<ResourceLocation> ids = new ArrayList<>(entries.keySet());
        Map<ResourceLocation, Integer> indexes = new HashMap<>(ids.size());
        for (int index = 0; index < ids.size(); index++) indexes.put(ids.get(index), index);
        if (itemEntries) {
            itemSlotIds = List.copyOf(ids);
            itemSlotIndexes = Map.copyOf(indexes);
            itemSlotIndexDirty = false;
        } else {
            fluidSlotIds = List.copyOf(ids);
            fluidSlotIndexes = Map.copyOf(indexes);
            fluidSlotIndexDirty = false;
        }
    }

    public record ItemSnapshot(ResourceLocation id, String amount) {
    }

    public record FluidSnapshot(ResourceLocation id, String amount) {
    }

    public record ExactEntry(ResourceLocation id, BigNumber amount) {
    }
}
