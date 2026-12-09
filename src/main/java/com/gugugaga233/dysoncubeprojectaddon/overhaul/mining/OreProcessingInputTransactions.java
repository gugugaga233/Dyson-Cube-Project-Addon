package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class OreProcessingInputTransactions {
    public static final int MAX_PENDING = 1024;
    public static final int MAX_FINISHED = 1024;
    private final Map<UUID, Receipt> receipts = new LinkedHashMap<>();
    private final Set<UUID> protectedIds = new LinkedHashSet<>();
    private final boolean wholeAmountsOnly;
    private int pending;

    public OreProcessingInputTransactions() {
        this(true);
    }

    OreProcessingInputTransactions(boolean wholeAmountsOnly) {
        this.wholeAmountsOnly = wholeAmountsOnly;
    }

    public Receipt get(UUID transactionId) {
        return receipts.get(transactionId);
    }

    public boolean protect(UUID id) {
        if (!validId(id)) return false;
        if (protectedIds.contains(id)) return true;
        if (protectedIds.size() >= MAX_PENDING) return false;
        return protectedIds.add(id);
    }

    public boolean release(UUID id) {
        if (!validId(id)) return false;
        protectedIds.remove(id);
        trimFinished();
        return true;
    }

    public boolean apply(Map<ResourceLocation, BigNumber> inventory, UUID transactionId,
                         ResourceLocation input, BigNumber amount, Action action) {
        if (!validId(transactionId) || input == null || input.getPath().isEmpty()
                || amount == null || amount.signum() <= 0 || action == null) return false;
        CraftingQuantity quantity = CraftingQuantity.from(amount);
        if (wholeAmountsOnly && !quantity.isWholeNumber()) return false;
        Receipt current = receipts.get(transactionId);
        if (current != null && (!current.input().equals(input)
                || !current.amount().equals(quantity))) return false;
        if (action == Action.DEBIT) {
            if (current != null) return current.state() != State.REFUNDED;
            if (pending >= MAX_PENDING) return false;
            BigNumber available = inventory.get(input);
            if (available == null || available.compareTo(amount) < 0) return false;
            BigNumber remaining = available.deepCopy().subtract(amount.deepCopy());
            if (remaining.signum() < 0 || remaining.compareTo(available) > 0) return false;
            replace(inventory, input, remaining);
            receipts.put(transactionId, new Receipt(transactionId, input, quantity, State.DEBITED));
            pending++;
            return true;
        }
        if (current == null) return false;
        State target = action == Action.REFUND ? State.REFUNDED : State.COMPLETED;
        if (current.state() == target) return true;
        if (current.state() != State.DEBITED) return false;
        if (action == Action.REFUND) {
            BigNumber available = inventory.getOrDefault(input, new BigNumber(0));
            BigNumber restored = available.deepCopy().add(amount.deepCopy());
            if (restored.compareTo(available) < 0) return false;
            replace(inventory, input, restored);
        }
        receipts.remove(transactionId);
        receipts.put(transactionId, new Receipt(transactionId, input, quantity, target));
        pending--;
        trimFinished();
        return true;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1);
        ListTag entries = new ListTag();
        receipts.values().forEach(receipt -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", receipt.id());
            entry.putString("input", receipt.input().toString());
            entry.put("amount", receipt.amount().toTag());
            entry.putString("state", receipt.state().name());
            entries.add(entry);
        });
        tag.put("receipts", entries);
        if (!protectedIds.isEmpty()) {
            ListTag protectedEntries = new ListTag();
            for (UUID id : protectedIds) {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("id", id);
                protectedEntries.add(entry);
            }
            tag.put("protected", protectedEntries);
        }
        return tag;
    }

    public static OreProcessingInputTransactions load(CompoundTag tag) {
        return load(tag, true);
    }

    static OreProcessingInputTransactions load(CompoundTag tag, boolean wholeAmountsOnly) {
        OreProcessingInputTransactions result = new OreProcessingInputTransactions(wholeAmountsOnly);
        if (!tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != 1
                || tag.getAllKeys().size() != (tag.contains("protected") ? 3 : 2)
                || !(tag.get("receipts") instanceof ListTag entries)
                || (!entries.isEmpty() && entries.getElementType() != Tag.TAG_COMPOUND)
                || entries.size() > MAX_PENDING + MAX_FINISHED + MAX_PENDING) {
            throw new IllegalStateException("Invalid ore processing input receipts");
        }
        if (tag.contains("protected")) result.readProtected(tag.get("protected"));
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 4 || !entry.hasUUID("id")
                    || !entry.contains("input", Tag.TAG_STRING)
                    || !entry.contains("amount", Tag.TAG_COMPOUND)
                    || !entry.contains("state", Tag.TAG_STRING)) {
                throw new IllegalStateException("Invalid ore processing input receipt");
            }
            UUID transactionId = entry.getUUID("id");
            ResourceLocation input = ResourceLocation.tryParse(entry.getString("input"));
            CompoundTag encoded = entry.getCompound("amount");
            CraftingQuantity amount = CraftingQuantity.fromTag(encoded);
            State state = State.valueOf(entry.getString("state"));
            if (!validId(transactionId) || input == null || input.getPath().isEmpty()
                    || !input.toString().equals(entry.getString("input"))
                    || amount.isZero() || wholeAmountsOnly && !amount.isWholeNumber() || !encoded.equals(amount.toTag())
                    || result.receipts.containsKey(transactionId)) {
                throw new IllegalStateException("Invalid or duplicate ore processing input receipt");
            }
            result.receipts.put(transactionId, new Receipt(transactionId, input, amount, state));
            if (state == State.DEBITED) result.pending++;
        }
        if (result.pending > MAX_PENDING || result.unprotectedFinishedCount() > MAX_FINISHED) {
            throw new IllegalStateException("Ore processing input receipt limit exceeded");
        }
        return result;
    }

    private void trimFinished() {
        int finished = unprotectedFinishedCount();
        var iterator = receipts.values().iterator();
        while (finished > MAX_FINISHED && iterator.hasNext()) {
            Receipt receipt = iterator.next();
            if (receipt.state() != State.DEBITED && !protectedIds.contains(receipt.id())) {
                iterator.remove();
                finished--;
            }
        }
    }

    private int unprotectedFinishedCount() {
        return (int) receipts.values().stream()
                .filter(receipt -> receipt.state() != State.DEBITED && !protectedIds.contains(receipt.id())).count();
    }

    private void readProtected(Tag raw) {
        if (!(raw instanceof ListTag entries) || entries.size() > MAX_PENDING
                || entries.getElementType() != Tag.TAG_COMPOUND
                && !(entries.isEmpty() && entries.getElementType() == Tag.TAG_END)) {
            throw new IllegalStateException("Invalid protected ore processing input receipts");
        }
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 1 || !entry.hasUUID("id")
                    || !validId(entry.getUUID("id")) || !protectedIds.add(entry.getUUID("id"))) {
                throw new IllegalStateException("Invalid or duplicate protected ore processing input receipt");
            }
        }
    }

    private static boolean validId(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0L || id.getLeastSignificantBits() != 0L);
    }

    private static void replace(Map<ResourceLocation, BigNumber> inventory,
                                ResourceLocation input, BigNumber amount) {
        if (amount.isZero()) inventory.remove(input);
        else inventory.put(input, amount);
    }

    public enum Action { DEBIT, REFUND, COMPLETE }

    public enum State { DEBITED, REFUNDED, COMPLETED }

    public record Receipt(UUID id, ResourceLocation input, CraftingQuantity amount, State state) {
        public Receipt {
            if (!validId(id)) throw new IllegalArgumentException("invalid ore processing input receipt id");
        }
    }
}
