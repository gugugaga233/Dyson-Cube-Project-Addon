package com.gugugaga233.dysoncubeprojectaddon.world;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** Server-level journal for addon-owned large crafting transactions. */
public final class DysonCraftingTransactionSavedData extends SavedData {
    private static final String ID = "dyson_crafting_transactions_addon";
    private static final int SCHEMA = 2;
    private static final int MAX_TRANSACTIONS = 1024;
    private final Map<UUID, Transaction> transactions = new LinkedHashMap<>();

    public static DysonCraftingTransactionSavedData get(Level level) {
        if (level == null || level.getServer() == null) return null;
        ServerLevel overworld = level.getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) return null;
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(DysonCraftingTransactionSavedData::new,
                        DysonCraftingTransactionSavedData::load), ID);
    }

    public synchronized UUID prepare(String dimension, long position, int cellSlot,
                                      ResourceLocation output,
                                      CraftingQuantity outputAmount,
                                      Map<ResourceLocation, CraftingQuantity> inputDebits,
                                      Map<ResourceLocation, CraftingQuantity> finalOutputs) {
        if (dimension == null || dimension.isBlank() || output == null || outputAmount == null
                || outputAmount.signum() <= 0 || cellSlot < 0 || cellSlot >= 10) {
            throw new IllegalArgumentException("invalid Dyson crafting transaction target");
        }
        UUID id = UUID.randomUUID();
        transactions.put(id, new Transaction(id, State.PREPARED, dimension, position, cellSlot,
                output, outputAmount, inputDebits, finalOutputs));
        trim();
        setDirty();
        return id;
    }

    public synchronized void resolve(UUID id, State state) {
        Transaction current = transactions.get(id);
        if (state != State.COMMITTED && state != State.ROLLED_BACK) {
            throw new IllegalArgumentException("prepared transaction requires a terminal state");
        }
        advance(id, state);
    }

    public synchronized void markExternalDebited(UUID id) {
        advance(id, State.EXTERNAL_DEBITED);
    }

    public synchronized void markTargetApplied(UUID id) {
        advance(id, State.TARGET_APPLIED);
    }

    public synchronized List<Transaction> pending() {
        return transactions.values().stream()
                .filter(transaction -> transaction.state().pending())
                .toList();
    }

    private void advance(UUID id, State next) {
        Transaction current = transactions.get(id);
        if (current == null) {
            throw new IllegalStateException("crafting transaction is not pending: " + id);
        }
        if (current.state() == next) return;
        if (!canAdvance(current.state(), next)) {
            throw new IllegalStateException("invalid crafting transaction transition: "
                    + current.state() + " -> " + next);
        }
        transactions.put(id, current.withState(next));
        setDirty();
    }

    private static boolean canAdvance(State current, State next) {
        return switch (current) {
            case PREPARED -> next == State.EXTERNAL_DEBITED
                    || next == State.TARGET_APPLIED
                    || next == State.COMMITTED || next == State.ROLLED_BACK;
            case EXTERNAL_DEBITED -> next == State.TARGET_APPLIED
                    || next == State.ROLLED_BACK;
            case TARGET_APPLIED -> next == State.COMMITTED;
            case COMMITTED, ROLLED_BACK -> false;
        };
    }

    public synchronized Transaction get(UUID id) {
        return transactions.get(id);
    }

    public static DysonCraftingTransactionSavedData load(CompoundTag tag,
                                                         HolderLookup.Provider provider) {
        DysonCraftingTransactionSavedData data = new DysonCraftingTransactionSavedData();
        ListTag list = tag.getList("transactions", Tag.TAG_COMPOUND);
        for (int index = 0; index < Math.min(list.size(), MAX_TRANSACTIONS); index++) {
            CompoundTag entry = list.getCompound(index);
            if (!entry.hasUUID("id")) continue;
            ResourceLocation output = ResourceLocation.tryParse(entry.getString("output"));
            if (output == null || !entry.contains("outputAmount", Tag.TAG_COMPOUND)) continue;
            State state;
            try {
                state = State.valueOf(entry.getString("state"));
            } catch (IllegalArgumentException failure) {
                continue;
            }
            int slot = entry.getInt("cellSlot");
            if (slot < 0 || slot >= 10) continue;
            data.transactions.put(entry.getUUID("id"), new Transaction(
                    entry.getUUID("id"), state, entry.getString("dimension"),
                    entry.getLong("position"), slot, output,
                    CraftingQuantity.fromTag(entry.getCompound("outputAmount")),
                    readAmounts(entry.getList("inputDebits", Tag.TAG_COMPOUND)),
                    readAmounts(entry.getList("finalOutputs", Tag.TAG_COMPOUND))));
        }
        return data;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putInt("schema", SCHEMA);
        ListTag list = new ListTag();
        transactions.values().forEach(transaction -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", transaction.id());
            entry.putString("state", transaction.state().name());
            entry.putString("dimension", transaction.dimension());
            entry.putLong("position", transaction.position());
            entry.putInt("cellSlot", transaction.cellSlot());
            entry.putString("output", transaction.output().toString());
            entry.put("outputAmount", transaction.outputAmount().toTag());
            entry.put("inputDebits", writeAmounts(transaction.inputDebits()));
            entry.put("finalOutputs", writeAmounts(transaction.finalOutputs()));
            list.add(entry);
        });
        tag.put("transactions", list);
        return tag;
    }

    private void trim() {
        while (transactions.size() > MAX_TRANSACTIONS) {
            UUID candidate = transactions.entrySet().stream()
                    .filter(entry -> !entry.getValue().state().pending())
                    .map(Map.Entry::getKey).findFirst().orElse(null);
            if (candidate == null) return;
            transactions.remove(candidate);
        }
    }

    private static ListTag writeAmounts(Map<ResourceLocation, CraftingQuantity> values) {
        ListTag list = new ListTag();
        values.forEach((id, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.put("amount", amount.toTag());
            list.add(entry);
        });
        return list;
    }

    private static Map<ResourceLocation, CraftingQuantity> readAmounts(ListTag list) {
        Map<ResourceLocation, CraftingQuantity> result = new LinkedHashMap<>();
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            if (id == null || !entry.contains("amount", Tag.TAG_COMPOUND)) continue;
            try {
                result.put(id, CraftingQuantity.fromTag(entry.getCompound("amount")));
            } catch (RuntimeException ignored) {
            }
        }
        return Map.copyOf(result);
    }

    public enum State {
        PREPARED,
        EXTERNAL_DEBITED,
        TARGET_APPLIED,
        COMMITTED,
        ROLLED_BACK;

        public boolean pending() {
            return this != COMMITTED && this != ROLLED_BACK;
        }
    }

    public record Transaction(UUID id, State state, String dimension, long position, int cellSlot,
                              ResourceLocation output, CraftingQuantity outputAmount,
                              Map<ResourceLocation, CraftingQuantity> inputDebits,
                              Map<ResourceLocation, CraftingQuantity> finalOutputs) {
        public Transaction {
            inputDebits = Map.copyOf(inputDebits);
            finalOutputs = Map.copyOf(finalOutputs);
        }

        private Transaction withState(State next) {
            return new Transaction(id, next, dimension, position, cellSlot, output, outputAmount,
                    inputDebits, finalOutputs);
        }
    }
}
