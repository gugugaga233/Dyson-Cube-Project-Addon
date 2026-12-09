package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * Addon-owned quantity ledger for planning results that cannot fit an AE2 primitive.
 * It deliberately exposes no AE2 storage interface and keeps reservations separate
 * from committed values until the transaction commits.
 */
public final class FluxQuantityLedger<K> implements BatchExecutionBackend<K> {
    private static final int SCHEMA = 1;
    private static final int MAX_RECEIPTS = 1024;
    private final Map<K, CraftingQuantity> amounts = new HashMap<>();
    private final Set<K> reservedKeys = new HashSet<>();
    private final Map<UUID, Receipt<K>> receipts = new LinkedHashMap<>();

    public synchronized CraftingQuantity amount(K key) {
        Objects.requireNonNull(key, "key");
        return amounts.getOrDefault(key, CraftingQuantity.zero());
    }

    public synchronized CraftingQuantity available(K key) {
        Objects.requireNonNull(key, "key");
        return reservedKeys.contains(key) ? CraftingQuantity.zero() : amount(key);
    }

    public synchronized Map<K, CraftingQuantity> snapshot() {
        return Map.copyOf(amounts);
    }

    public synchronized Set<UUID> pendingTransactionIds() {
        return receipts.entrySet().stream()
                .filter(entry -> entry.getValue().state() == ReceiptState.PREPARED)
                .map(Map.Entry::getKey)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public synchronized Optional<Receipt<K>> receipt(UUID transactionId) {
        return Optional.ofNullable(receipts.get(transactionId));
    }

    /**
     * Writes the exact Flux quantity and the transaction journal. The key codec is owned by
     * the caller because the planner is intentionally independent from AE2 and Minecraft key
     * types.
     */
    public synchronized CompoundTag toTag(Function<? super K, CompoundTag> keyWriter) {
        Objects.requireNonNull(keyWriter, "keyWriter");
        CompoundTag root = new CompoundTag();
        root.putInt("schema", SCHEMA);
        root.put("amounts", writeMap(amounts, keyWriter));
        ListTag transactionList = new ListTag();
        receipts.forEach((id, receipt) -> {
            CompoundTag transaction = new CompoundTag();
            transaction.putUUID("id", id);
            transaction.putString("state", receipt.state().name());
            transaction.put("inputDebits", writeMap(receipt.inputDebits(), keyWriter));
            transaction.put("finalOutputs", writeMap(receipt.finalOutputs(), keyWriter));
            transaction.put("after", writeMap(receipt.after(), keyWriter));
            transactionList.add(transaction);
        });
        root.put("transactions", transactionList);
        return root;
    }

    /** Loads exact values and leaves PREPARED transactions reserved for explicit recovery. */
    public synchronized void load(CompoundTag root, Function<CompoundTag, ? extends K> keyReader) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(keyReader, "keyReader");
        amounts.clear();
        reservedKeys.clear();
        receipts.clear();
        readMap(root.getList("amounts", Tag.TAG_COMPOUND), keyReader, amounts, false);
        ListTag transactions = root.getList("transactions", Tag.TAG_COMPOUND);
        for (int index = 0; index < transactions.size(); index++) {
            CompoundTag transaction = transactions.getCompound(index);
            if (!transaction.hasUUID("id")) continue;
            ReceiptState state;
            try {
                state = ReceiptState.valueOf(transaction.getString("state"));
            } catch (IllegalArgumentException failure) {
                continue;
            }
            Map<K, CraftingQuantity> inputDebits = readMap(
                    transaction.getList("inputDebits", Tag.TAG_COMPOUND), keyReader, false);
            Map<K, CraftingQuantity> finalOutputs = readMap(
                    transaction.getList("finalOutputs", Tag.TAG_COMPOUND), keyReader, false);
            Map<K, CraftingQuantity> after = readMap(
                    transaction.getList("after", Tag.TAG_COMPOUND), keyReader, true);
            Receipt<K> receipt = new Receipt<>(transaction.getUUID("id"), state,
                    inputDebits, finalOutputs, after);
            receipts.put(receipt.transactionId(), receipt);
            if (state == ReceiptState.PREPARED) reservedKeys.addAll(after.keySet());
        }
        trimReceipts();
    }

    public synchronized void recover(UUID transactionId, RecoveryAction action) {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(action, "action");
        Receipt<K> receipt = receipts.get(transactionId);
        if (receipt == null || receipt.state() != ReceiptState.PREPARED) {
            throw new IllegalStateException("transaction is not pending: " + transactionId);
        }
        if (action == RecoveryAction.COMMIT) commit(receipt);
        else rollback(receipt);
    }

    public synchronized void add(K key, CraftingQuantity value) {
        Objects.requireNonNull(key, "key");
        requireNonNegative(value, "value");
        if (reservedKeys.contains(key)) {
            throw new IllegalStateException("quantity is reserved by a prepared batch");
        }
        if (!value.isZero()) amounts.merge(key, value, CraftingQuantity::add);
    }

