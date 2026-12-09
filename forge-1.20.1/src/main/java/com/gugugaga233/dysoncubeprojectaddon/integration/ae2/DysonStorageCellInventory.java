package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

public final class DysonStorageCellInventory implements StorageCell, DysonCellStorage {
    public static final int MAX_TYPES = Integer.MAX_VALUE;
    private static final double IDLE_DRAIN = 32.0;
    private static final int MAX_BATCH_RECEIPTS = 1024;

    private final ItemStack stack;
    private final ISaveProvider saveProvider;
    private final Kind kind;
    private final Map<ResourceLocation, DysonStorageAmount> entries = new LinkedHashMap<>();
    private final ListTag unreadableEntries = new ListTag();
    private final Set<ResourceLocation> unreadableIds = new LinkedHashSet<>();
    /**
     * Mutations are committed as deltas so a stale AE2 cell view cannot replace newer contents.
     */
    private final List<PendingDelta> pendingDeltas = new ArrayList<>();
    private int batchDepth;
    private boolean batchChanged;
    private long loadedRevision;
    private CompoundTag loadedContents;
    private boolean hasLoadedEntries;
    private boolean quarantined;
    private int unidentifiedEntries;
    private boolean networkSummary;
    private int summarizedTypeCount;
    private String summarizedTotal = "0";

    public DysonStorageCellInventory(ItemStack stack, ISaveProvider saveProvider) {
        this(stack, saveProvider, Kind.ITEM);
    }

    public DysonStorageCellInventory(ItemStack stack, ISaveProvider saveProvider, Kind kind) {
        this.stack = stack;
        this.saveProvider = saveProvider;
        this.kind = kind;
        refreshIfStale();
    }

