package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import java.util.Iterator;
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

public final class OreProcessingOutputTransactions {
    public static final int MAX_PENDING = 1024;
    public static final int MAX_FINISHED = 1024;
    private final Map<UUID, Receipt> receipts = new LinkedHashMap<>();
    private final Set<UUID> protectedIds = new LinkedHashSet<>();
    private int pending;

    public Receipt get(UUID id) {
        return receipts.get(id);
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

    public boolean credit(Map<ResourceLocation, BigNumber> inventory, UUID id,
                          ResourceLocation item, BigNumber amount) {
        CraftingQuantity quantity = validAmount(amount);
        if (inventory == null || !validId(id) || !validItem(item) || quantity == null) return false;

        Receipt current = receipts.get(id);
        if (current != null) return matches(current, item, quantity);
        if (pending >= MAX_PENDING) return false;

        BigNumber stored = inventory.get(item);
        if (stored == null && inventory.containsKey(item)) return false;
        if (stored != null && stored.signum() < 0) return false;
        BigNumber previous = stored == null ? new BigNumber(0L) : stored.deepCopy();
        BigNumber credited = previous.deepCopy().add(quantity.toFluxValue());
        if (credited.signum() <= 0 || credited.compareTo(previous) < 0) return false;

        inventory.put(item, credited);
        receipts.put(id, new Receipt(id, item, quantity, State.APPLIED));
        pending++;
        return true;
    }

    public boolean complete(UUID id, ResourceLocation item, BigNumber amount) {
        CraftingQuantity quantity = validAmount(amount);
        if (!validId(id) || !validItem(item) || quantity == null) return false;

        Receipt current = receipts.get(id);
        if (current == null || !matches(current, item, quantity)) return false;
        if (current.state() == State.COMPLETED) return true;

        receipts.remove(id);
        receipts.put(id, new Receipt(id, item, quantity, State.COMPLETED));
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
            entry.putString("item", receipt.item().toString());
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

    public static OreProcessingOutputTransactions load(CompoundTag tag) {
        if (tag == null || tag.getAllKeys().size() != (tag.contains("protected") ? 3 : 2)
                || !tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != 1
                || !(tag.get("receipts") instanceof ListTag entries)
                || (!entries.isEmpty() && entries.getElementType() != Tag.TAG_COMPOUND)
                || entries.size() > MAX_PENDING + MAX_FINISHED + MAX_PENDING) {
            throw invalidJournal();
        }

        OreProcessingOutputTransactions result = new OreProcessingOutputTransactions();
        if (tag.contains("protected")) result.readProtected(tag.get("protected"));
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 4 || !entry.hasUUID("id")
                    || !entry.contains("item", Tag.TAG_STRING)
                    || !entry.contains("amount", Tag.TAG_COMPOUND)
                    || !entry.contains("state", Tag.TAG_STRING)) {
                throw invalidReceipt();
            }

            UUID id = entry.getUUID("id");
            String itemText = entry.getString("item");
            ResourceLocation item = ResourceLocation.tryParse(itemText);
            CompoundTag encoded = entry.getCompound("amount");
            CraftingQuantity amount = CraftingQuantity.from(BigNumberNbt.readStrict(encoded));
            State state = State.valueOf(entry.getString("state"));
            if (!validId(id) || !validItem(item) || !item.toString().equals(itemText)
                    || amount.signum() <= 0 || !amount.isWholeNumber()
                    || !encoded.equals(amount.toTag()) || result.receipts.containsKey(id)) {
                throw invalidReceipt();
            }

            result.receipts.put(id, new Receipt(id, item, amount, state));
            if (state == State.APPLIED) result.pending++;
        }
        if (result.pending > MAX_PENDING
                || result.unprotectedFinishedCount() > MAX_FINISHED) {
            throw invalidJournal();
        }
        return result;
    }

    private void trimFinished() {
        Iterator<Map.Entry<UUID, Receipt>> iterator = receipts.entrySet().iterator();
        int finished = unprotectedFinishedCount();
        while (finished > MAX_FINISHED && iterator.hasNext()) {
            Receipt receipt = iterator.next().getValue();
            if (receipt.state() == State.COMPLETED && !protectedIds.contains(receipt.id())) {
                iterator.remove();
                finished--;
            }
        }
    }

    private int unprotectedFinishedCount() {
        return (int) receipts.values().stream()
                .filter(receipt -> receipt.state() == State.COMPLETED && !protectedIds.contains(receipt.id())).count();
    }

    private void readProtected(Tag raw) {
        if (!(raw instanceof ListTag entries) || entries.size() > MAX_PENDING
                || entries.getElementType() != Tag.TAG_COMPOUND
                && !(entries.isEmpty() && entries.getElementType() == Tag.TAG_END)) throw invalidJournal();
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 1 || !entry.hasUUID("id")
                    || !validId(entry.getUUID("id")) || !protectedIds.add(entry.getUUID("id"))) {
                throw invalidReceipt();
            }
        }
    }

    private static boolean validId(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0L || id.getLeastSignificantBits() != 0L);
    }

    private static CraftingQuantity validAmount(BigNumber amount) {
        if (amount == null || amount.signum() <= 0) return null;
        CraftingQuantity quantity;
        try {
            quantity = CraftingQuantity.from(amount);
        } catch (RuntimeException invalid) {
            return null;
        }
        return quantity.isWholeNumber() ? quantity : null;
    }

    private static boolean validItem(ResourceLocation item) {
        return item != null && !item.getPath().isEmpty();
    }

    private static boolean matches(Receipt receipt, ResourceLocation item, CraftingQuantity amount) {
        return receipt.item().equals(item) && receipt.amount().equals(amount);
    }

    private static IllegalStateException invalidJournal() {
        return new IllegalStateException("Invalid ore processing output receipts");
    }

    private static IllegalStateException invalidReceipt() {
        return new IllegalStateException("Invalid or duplicate ore processing output receipt");
    }

    public enum State {
        APPLIED,
        COMPLETED
    }

    public record Receipt(UUID id, ResourceLocation item, CraftingQuantity amount, State state) {
        public Receipt {
            if (!validId(id) || !validItem(item) || amount == null || amount.signum() <= 0
                    || !amount.isWholeNumber() || state == null) {
                throw new IllegalArgumentException("invalid ore processing output receipt");
            }
        }
    }
}