    @Override
    public synchronized Optional<PreparedBatch<K>> prepare(
            Map<K, CraftingQuantity> inputDebits,
            Map<K, CraftingQuantity> finalOutputs) {
        Objects.requireNonNull(inputDebits, "inputDebits");
        Objects.requireNonNull(finalOutputs, "finalOutputs");
        inputDebits.forEach((key, value) -> validateEntry(key, value, "input debit"));
        finalOutputs.forEach((key, value) -> validateEntry(key, value, "final output"));

        Set<K> affectedKeys = new HashSet<>(inputDebits.keySet());
        affectedKeys.addAll(finalOutputs.keySet());
        if (affectedKeys.stream().anyMatch(reservedKeys::contains)) return Optional.empty();
        for (Map.Entry<K, CraftingQuantity> entry : inputDebits.entrySet()) {
            if (amount(entry.getKey()).compareTo(entry.getValue()) < 0) {
                return Optional.empty();
            }
        }

        Map<K, CraftingQuantity> after = new HashMap<>();
        for (K key : affectedKeys) {
            CraftingQuantity next = amount(key);
            CraftingQuantity debit = inputDebits.getOrDefault(key, CraftingQuantity.zero());
            CraftingQuantity credit = finalOutputs.getOrDefault(key, CraftingQuantity.zero());
            if (!debit.isZero()) {
                next = next.subtract(debit);
            }
            if (!credit.isZero()) {
                next = next.add(credit);
            }
            after.put(key, next);
        }
        UUID transactionId = UUID.randomUUID();
        Receipt<K> receipt = new Receipt<>(transactionId, ReceiptState.PREPARED,
                Map.copyOf(inputDebits), Map.copyOf(finalOutputs), Map.copyOf(after));
        reservedKeys.addAll(affectedKeys);
        receipts.put(transactionId, receipt);
        trimReceipts();
        return Optional.of(new PreparedLedgerBatch(transactionId));
    }

    private void commit(Receipt<K> receipt) {
        receipt.after().forEach((key, value) -> {
            if (value.isZero()) amounts.remove(key);
            else amounts.put(key, value);
        });
        reservedKeys.removeAll(receipt.after().keySet());
        receipts.put(receipt.transactionId(), receipt.withState(ReceiptState.COMMITTED));
    }

    private void rollback(Receipt<K> receipt) {
        reservedKeys.removeAll(receipt.after().keySet());
        receipts.put(receipt.transactionId(), receipt.withState(ReceiptState.ROLLED_BACK));
    }

    private static <K> ListTag writeMap(Map<K, CraftingQuantity> values,
                                        Function<? super K, CompoundTag> keyWriter) {
        ListTag list = new ListTag();
        values.forEach((key, value) -> {
            CompoundTag entry = Objects.requireNonNull(keyWriter.apply(key), "encoded key").copy();
            entry.put("quantity", value.toTag());
            list.add(entry);
        });
        return list;
    }

    private static <K> Map<K, CraftingQuantity> readMap(ListTag list,
                                                        Function<CompoundTag, ? extends K> keyReader,
                                                        boolean keepZeroValues) {
        Map<K, CraftingQuantity> result = new LinkedHashMap<>();
        readMap(list, keyReader, result, keepZeroValues);
        return Map.copyOf(result);
    }

    private static <K> void readMap(ListTag list, Function<CompoundTag, ? extends K> keyReader,
                                    Map<K, CraftingQuantity> target, boolean keepZeroValues) {
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            if (!entry.contains("quantity", Tag.TAG_COMPOUND)) continue;
            K key = keyReader.apply(entry);
            if (key == null) continue;
            CraftingQuantity quantity;
            try {
                quantity = CraftingQuantity.fromTag(entry.getCompound("quantity"));
            } catch (RuntimeException failure) {
                continue;
            }
            if (keepZeroValues || !quantity.isZero()) target.put(key, quantity);
        }
    }

    private void trimReceipts() {
        while (receipts.size() > MAX_RECEIPTS) {
            UUID oldest = receipts.entrySet().stream()
                    .filter(entry -> entry.getValue().state() != ReceiptState.PREPARED)
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElse(null);
            if (oldest == null) return;
            receipts.remove(oldest);
        }
    }

    private static <K> void validateEntry(K key, CraftingQuantity value, String name) {
        Objects.requireNonNull(key, name + " key");
        requireNonNegative(value, name);
    }

    private static void requireNonNegative(CraftingQuantity value, String name) {
        Objects.requireNonNull(value, name);
        if (value.signum() < 0) throw new IllegalArgumentException(name + " must be non-negative");
    }

    private final class PreparedLedgerBatch implements PreparedBatch<K> {
        private final UUID transactionId;
        private boolean resolved;

        private PreparedLedgerBatch(UUID transactionId) {
            this.transactionId = transactionId;
        }

        @Override
        public void commit() {
            synchronized (FluxQuantityLedger.this) {
                requireUnresolved();
                Receipt<K> receipt = receipts.get(transactionId);
                if (receipt == null || receipt.state() != ReceiptState.PREPARED) {
                    throw new IllegalStateException("prepared ledger receipt is unavailable");
                }
                FluxQuantityLedger.this.commit(receipt);
                resolved = true;
            }
        }

        @Override
        public void rollback() {
            synchronized (FluxQuantityLedger.this) {
                requireUnresolved();
                Receipt<K> receipt = receipts.get(transactionId);
                if (receipt == null || receipt.state() != ReceiptState.PREPARED) {
                    throw new IllegalStateException("prepared ledger receipt is unavailable");
                }
                FluxQuantityLedger.this.rollback(receipt);
                resolved = true;
            }
        }

        private void requireUnresolved() {
            if (resolved) throw new IllegalStateException("prepared batch is already resolved");
        }
    }

    public enum RecoveryAction {
        COMMIT,
        ROLLBACK
    }

    public enum ReceiptState {
        PREPARED,
        COMMITTED,
        ROLLED_BACK
    }

    public record Receipt<K>(UUID transactionId, ReceiptState state,
                             Map<K, CraftingQuantity> inputDebits,
                             Map<K, CraftingQuantity> finalOutputs,
                             Map<K, CraftingQuantity> after) {
        public Receipt {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(state, "state");
            inputDebits = Map.copyOf(inputDebits);
            finalOutputs = Map.copyOf(finalOutputs);
            after = Map.copyOf(after);
        }

        private Receipt<K> withState(ReceiptState next) {
            return new Receipt<>(transactionId, next, inputDebits, finalOutputs, after);
        }
    }
}