    @Override
    public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        ResourceLocation id = keyId(what);
        if (id == null) return 0;
        return insertAmount(id, DysonStorageAmount.finite(amount), mode == Actionable.SIMULATE,
                source.context(DysonTransferActionSource.class).isPresent()).quote(amount);
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        ResourceLocation id = keyId(what);
        if (id == null) return 0;
        return extractAmount(id, DysonStorageAmount.finite(amount), mode == Actionable.SIMULATE,
                source.context(DysonTransferActionSource.class).isPresent()).quote(amount);
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        refreshIfStale();
        entries.forEach((id, amount) -> {
            if (unreadableIds.contains(id)) return;
            long visible = amount.quote(MiningPortMEStorage.OPERATIONAL_WINDOW);
            if (visible <= 0) return;
            if (kind == Kind.ITEM) {
                AEItemKey key = BatchItemIdentity.resolve(id);
                if (key != null) out.add(key, visible);
            } else {
                Fluid fluid = BuiltInRegistries.FLUID.get(id);
                AEFluidKey key = fluid == null || fluid == Fluids.EMPTY ? null : AEFluidKey.of(fluid);
                if (key != null) out.add(key, visible);
            }
        });
    }

    public Kind kind() {
        return kind;
    }

    UUID batchIdentity(boolean create) {
        refreshIfStale();
        if (networkSummary || quarantined || kind != Kind.ITEM || batchDepth != 0) return null;
        if (loadedContents.hasUUID("batchIdentity")) return loadedContents.getUUID("batchIdentity");
        if (!create) return null;
        UUID identity = UUID.randomUUID();
        CompoundTag saved = save();
        saved.putUUID("batchIdentity", identity);
        write(saved);
        return identity;
    }

    boolean hasBatchReceipt(UUID operation) {
        refreshIfStale();
        return !networkSummary && !quarantined && loadedContents.getList("batchReceipts", Tag.TAG_STRING)
                .stream().anyMatch(tag -> tag.getAsString().equals(operation.toString()));
    }

    boolean applyBatchTransfer(UUID operation, ResourceLocation id, DysonStorageAmount amount, boolean debit) {
        if (hasBatchReceipt(operation)) return true;
        if (networkSummary || quarantined || kind != Kind.ITEM || batchDepth != 0 || !pendingDeltas.isEmpty()
                || id == null || unreadableIds.contains(id) || amount.isZero()) return false;
        DysonStorageAmount previous = entries.get(id);
        DysonStorageAmount stored = previous == null ? DysonStorageAmount.ZERO : previous;
        DysonStorageAmount next;
        if (debit) {
            var receipt = stored.debit(amount, true);
            if (receipt == null || receipt.amount().compareTo(amount) != 0) return false;
            next = receipt.remaining();
        } else {
            if (previous == null && storedTypeCount() >= MAX_TYPES) return false;
            next = stored.credit(amount, true);
            if (next == null) return false;
        }
        if (next.isZero()) entries.remove(id);
        else entries.put(id, next);
        CompoundTag saved;
        try {
            saved = save();
            ListTag receipts = saved.getList("batchReceipts", Tag.TAG_STRING);
            while (receipts.size() >= MAX_BATCH_RECEIPTS) receipts.remove(0);
            receipts.add(net.minecraft.nbt.StringTag.valueOf(operation.toString()));
            saved.put("batchReceipts", receipts);
            saved.putLong("revision", loadedRevision + 1);
        } catch (RuntimeException failure) {
            if (previous == null) entries.remove(id);
            else entries.put(id, previous);
            throw failure;
        }
        write(saved);
        return true;
    }

    @Override
    public boolean isBulk() {
        return false;
    }

    @Override
    public DysonStorageAmount insertExact(ResourceLocation id, DysonStorageAmount amount, boolean simulate) {
        return insertAmount(id, amount, simulate, true);
    }

    private DysonStorageAmount insertAmount(ResourceLocation id, DysonStorageAmount amount,
                                            boolean simulate, boolean strict) {
        DysonStorageAmount stored;
        DysonStorageAmount next;
        try {
            refreshIfStale();
            if (networkSummary || quarantined || id == null || unreadableIds.contains(id)
                    || amount == null || amount.isZero()) return DysonStorageAmount.ZERO;
            if (!entries.containsKey(id) && storedTypeCount() >= MAX_TYPES) return DysonStorageAmount.ZERO;
            stored = entries.getOrDefault(id, DysonStorageAmount.ZERO);
            next = stored.credit(amount, strict);
        } catch (RuntimeException failure) {
            throw new InsertBeforeWriteException(failure);
        }
        if (next == null) return DysonStorageAmount.ZERO;
        if (!simulate && next != stored) {
            entries.put(id, next);
            pendingDeltas.add(new PendingDelta(id, amount, true, strict));
            persist();
        }
        return amount;
    }

    @Override
    public DysonStorageAmount extractExact(ResourceLocation id, DysonStorageAmount maximum, boolean simulate) {
        return extractAmount(id, maximum, simulate, true);
    }

    private DysonStorageAmount extractAmount(ResourceLocation id, DysonStorageAmount maximum,
                                             boolean simulate, boolean strict) {
        refreshIfStale();
        if (networkSummary || quarantined || unreadableIds.contains(id)) return DysonStorageAmount.ZERO;
        DysonStorageAmount stored = id == null ? null : entries.get(id);
        if (stored == null || maximum == null) return DysonStorageAmount.ZERO;
        DysonStorageAmount.Debit debit = stored.debit(maximum, strict);
        if (debit == null) return DysonStorageAmount.ZERO;
        if (!simulate && debit.remaining() != stored) {
            if (debit.remaining().isZero()) entries.remove(id);
            else entries.put(id, debit.remaining());
            pendingDeltas.add(new PendingDelta(id, debit.amount(), false, strict));
            persist();
        }
        return debit.amount();
    }

    @Override
    public List<ExactEntry> exactEntries() {
        refreshIfStale();
        List<ExactEntry> result = new ArrayList<>(entries.size());
        entries.forEach((id, amount) -> {
            if (!unreadableIds.contains(id)) result.add(new ExactEntry(id, amount));
        });
        return result;
    }

    public int getStoredTypeCount() {
        refreshIfStale();
        return networkSummary || quarantined ? summarizedTypeCount : storedTypeCount();
    }

    private int storedTypeCount() {
        long count = (long) entries.size() + unidentifiedEntries;
        for (ResourceLocation id : unreadableIds) {
            if (!entries.containsKey(id)) count++;
        }
        return (int) Math.min(count, MAX_TYPES);
    }

    DysonStorageAmount getTotalAmount() {
        refreshIfStale();
        return sumEntries();
    }

    private DysonStorageAmount sumEntries() {
        return DysonStorageAmount.sumForDisplay(unreadableIds.isEmpty() ? entries.values()
                : entries.entrySet().stream().filter(entry -> !unreadableIds.contains(entry.getKey()))
                        .map(Map.Entry::getValue).toList());
    }

    public String getTotalDisplay() {
        refreshIfStale();
        if (networkSummary || quarantined) return summarizedTotal;
        return unreadableEntries.isEmpty() ? sumEntries().display() : "?";
    }

    @Override
    public CellState getStatus() {
        int typeCount = getStoredTypeCount();
        if (typeCount == 0) return CellState.EMPTY;
        return typeCount >= MAX_TYPES ? CellState.TYPES_FULL : CellState.NOT_EMPTY;
    }

    @Override
    public double getIdleDrain() {
        return IDLE_DRAIN;
    }

    @Override
    public boolean canFitInsideCell() {
        return false;
    }

    @Override
    public void persist() {
        if (batchDepth > 0) {
            batchChanged = true;
            return;
        }

        refreshIfStale();
        if (networkSummary || quarantined) {
            if (!pendingDeltas.isEmpty()) {
                throw new IllegalStateException("Dyson cell no longer has writable authoritative entries");
            }
            return;
        }
        if (!pendingDeltas.isEmpty()) loadedRevision++;
        write(save());
    }

    private void write(CompoundTag saved) {
        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, saved);
        loadedContents = saved;
        loadedRevision = saved.getLong("revision");
        hasLoadedEntries = true;
        pendingDeltas.clear();
        if (saveProvider != null) saveProvider.saveChanges();
    }

    @Override
    public void beginBatch() {
        batchDepth++;
    }

    @Override
    public void endBatch() {
        if (batchDepth <= 0) throw new IllegalStateException("Dyson cell batch is not active");
        batchDepth--;
        if (batchDepth == 0 && batchChanged) {
            batchChanged = false;
            persist();
        }
    }

    @Override
    public Component getDescription() {
        return Component.translatable(kind == Kind.ITEM
                ? "item.dysoncubeproject.dyson_storage_cell"
                : "item.dysoncubeproject.dyson_fluid_storage_cell");
    }

    private CompoundTag save() {
        CompoundTag root = loadedContents.copy();
        ListTag list = new ListTag();
        entries.forEach((id, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.put("amount", amount.save());
            list.add(entry);
        });
        unreadableEntries.forEach(entry -> list.add(entry.copy()));
        root.put("entries", list);
        root.putString("kind", kind.id);
        root.putInt("typeCount", storedTypeCount());
        root.putString("totalDisplay", unreadableEntries.isEmpty() ? sumEntries().display() : "?");
        root.putLong("revision", loadedRevision);
        return root;
    }

    private void load(CompoundTag root) {
        entries.clear();
        unreadableEntries.clear();
        unreadableIds.clear();
        unidentifiedEntries = 0;
        loadedRevision = root.getLong("revision");
        networkSummary = root.getBoolean("networkSummary");
        summarizedTypeCount = Math.max(0, root.getInt("typeCount"));
        String totalDisplay = root.getString("totalDisplay");
        summarizedTotal = totalDisplay.isEmpty() ? "0" : totalDisplay;
        quarantined = false;
        if (networkSummary) return;
        try {
            loadEntries(root);
            if (pendingDeltas.stream().anyMatch(delta -> unreadableIds.contains(delta.id()))) {
                throw new IllegalStateException("Dyson cell contains an unreadable pending key");
            }
            applyDeltas(entries, pendingDeltas);
            hasLoadedEntries |= root.contains("entries");
        } catch (RuntimeException exception) {
            entries.clear();
            unreadableEntries.clear();
            unreadableIds.clear();
            unidentifiedEntries = 0;
            quarantined = true;
            summarizedTotal = "?";
        }
    }

    private void loadEntries(CompoundTag root) {
        if (root.contains("kind") && !kind.id().equals(root.getString("kind"))) {
            throw new IllegalStateException("Dyson cell contains a different resource kind");
        }
        Tag storedEntries = root.get("entries");
        if (storedEntries != null && (!(storedEntries instanceof ListTag list)
                || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND))) {
            throw new IllegalStateException("Dyson cell entries are not a compound list");
        }
        ListTag list = root.getList("entries", Tag.TAG_COMPOUND);
        if ((storedEntries == null && (hasLoadedEntries || root.contains("revision")))
                || root.getInt("typeCount") > list.size()
                || (list.isEmpty() && !summarizedTotal.equals("0"))) {
            throw new IllegalStateException("Dyson cell is missing authoritative entries");
        }
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            DysonStorageAmount amount = readAmount(entry, id);
            if (amount != null) {
                DysonStorageAmount merged = entries.getOrDefault(id, DysonStorageAmount.ZERO).credit(amount, true);
                if (merged != null) {
                    entries.put(id, merged);
                    continue;
                }
            }
            unreadableEntries.add(entry.copy());
            if (id == null) unidentifiedEntries++;
            else unreadableIds.add(id);
        }
    }

    private static DysonStorageAmount readAmount(CompoundTag entry, ResourceLocation id) {
        if (id == null || !entry.contains("amount", Tag.TAG_COMPOUND)
                || entry.getCompound("amount").isEmpty() || entry.getAllKeys().size() != 2) return null;
        try {
            DysonStorageAmount amount = DysonStorageAmountCodec.read(entry.getCompound("amount"));
            return amount.isZero() ? null : amount;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void refreshIfStale() {
        refreshFrom(DCPAttachments.DYSON_AE_CELL_CONTENTS.get(stack));
    }

    private void refreshFrom(CompoundTag stored) {
        if (stored.equals(loadedContents)) return;
        loadedContents = stored;
        load(stored);
    }

    private static void applyDeltas(Map<ResourceLocation, DysonStorageAmount> target,
                                    List<PendingDelta> deltas) {
        for (PendingDelta delta : deltas) {
            DysonStorageAmount stored = target.getOrDefault(delta.id(), DysonStorageAmount.ZERO);
            DysonStorageAmount remaining;
            if (delta.add()) {
                remaining = stored.credit(delta.amount(), delta.strict());
            } else {
                DysonStorageAmount.Debit debit = stored.debit(delta.amount(), delta.strict());
                if (delta.strict() && (debit == null || debit.amount().compareTo(delta.amount()) != 0)) {
                    throw new IllegalStateException("Dyson cell batch debit no longer matches its receipt");
                }
                remaining = debit == null ? stored : debit.remaining();
            }
            if (remaining == null) throw new IllegalStateException("Dyson cell batch credit cannot be applied");
            if (remaining.isZero()) target.remove(delta.id());
            else target.put(delta.id(), remaining);
        }
    }

    static ResourceLocation keyId(AEKey key, Kind kind) {
        if (kind == Kind.ITEM && key instanceof AEItemKey itemKey) {
            if (!itemKey.hasTag()) return itemKey.getId();
            return BatchItemIdentity.isSupportedCompression(itemKey) ? BatchItemIdentity.token(itemKey) : null;
        }
        if (kind == Kind.FLUID && key instanceof AEFluidKey fluidKey && key.equals(key.dropSecondary())) {
            return fluidKey.getId();
        }
        return null;
    }

    private ResourceLocation keyId(AEKey key) {
        return keyId(key, kind);
    }

    public enum Kind {
        ITEM("item"),
        FLUID("fluid");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private record PendingDelta(ResourceLocation id, DysonStorageAmount amount, boolean add, boolean strict) {
    }

    record ExactEntry(ResourceLocation id, DysonStorageAmount amount) {
    }
}
