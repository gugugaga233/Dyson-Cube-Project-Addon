package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningResourceKeys;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class DysonStorageCellInventory implements StorageCell, DysonCellStorage {
    public static final int MAX_TYPES = Integer.MAX_VALUE;
    private static final String PROCESSING_INPUT_NOTIFICATION_PENDING = "processingInputNotificationPending";
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final long READ_WARNING_INTERVAL_NANOS = 60_000_000_000L;
    private static final AtomicLong LAST_READ_WARNING = new AtomicLong();
    private static final double IDLE_DRAIN = 32.0;

    private ItemStack stack;
    private final ISaveProvider saveProvider;
    private final DataComponentType<CompoundTag> contentsType;
    private final Kind kind;
    private final boolean bulk;
    private final Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
    private ListTag unresolvedEntries = new ListTag();
    private Set<ResourceLocation> unreadableAmounts = Set.of();
    private CompoundTag loadedContents;
    private final Set<UUID> appliedTransactions = new LinkedHashSet<>();
    private final Set<UUID> protectedTransactionIds = new LinkedHashSet<>();
    private OreProcessingInputTransactions processingTransactions = new OreProcessingInputTransactions();
    private OreProcessingOutputTransactions processingOutputs = new OreProcessingOutputTransactions();
    /**
     * Mutations are committed as deltas so a stale AE2 cell view cannot replace newer contents.
     */
    private final List<PendingDelta> pendingDeltas = new ArrayList<>();
    private int batchDepth;
    private boolean batchChanged;
    private long loadedRevision;
    private UUID batchIdentity;
    private Tag unreadableBatchIdentity;
    private boolean networkSummary;
    private boolean quarantined;
    private boolean pendingSaveNotification;
    private boolean processingNotificationPending;
    private int summarizedTypeCount;
    private String summarizedTotal = "0";
    private BigNumber totalAmount = new BigNumber(0L);
    private String cachedTotalDisplay = "0";
    private boolean availableStacksDirty = true;
    private List<AvailableStack> availableStacks = List.of();
    private boolean exactEntriesDirty = true;
    private List<ExactEntry> cachedExactEntries = List.of();

    public DysonStorageCellInventory(ItemStack stack, ISaveProvider saveProvider) {
        this(stack, saveProvider, Kind.ITEM, false);
    }

    public DysonStorageCellInventory(ItemStack stack, ISaveProvider saveProvider, Kind kind) {
        this(stack, saveProvider, kind, false);
    }

    public DysonStorageCellInventory(ItemStack stack, ISaveProvider saveProvider,
                                     Kind kind, boolean bulk) {
        this(stack, saveProvider, kind, bulk, DCPAttachments.DYSON_AE_CELL_CONTENTS.get());
    }

    DysonStorageCellInventory(ItemStack stack, ISaveProvider saveProvider,
                              Kind kind, boolean bulk, DataComponentType<CompoundTag> contentsType) {
        this.stack = stack;
        this.saveProvider = saveProvider;
        this.contentsType = Objects.requireNonNull(contentsType, "contentsType");
        this.kind = kind;
        this.bulk = bulk;
        load(stack.getOrDefault(contentsType, new CompoundTag()));
    }

    @Override
    public void rebindStack(ItemStack updatedStack, boolean contentsChanged) {
        Objects.requireNonNull(updatedStack, "updatedStack");
        if (batchDepth > 0 && (contentsChanged || updatedStack != stack)) {
            throw new IllegalStateException("Cannot rebind a Dyson cell during an active batch");
        }
        if (updatedStack == stack) {
            refreshIfStale();
            if (!pendingDeltas.isEmpty()) persist();
            return;
        }
        if (!pendingDeltas.isEmpty()) persist();
        if (!pendingDeltas.isEmpty()) return;
        stack = updatedStack;
        if (contentsChanged) {
            load(updatedStack.getOrDefault(
                    contentsType, new CompoundTag()));
        } else {
            refreshIfStale();
        }
    }

    @Override
    public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        ResourceLocation id = keyId(what);
        if (id == null) return 0;
        if (DysonBatchStorageAccess.isProbe(this, what, amount, mode, false)) return 1L;
        BigNumber accepted = insertExact(
                id, BigNumber.valueOf(amount), mode == Actionable.SIMULATE);
        return accepted.quoteChunk(amount);
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        ResourceLocation id = keyId(what);
        if (id == null) return 0;
        if (DysonBatchStorageAccess.isProbe(this, what, amount, mode, true)) return 1L;
        refreshIfStale();
        BigNumber stored = entries.get(id);
        if (stored == null) return 0L;
        long quoted = stored.quoteChunk(DysonAelisReservationCompat.extractionLimit(amount));
        if (quoted <= 0L || stored.compareTo(BigNumber.valueOf(quoted)) < 0) return 0L;
        boolean simulate = mode == Actionable.SIMULATE;
        boolean allowAbsorbedDebit = !DysonAelisReservationCompat.active()
                || simulate || DysonAelisReservationCompat.submitting();
        return extractAmount(id, BigNumber.valueOf(quoted), simulate, allowAbsorbedDebit)
                .quoteChunk(quoted);
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        refreshIfStale();
        if (networkSummary || quarantined) return;
        if (availableStacksDirty) rebuildAvailableStacks();
        availableStacks.forEach(stack -> out.add(stack.key(), stack.amount()));
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public boolean isBulk() {
        return bulk;
    }

    public BigNumber insertExact(ResourceLocation id, BigNumber amount, boolean simulate) {
        refreshIfStale();
        if (id == null || amount == null || amount.signum() <= 0) return new BigNumber(0L);
        if (networkSummary || quarantined || unreadableAmounts.contains(id)) return new BigNumber(0L);
        if (!entries.containsKey(id) && entries.size() >= MAX_TYPES) return new BigNumber(0L);

        BigNumber stored = entries.get(id);
        BigNumber next = nextStoredAmount(stored, amount);
        if (next == null) return new BigNumber(0L);
        BigNumber accepted = amount.deepCopy();
        if (!simulate) {
            entries.put(id, next);
            totalAmount.add(accepted.deepCopy());
            invalidateAvailableStacks();
            updateTotalDisplay();
            pendingDeltas.add(new PendingDelta(id, accepted, true));
            persist();
        }
        return accepted;
    }

    public BigNumber extractExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return extractAmount(id, maximum, simulate, false);
    }

    @Override
    public BigNumber extractExactForDysonTransfer(ResourceLocation id, BigNumber maximum,
                                                  boolean simulate) {
        return extractAmount(id, maximum, simulate, true);
    }

    private BigNumber extractAmount(ResourceLocation id, BigNumber maximum, boolean simulate,
                                    boolean allowAbsorbedDebit) {
        refreshIfStale();
        if (networkSummary || quarantined || unreadableAmounts.contains(id)) return new BigNumber(0L);
        BigNumber stored = id == null ? null : entries.get(id);
        if (stored == null || maximum == null || maximum.signum() <= 0) return new BigNumber(0L);
        BigNumber remainder = stored.compareTo(maximum) <= 0
                ? new BigNumber(0L) : stored.deepCopy().subtract(maximum.deepCopy());
        int change = remainder.compareTo(stored);
        if (remainder.signum() < 0 || change > 0 || (!allowAbsorbedDebit && change == 0)) {
            return new BigNumber(0L);
        }
        BigNumber extracted = stored.compareTo(maximum) <= 0 ? stored.deepCopy() : maximum.deepCopy();
        if (extracted.signum() <= 0) return new BigNumber(0L);
        if (!simulate) {
            if (remainder.isZero()) entries.remove(id);
            else entries.put(id, remainder);
            totalAmount.subtract(extracted.deepCopy());
            invalidateAvailableStacks();
            updateTotalDisplay();
            pendingDeltas.add(new PendingDelta(id, extracted, false));
            persist();
        }
        return extracted;
    }

    public List<ExactEntry> exactEntries() {
        refreshIfStale();
        return readableExactEntries();
    }

    synchronized ReadSnapshot readSnapshot() {
        refreshIfStale();
        return new ReadSnapshot(this, readableExactEntries());
    }

    private List<ExactEntry> readableExactEntries() {
        if (networkSummary || quarantined) return List.of();
        if (exactEntriesDirty) {
            List<ExactEntry> rebuilt = new ArrayList<>(entries.size());
            entries.forEach((id, amount) -> {
                if (!unreadableAmounts.contains(id)) rebuilt.add(new ExactEntry(id, amount));
            });
            cachedExactEntries = List.copyOf(rebuilt);
            exactEntriesDirty = false;
        }
        return cachedExactEntries;
    }

    public BigNumber getExactAmount(ResourceLocation id) {
        refreshIfStale();
        if (networkSummary || quarantined || unreadableAmounts.contains(id)) return new BigNumber(0L);
        BigNumber amount = id == null ? null : entries.get(id);
        return amount == null ? new BigNumber(0L) : amount.deepCopy();
    }

    synchronized boolean replaceExactAmounts(Map<ResourceLocation, BigNumber> replacements) {
        Objects.requireNonNull(replacements, "replacements");
        if (replacements.entrySet().stream().anyMatch(entry -> entry.getKey() == null
                || entry.getValue() == null || entry.getValue().signum() < 0)) return false;
        refreshIfStale();
        if (networkSummary || quarantined
                || replacements.keySet().stream().anyMatch(unreadableAmounts::contains)) return false;
        Map<ResourceLocation, BigNumber> next = new LinkedHashMap<>(entries);
        replacements.forEach((id, amount) -> {
            if (amount.signum() > 0) next.put(id, amount.deepCopy());
            else next.remove(id);
        });
        if (next.size() > MAX_TYPES) return false;
        replacements.forEach((id, amount) -> {
            BigNumber current = entries.get(id);
            if (current != null && current.signum() > 0) {
                pendingDeltas.add(new PendingDelta(id, current.deepCopy(), false));
            }
            if (amount.signum() > 0) pendingDeltas.add(new PendingDelta(id, amount.deepCopy(), true));
        });
        entries.clear();
        entries.putAll(next);
        recalculateTotal();
        invalidateAvailableStacks();
        persist();
        return true;
    }

    /**
     * Applies one complete debit/credit set without narrowing any value to AE2's long boundary.
     * The state is validated on a copy first, so a rejected batch cannot consume only its inputs.
     * Flux-precision absorption is accepted for these idempotent batch transactions.
     */
    public synchronized boolean tryApplyExactTransaction(
            Map<ResourceLocation, BigNumber> debits,
            Map<ResourceLocation, BigNumber> credits) {
        return tryApplyExactTransaction(null, debits, credits);
    }

    public synchronized boolean tryApplyExactTransaction(
            UUID transactionId,
            Map<ResourceLocation, BigNumber> debits,
            Map<ResourceLocation, BigNumber> credits) {
        Objects.requireNonNull(debits, "debits");
        Objects.requireNonNull(credits, "credits");
        refreshIfStale();
        if (!canReadTransaction(debits, credits)) return false;
        if (transactionId != null && appliedTransactions.contains(transactionId)) return true;
        Map<ResourceLocation, BigNumber> next = calculateTransactionResult(entries, debits, credits);
        if (next == null) return false;
        Map<ResourceLocation, BigNumber> before = new LinkedHashMap<>();
        entries.forEach((id, amount) -> before.put(id, amount.deepCopy()));
        entries.clear();
        next.forEach((id, amount) -> entries.put(id, amount.deepCopy()));
        invalidateAvailableStacks();
        if (transactionId != null) {
            appliedTransactions.add(transactionId);
        }
        recalculateTotal();
        appendNetDeltas(before, next);
        persist();
        return true;
    }

    public synchronized boolean hasAppliedTransaction(UUID transactionId) {
        if (transactionId == null) return false;
        refreshIfStale();
        return !networkSummary && !quarantined && appliedTransactions.contains(transactionId);
    }

    synchronized OreProcessingInputTransactions.Receipt processingInputReceipt(UUID transactionId) {
        refreshIfStale();
        return networkSummary || quarantined || kind != Kind.ITEM
                ? null : processingTransactions.get(transactionId);
    }

    synchronized boolean applyProcessingInput(UUID transactionId, ResourceLocation input, BigNumber amount,
                                               OreProcessingInputTransactions.Action action) {
        if (batchDepth != 0) throw new IllegalStateException("Processing input receipts require an immediate cell commit");
        if (!pendingDeltas.isEmpty()) persist();
        refreshIfStale();
        if (networkSummary || quarantined || kind != Kind.ITEM || unreadableAmounts.contains(input)) return false;
        var previous = processingTransactions.get(transactionId);
        Map<ResourceLocation, BigNumber> before = new LinkedHashMap<>();
        entries.forEach((id, value) -> before.put(id, value.deepCopy()));
        if (!processingTransactions.apply(entries, transactionId, input, amount, action)) return false;
        if (Objects.equals(previous, processingTransactions.get(transactionId))) {
            notifyPendingSave();
            return true;
        }
        processingNotificationPending |= saveProvider != null;
        recalculateTotal();
        invalidateAvailableStacks();
        appendNetDeltas(before, entries);
        persist();
        return !quarantined && !networkSummary;
    }

    synchronized OreProcessingOutputTransactions.Receipt processingOutputReceipt(UUID transactionId) {
        refreshIfStale();
        return networkSummary || quarantined || kind != Kind.ITEM ? null : processingOutputs.get(transactionId);
    }

    synchronized boolean retainProcessingReceipt(UUID transactionId, boolean protect, boolean output) {
        if (batchDepth != 0) throw new IllegalStateException("Processing receipt retention requires an immediate cell commit");
        if (!pendingDeltas.isEmpty()) persist();
        refreshIfStale();
        if (networkSummary || quarantined || kind != Kind.ITEM) return false;
        boolean accepted = output
                ? protect ? processingOutputs.protect(transactionId) : processingOutputs.release(transactionId)
                : protect ? processingTransactions.protect(transactionId) : processingTransactions.release(transactionId);
        if (!accepted) return false;
        processingNotificationPending |= saveProvider != null;
        persist();
        return !quarantined && !networkSummary;
    }

    synchronized boolean applyProcessingOutput(UUID transactionId, ResourceLocation output, BigNumber amount,
                                                boolean complete) {
        if (batchDepth != 0) throw new IllegalStateException("Processing output receipts require an immediate cell commit");
        if (!pendingDeltas.isEmpty()) persist();
        refreshIfStale();
        if (networkSummary || quarantined || kind != Kind.ITEM || unreadableAmounts.contains(output)) return false;
        var previous = processingOutputs.get(transactionId);
        if (!complete && previous == null && !entries.containsKey(output) && storedTypeCount() >= MAX_TYPES) return false;
        Map<ResourceLocation, BigNumber> before = new LinkedHashMap<>();
        entries.forEach((id, value) -> before.put(id, value.deepCopy()));
        boolean accepted = complete ? processingOutputs.complete(transactionId, output, amount)
                : processingOutputs.credit(entries, transactionId, output, amount);
        if (!accepted) return false;
        if (Objects.equals(previous, processingOutputs.get(transactionId))) {
            notifyPendingSave();
            return true;
        }
        processingNotificationPending |= saveProvider != null;
        recalculateTotal();
        invalidateAvailableStacks();
        appendNetDeltas(before, entries);
        persist();
        return !quarantined && !networkSummary;
    }

    synchronized UUID existingBatchIdentity() {
        refreshIfStale();
        if (networkSummary || quarantined || unreadableBatchIdentity != null) return null;
        return batchIdentity;
    }

    synchronized UUID batchIdentity() {
        refreshIfStale();
        if (networkSummary || quarantined || unreadableBatchIdentity != null) return null;
        if (batchIdentity == null) {
            batchIdentity = UUID.randomUUID();
            if (!networkSummary && !quarantined) persist();
        }
        return batchIdentity;
    }

    public synchronized void retainAppliedTransactions(Set<UUID> inFlightTransactionIds) {
        Objects.requireNonNull(inFlightTransactionIds, "inFlightTransactionIds");
        if (batchDepth > 0) return;
        if (!pendingDeltas.isEmpty()) persist();
        refreshIfStale();
        if (networkSummary || quarantined) return;
        boolean changed = !protectedTransactionIds.equals(inFlightTransactionIds);
        protectedTransactionIds.clear();
        protectedTransactionIds.addAll(inFlightTransactionIds);
        changed |= trimAppliedTransactions();
        if (!changed) return;

        CompoundTag stored = stack.getOrDefault(
                contentsType, new CompoundTag());
        loadedRevision = Math.max(loadedRevision, stored.getLong("revision")) + 1L;
        if (!writeContents()) return;
        if (saveProvider != null) saveProvider.saveChanges();
    }

    public synchronized boolean canApplyExactTransaction(
            Map<ResourceLocation, BigNumber> debits,
            Map<ResourceLocation, BigNumber> credits) {
        Objects.requireNonNull(debits, "debits");
        Objects.requireNonNull(credits, "credits");
        refreshIfStale();
        if (!canReadTransaction(debits, credits)) return false;
        Map<ResourceLocation, BigNumber> next = calculateTransactionResult(entries, debits, credits);
        return next != null;
    }

    public synchronized boolean canApplySingleExactTransfer(
            ResourceLocation id, BigNumber amount, boolean debit) {
        refreshIfStale();
        if (networkSummary || quarantined || unreadableAmounts.contains(id)) return false;
        return canApplySingleExactTransfer(entries, id, amount, debit);
    }

    private boolean canReadTransaction(Map<ResourceLocation, BigNumber> debits,
                                       Map<ResourceLocation, BigNumber> credits) {
        return !networkSummary && !quarantined && debits.keySet().stream().noneMatch(unreadableAmounts::contains)
                && credits.keySet().stream().noneMatch(unreadableAmounts::contains);
    }

    static boolean canApplySingleExactTransfer(
            Map<ResourceLocation, BigNumber> currentEntries,
            ResourceLocation id, BigNumber amount, boolean debit) {
        if (id == null || amount == null || amount.signum() < 0) return false;
        if (amount.isZero()) return true;
        BigNumber stored = currentEntries.get(id);
        if (debit) {
            if (stored == null || stored.compareTo(amount) < 0) return false;
            BigNumber remainder = stored.deepCopy().subtract(amount.deepCopy());
            return remainder.signum() >= 0 && remainder.compareTo(stored) <= 0;
        }
        if (stored == null && currentEntries.size() >= MAX_TYPES) return false;
        BigNumber base = stored == null ? new BigNumber(0L) : stored;
        return base.deepCopy().add(amount.deepCopy()).compareTo(base) >= 0;
    }

    static Map<ResourceLocation, BigNumber> calculateTransactionResult(
            Map<ResourceLocation, BigNumber> currentEntries,
            Map<ResourceLocation, BigNumber> debits,
            Map<ResourceLocation, BigNumber> credits) {
        Map<ResourceLocation, BigNumber> next = new LinkedHashMap<>();
        currentEntries.forEach((id, amount) -> next.put(id, amount.deepCopy()));

        for (Map.Entry<ResourceLocation, BigNumber> entry : debits.entrySet()) {
            ResourceLocation id = entry.getKey();
            BigNumber amount = entry.getValue();
            if (id == null || amount == null || amount.signum() < 0) return null;
            if (amount.isZero()) continue;
            BigNumber stored = next.get(id);
            if (stored == null || stored.compareTo(amount) < 0) return null;
            BigNumber remainder = stored.deepCopy().subtract(amount.deepCopy());
            if (remainder.signum() < 0 || remainder.compareTo(stored) > 0) return null;
            if (remainder.isZero()) next.remove(id);
            else next.put(id, remainder);
        }

        for (Map.Entry<ResourceLocation, BigNumber> entry : credits.entrySet()) {
            ResourceLocation id = entry.getKey();
            BigNumber amount = entry.getValue();
            if (id == null || amount == null || amount.signum() < 0) return null;
            if (amount.isZero()) continue;
            BigNumber stored = next.get(id);
            if (stored == null && next.size() >= MAX_TYPES) return null;
            BigNumber base = stored == null ? new BigNumber(0L) : stored;
            BigNumber updated = base.deepCopy().add(amount.deepCopy());
            if (updated.compareTo(base) < 0) return null;
            next.put(id, updated);
        }
        return next;
    }

    public int getStoredTypeCount() {
        refreshIfStale();
        return networkSummary || quarantined ? summarizedTypeCount : storedTypeCount();
    }

    public boolean isQuarantined() {
        refreshIfStale();
        return quarantined;
    }

    public boolean isNetworkSummary() {
        refreshIfStale();
        return networkSummary;
    }

    private int storedTypeCount() {
        Set<ResourceLocation> ids = new HashSet<>(entries.keySet());
        ids.addAll(unreadableAmounts);
        long count = ids.size();
        for (int index = 0; index < unresolvedEntries.size(); index++) {
            if (ResourceLocation.tryParse(unresolvedEntries.getCompound(index).getString("id")) == null) count++;
        }
        return (int) Math.min(MAX_TYPES, count);
    }

    public BigNumber getTotalAmount() {
        refreshIfStale();
        return networkSummary || quarantined ? new BigNumber(0L) : totalAmount.deepCopy();
    }

    public String getTotalDisplay() {
        refreshIfStale();
        return networkSummary || quarantined ? summarizedTotal : cachedTotalDisplay;
    }

    @Override
    public CellState getStatus() {
        int typeCount = getStoredTypeCount();
        if (quarantined) return CellState.TYPES_FULL;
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
        if (networkSummary || quarantined) return;
        CompoundTag stored = stack.getOrDefault(contentsType, new CompoundTag());
        LoadedEntries loaded;
        try {
            loaded = readEntries(stored, kind);
        } catch (RuntimeException exception) {
            quarantine(stored, exception);
            return;
        }
        if (!pendingDeltas.isEmpty()) {
            Map<ResourceLocation, BigNumber> current = loaded.entries();
            if (pendingDeltas.stream().anyMatch(delta -> loaded.unreadableAmounts().contains(delta.id()))) {
                quarantine(stored, new IllegalStateException(
                        "A Dyson cell pending transfer conflicts with an unreadable quantity"));
                return;
            }
            applyDeltas(current, pendingDeltas);
            unresolvedEntries = loaded.unresolved();
            unreadableAmounts = loaded.unreadableAmounts();
            entries.clear();
            entries.putAll(current);
            invalidateAvailableStacks();
            Set<UUID> pendingTransactionIds = mergeTransactions(
                    appliedTransactions, stored, protectedTransactionIds);
            appliedTransactions.clear();
            appliedTransactions.addAll(pendingTransactionIds);
            trimAppliedTransactions();
            recalculateTotal();
            networkSummary = false;
            summarizedTypeCount = 0;
            summarizedTotal = "0";
        }

        Set<UUID> transactionIds = mergeTransactions(
                appliedTransactions, stored, protectedTransactionIds);
        appliedTransactions.clear();
        appliedTransactions.addAll(transactionIds);
        trimAppliedTransactions();
        loadedRevision = Math.max(loadedRevision, stored.getLong("revision")) + 1L;
        if (!writeContents()) return;
        pendingDeltas.clear();
        pendingSaveNotification = saveProvider != null;
        notifyPendingSave();
    }

    private void notifyPendingSave() {
        if (!pendingSaveNotification) return;
        saveProvider.saveChanges();
        if (processingNotificationPending) {
            CompoundTag stored = stack.getOrDefault(contentsType, new CompoundTag());
            if (stored.getBoolean(PROCESSING_INPUT_NOTIFICATION_PENDING)) {
                CompoundTag confirmed = stored.copy();
                confirmed.remove(PROCESSING_INPUT_NOTIFICATION_PENDING);
                stack.set(contentsType, confirmed);
                if (loadedContents != null && loadedContents.equals(stored)) loadedContents = confirmed.copy();
            }
            processingNotificationPending = false;
        }
        pendingSaveNotification = false;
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
        CompoundTag root = stack.getOrDefault(contentsType, new CompoundTag()).copy();
        root.remove("networkSummary");
        if (unreadableBatchIdentity != null) root.put("batchIdentity", unreadableBatchIdentity.copy());
        else if (batchIdentity != null) root.putUUID("batchIdentity", batchIdentity);
        saveEntries(root, entries, kind);
        ListTag savedEntries = root.getList("entries", Tag.TAG_COMPOUND);
        unresolvedEntries.forEach(entry -> savedEntries.add(entry.copy()));
        root.putString("kind", kind.id);
        root.putInt("typeCount", storedTypeCount());
        root.putString("totalDisplay", cachedTotalDisplay);
        root.putLong("revision", loadedRevision);
        saveTransactions(root, "transactions", appliedTransactions);
        saveTransactions(root, "protectedTransactions", protectedTransactionIds);
        root.put("processingInputTransactions", processingTransactions.save());
        root.put("processingOutputTransactions", processingOutputs.save());
        if (processingNotificationPending) root.putBoolean(PROCESSING_INPUT_NOTIFICATION_PENDING, true);
        else root.remove(PROCESSING_INPUT_NOTIFICATION_PENDING);
        return root;
    }

    private boolean writeContents() {
        CompoundTag stored = stack.getOrDefault(contentsType, new CompoundTag());
        if (networkSummary || quarantined || stored.getBoolean("networkSummary")) return false;
        try {
            CompoundTag saved = save();
            stack.set(contentsType, saved);
            loadedContents = saved.copy();
            return true;
        } catch (RuntimeException exception) {
            quarantine(stored, exception);
            return false;
        }
    }

    static void saveEntries(CompoundTag root, Map<ResourceLocation, BigNumber> entries) {
        saveEntries(root, entries, Kind.ITEM);
    }

    private static void saveEntries(CompoundTag root, Map<ResourceLocation, BigNumber> entries, Kind kind) {
        ListTag list = new ListTag();
        entries.forEach((id, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            PlanetaryLightningResource resource = kind == Kind.ITEM ? AE2LightningResourceKeys.resource(id) : null;
            if (resource != null) entry.put("key", DysonStorageKeyResolver.lightningIdentity(resource));
            entry.put("amount", amount.toTag());
            list.add(entry);
        });
        root.put("entries", list);
    }

    static void saveTransactions(CompoundTag root, String key, Set<UUID> transactionIds) {
        ListTag list = new ListTag();
        transactionIds.forEach(id -> list.add(net.minecraft.nbt.StringTag.valueOf(id.toString())));
        root.put(key, list);
    }

    private void load(CompoundTag root) {
        try {
            loadReadableContents(root);
            quarantined = false;
        } catch (RuntimeException exception) {
            quarantine(root, exception);
        }
    }

    private void loadReadableContents(CompoundTag root) {
        LoadedEntries loaded = readEntries(root, kind);
        OreProcessingInputTransactions processing = readProcessingTransactions(root);
        OreProcessingOutputTransactions outputs = readProcessingOutputs(root);
        boolean notificationPending = readPendingProcessingNotification(root);
        Set<UUID> transactions = loadTransactions(root);
        Set<UUID> protectedIds = loadTransactions(root, "protectedTransactions");
        if (!loaded.unresolved().isEmpty() && shouldLogReadWarning()) {
            LOGGER.warn("Preserved {} unreadable or unsupported Dyson cell entries without modifying their data",
                    loaded.unresolved().size());
        }
        loadedRevision = root.getLong("revision");
        readBatchIdentity(root);
        networkSummary = root.getBoolean("networkSummary");
        summarizedTypeCount = Math.max(0, root.getInt("typeCount"));
        String totalDisplay = root.getString("totalDisplay");
        summarizedTotal = totalDisplay.isEmpty() ? "0" : totalDisplay;
        entries.clear();
        entries.putAll(loaded.entries());
        unresolvedEntries = loaded.unresolved();
        unreadableAmounts = loaded.unreadableAmounts();
        loadedContents = root.copy();
        processingTransactions = processing;
        processingOutputs = outputs;
        processingNotificationPending = notificationPending;
        pendingSaveNotification |= notificationPending && saveProvider != null;
        appliedTransactions.clear();
        appliedTransactions.addAll(transactions);
        protectedTransactionIds.clear();
        protectedTransactionIds.addAll(protectedIds);
        trimAppliedTransactions();
        recalculateTotal();
        invalidateAvailableStacks();
    }

    static Set<UUID> loadTransactions(CompoundTag root) {
        return loadTransactions(root, "transactions");
    }

    static Set<UUID> loadTransactions(CompoundTag root, String key) {
        Set<UUID> result = new LinkedHashSet<>();
        ListTag transactions = root.getList(key, Tag.TAG_STRING);
        for (int index = 0; index < transactions.size(); index++) {
            try {
                result.add(UUID.fromString(transactions.getString(index)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return result;
    }

    static Set<UUID> mergeTransactions(Set<UUID> inMemory, CompoundTag stored) {
        return mergeTransactions(inMemory, stored, Set.of());
    }

    static Set<UUID> mergeTransactions(Set<UUID> inMemory, CompoundTag stored,
                                       Set<UUID> protectedIds) {
        Set<UUID> merged = loadTransactions(stored);
        merged.addAll(inMemory);
        trimTransactions(merged, protectedIds);
        return merged;
    }

    private boolean trimAppliedTransactions() {
        return trimTransactions(appliedTransactions, protectedTransactionIds);
    }

    static boolean trimTransactions(Set<UUID> transactions, Set<UUID> protectedIds) {
        boolean changed = false;
        int maximum = 1024 + protectedIds.size();
        while (transactions.size() > maximum) {
            UUID removable = null;
            for (UUID transactionId : transactions) {
                if (!protectedIds.contains(transactionId)) {
                    removable = transactionId;
                    break;
                }
            }
            if (removable == null) break;
            transactions.remove(removable);
            changed = true;
        }
        return changed;
    }

    static void loadEntries(CompoundTag root, Map<ResourceLocation, BigNumber> target) {
        if (root.getBoolean("networkSummary")) {
            throw new IllegalStateException("A Dyson cell network summary does not contain authoritative entries");
        }
        LoadedEntries loaded = readEntries(root, Kind.ITEM);
        if (!loaded.unresolved().isEmpty()) {
            throw new IllegalStateException("Dyson cell contains entries that cannot be decoded losslessly");
        }
        loaded.entries().forEach((id, amount) ->
                target.computeIfAbsent(id, ignored -> new BigNumber(0L)).add(amount.deepCopy()));
    }

    private static LoadedEntries readEntries(CompoundTag root, Kind kind) {
        if (root.contains("kind") && !kind.id().equals(root.getString("kind"))) {
            throw new IllegalStateException("Dyson cell contents have a different resource kind");
        }
        Tag raw = root.get("entries");
        if (raw != null && (!(raw instanceof ListTag list)
                || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND))) {
            throw new IllegalStateException("Dyson cell entries are not a compound list; refusing to replace them");
        }
        if (!root.getBoolean("networkSummary") && (raw == null || ((ListTag) raw).isEmpty())
                && (root.getInt("typeCount") > 0 || (!root.getString("totalDisplay").isEmpty()
                && !root.getString("totalDisplay").equals("0"))
                || (raw == null && (root.contains("revision") || root.hasUUID("batchIdentity"))))) {
            throw new IllegalStateException("Dyson cell contents are missing their authoritative entries");
        }
        if (raw instanceof ListTag list && !root.getBoolean("networkSummary")
                && root.getInt("typeCount") > list.size()) {
            throw new IllegalStateException("Dyson cell entry count is lower than its saved type count");
        }
        Map<ResourceLocation, BigNumber> decoded = new LinkedHashMap<>();
        ListTag unresolved = new ListTag();
        Set<ResourceLocation> unreadable = new LinkedHashSet<>();
        ListTag list = root.getList("entries", Tag.TAG_COMPOUND);
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            boolean supported = DysonStorageKeyResolver.supportedEntry(entry, id, kind);
            BigNumber amount = null;
            if (supported && entry.contains("amount", Tag.TAG_COMPOUND)
                    && !entry.getCompound("amount").isEmpty()) {
                try {
                    amount = DysonStorageAmountCodec.read(entry.getCompound("amount"));
                } catch (RuntimeException exception) {
                    amount = null;
                }
            }
            if (amount != null && amount.signum() > 0) {
                decoded.computeIfAbsent(id, ignored -> new BigNumber(0L)).add(amount);
            } else {
                unresolved.add(entry.copy());
                if (id != null) unreadable.add(id);
            }
        }
        return new LoadedEntries(decoded, unresolved, unreadable);
    }

    private void refreshIfStale() {
        CompoundTag stored = stack.getOrDefault(
                contentsType, new CompoundTag());
        if (loadedContents != null && loadedContents.equals(stored)) return;
        try {
            refreshReadableContents(stored);
            quarantined = false;
        } catch (RuntimeException exception) {
            quarantine(stored, exception);
        }
    }

    private void refreshReadableContents(CompoundTag stored) {
        if (loadedContents != null && !loadedContents.isEmpty()
                && (!stack.has(contentsType) || (loadedContents.contains("entries")
                && !stored.contains("entries") && !stored.getBoolean("networkSummary")))) {
            throw new IllegalStateException("Dyson cell contents component disappeared; refusing to replace it");
        }
        LoadedEntries loaded = readEntries(stored, kind);
        OreProcessingInputTransactions processing = readProcessingTransactions(stored);
        OreProcessingOutputTransactions outputs = readProcessingOutputs(stored);
        boolean notificationPending = readPendingProcessingNotification(stored);
        if (pendingDeltas.stream().anyMatch(delta -> loaded.unreadableAmounts().contains(delta.id()))
                || (!pendingDeltas.isEmpty() && stored.getBoolean("networkSummary"))) {
            throw new IllegalStateException("A Dyson cell pending transfer cannot be merged into unreadable storage");
        }
        Map<ResourceLocation, BigNumber> current = loaded.entries();
        applyDeltas(current, pendingDeltas);
        entries.clear();
        entries.putAll(current);
        unresolvedEntries = loaded.unresolved();
        unreadableAmounts = loaded.unreadableAmounts();
        loadedContents = stored.copy();
        processingTransactions = processing;
        processingOutputs = outputs;
        processingNotificationPending = notificationPending;
        pendingSaveNotification |= notificationPending && saveProvider != null;
        invalidateAvailableStacks();
        Set<UUID> transactionIds = mergeTransactions(
                appliedTransactions, stored, protectedTransactionIds);
        appliedTransactions.clear();
        appliedTransactions.addAll(transactionIds);
        protectedTransactionIds.clear();
        protectedTransactionIds.addAll(loadTransactions(stored, "protectedTransactions"));
        trimAppliedTransactions();
        loadedRevision = stored.getLong("revision");
        readBatchIdentity(stored);
        networkSummary = stored.getBoolean("networkSummary");
        summarizedTypeCount = Math.max(0, stored.getInt("typeCount"));
        summarizedTotal = stored.getString("totalDisplay").isEmpty() ? "0" : stored.getString("totalDisplay");
        recalculateTotal();
    }

    private static boolean readPendingProcessingNotification(CompoundTag root) {
        if (!root.contains(PROCESSING_INPUT_NOTIFICATION_PENDING)) return false;
        if (!root.contains(PROCESSING_INPUT_NOTIFICATION_PENDING, Tag.TAG_BYTE)
                || root.getByte(PROCESSING_INPUT_NOTIFICATION_PENDING) != 1
                || !root.contains("processingInputTransactions", Tag.TAG_COMPOUND)) {
            throw new IllegalStateException("Invalid pending processing input notification");
        }
        return true;
    }

    private static OreProcessingInputTransactions readProcessingTransactions(CompoundTag root) {
        if (!root.contains("processingInputTransactions")) return new OreProcessingInputTransactions();
        if (!root.contains("processingInputTransactions", Tag.TAG_COMPOUND)) {
            throw new IllegalStateException("Invalid Dyson processing input receipts");
        }
        return OreProcessingInputTransactions.load(root.getCompound("processingInputTransactions"));
    }

    private static OreProcessingOutputTransactions readProcessingOutputs(CompoundTag root) {
        if (!root.contains("processingOutputTransactions")) return new OreProcessingOutputTransactions();
        if (!root.contains("processingOutputTransactions", Tag.TAG_COMPOUND)) {
            throw new IllegalStateException("Invalid Dyson processing output receipts");
        }
        return OreProcessingOutputTransactions.load(root.getCompound("processingOutputTransactions"));
    }

    private void readBatchIdentity(CompoundTag root) {
        Tag encoded = root.get("batchIdentity");
        unreadableBatchIdentity = null;
        if (encoded == null) {
            batchIdentity = null;
        } else if (root.hasUUID("batchIdentity")) {
            batchIdentity = root.getUUID("batchIdentity");
        } else {
            batchIdentity = null;
            unreadableBatchIdentity = encoded.copy();
        }
    }

    private void quarantine(CompoundTag contents, RuntimeException exception) {
        quarantined = true;
        networkSummary = contents.getBoolean("networkSummary");
        summarizedTypeCount = Math.max(0, contents.getInt("typeCount"));
        String display = contents.getString("totalDisplay");
        summarizedTotal = display.isEmpty() ? "?" : display;
        loadedContents = contents.copy();
        invalidateAvailableStacks();
        if (shouldLogReadWarning()) {
            LOGGER.warn("Quarantined unreadable Dyson cell contents without changing their NBT", exception);
        }
    }

    private static boolean shouldLogReadWarning() {
        long now = System.nanoTime();
        long previous = LAST_READ_WARNING.get();
        return (previous == 0L || now - previous >= READ_WARNING_INTERVAL_NANOS)
                && LAST_READ_WARNING.compareAndSet(previous, now);
    }

    private void rebuildAvailableStacks() {
        List<AvailableStack> rebuilt = new ArrayList<>(entries.size());
        entries.forEach((id, amount) -> {
            if (unreadableAmounts.contains(id)) return;
            long visible = aeViewAmount(amount);
            if (visible <= 0) return;
            AEKey key = DysonStorageKeyResolver.key(id, kind);
            if (key != null) rebuilt.add(new AvailableStack(key, visible));
        });
        availableStacks = List.copyOf(rebuilt);
        availableStacksDirty = false;
    }

    private void invalidateAvailableStacks() {
        availableStacksDirty = true;
        exactEntriesDirty = true;
    }

    private static void applyDeltas(Map<ResourceLocation, BigNumber> target,
                                    List<PendingDelta> deltas) {
        for (PendingDelta delta : deltas) {
            if (delta.add()) {
                // Never discard an accepted transfer. The regular admission check still caps new types.
                target.computeIfAbsent(delta.id(), ignored -> new BigNumber(0L))
                        .add(delta.amount().deepCopy());
            } else {
                BigNumber storedAmount = target.get(delta.id());
                if (storedAmount == null) continue;
                if (storedAmount.compareTo(delta.amount()) <= 0) target.remove(delta.id());
                else target.put(delta.id(), storedAmount.deepCopy().subtract(delta.amount().deepCopy()));
            }
        }
    }

    private void appendNetDeltas(Map<ResourceLocation, BigNumber> before,
                                 Map<ResourceLocation, BigNumber> after) {
        java.util.Set<ResourceLocation> keys = new java.util.LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (ResourceLocation id : keys) {
            BigNumber oldAmount = before.getOrDefault(id, new BigNumber(0L));
            BigNumber newAmount = after.getOrDefault(id, new BigNumber(0L));
            int comparison = newAmount.compareTo(oldAmount);
            if (comparison > 0) {
                pendingDeltas.add(new PendingDelta(id,
                        newAmount.deepCopy().subtract(oldAmount.deepCopy()), true));
            } else if (comparison < 0) {
                pendingDeltas.add(new PendingDelta(id,
                        oldAmount.deepCopy().subtract(newAmount.deepCopy()), false));
            }
        }
    }

    private void recalculateTotal() {
        totalAmount = sumAmounts(entries);
        updateTotalDisplay();
    }

    private void updateTotalDisplay() {
        cachedTotalDisplay = formatTotalDisplay(totalAmount);
    }

    static BigNumber sumAmounts(Map<ResourceLocation, BigNumber> entries) {
        BigNumber total = new BigNumber(0L);
        entries.values().forEach(amount -> total.add(amount.deepCopy()));
        return total;
    }

    static BigNumber nextStoredAmount(BigNumber stored, BigNumber incoming) {
        BigNumber next = stored == null
                ? incoming.deepCopy() : stored.deepCopy().add(incoming.deepCopy());
        return stored != null && next.compareTo(stored) < 0 ? null : next;
    }

    static String formatTotalDisplay(BigNumber amount) {
        return NumberUtils.getCompactBigNumber(amount);
    }

    static long aeViewAmount(BigNumber amount) {
        return amount.quoteChunk(MiningPortMEStorage.OPERATIONAL_WINDOW);
    }

    private ResourceLocation keyId(AEKey key) {
        return DysonStorageKeyResolver.id(key, kind);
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

    private record PendingDelta(ResourceLocation id, BigNumber amount, boolean add) {
    }

    private record LoadedEntries(Map<ResourceLocation, BigNumber> entries, ListTag unresolved,
                                 Set<ResourceLocation> unreadableAmounts) {
    }

    private record AvailableStack(AEKey key, long amount) {
    }

    static final class ReadSnapshot {
        private final DysonStorageCellInventory inventory;
        private final boolean usable;
        private final List<ExactEntry> entries;
        private final Map<ResourceLocation, BigNumber> amounts;

        private ReadSnapshot(DysonStorageCellInventory inventory, List<ExactEntry> entries) {
            this.inventory = inventory;
            usable = !inventory.networkSummary && !inventory.quarantined
                    && inventory.unreadableBatchIdentity == null;
            this.entries = List.copyOf(entries);
            Map<ResourceLocation, BigNumber> captured = new LinkedHashMap<>();
            entries.forEach(entry -> captured.put(entry.id(), entry.amount()));
            amounts = Map.copyOf(captured);
        }

        List<ExactEntry> entries() {
            return entries;
        }

        boolean usable() {
            return usable;
        }

        boolean belongsTo(DysonStorageCellInventory candidate) {
            return candidate == inventory;
        }

        boolean canExtract(ResourceLocation id, BigNumber amount) {
            return usable && canApplySingleExactTransfer(amounts, id, amount, true);
        }
    }

    public record ExactEntry(ResourceLocation id, BigNumber amount) {
        public ExactEntry {
            Objects.requireNonNull(id, "id");
            amount = Objects.requireNonNull(amount, "amount").deepCopy();
        }

        @Override
        public BigNumber amount() {
            return amount.deepCopy();
        }
    }
}
