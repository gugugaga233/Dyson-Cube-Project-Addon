package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class OreProcessingParallelQuota {
    public static final String NBT_KEY = "processingParallelQuota";
    public static final int MAX_PENDING = 1024;
    public static final int MAX_FINISHED = 1024;
    private final Map<UUID, Receipt> pending = new LinkedHashMap<>();
    private final Map<UUID, Receipt> finished = new LinkedHashMap<>();
    private final Set<UUID> protectedIds = new LinkedHashSet<>();
    private UUID identity = UUID.randomUUID();
    private boolean hasPeriod;
    private long gameTime;
    private BigNumber used = new BigNumber(0);
    private BigNumber held = new BigNumber(0);
    private Tag unreadable;

    public UUID identity() {
        return unreadable == null ? identity : null;
    }

    public Receipt receipt(UUID id) {
        if (unreadable != null) return null;
        Receipt receipt = pending.get(id);
        return receipt == null ? finished.get(id) : receipt;
    }

    public List<Receipt> pending() {
        return unreadable == null ? List.copyOf(pending.values()) : List.of();
    }

    public boolean protect(UUID id) {
        if (unreadable != null || !validId(id)) return false;
        if (protectedIds.contains(id)) return true;
        if (protectedIds.size() >= MAX_PENDING) return false;
        return protectedIds.add(id);
    }

    public boolean release(UUID id) {
        if (unreadable != null || !validId(id)) return false;
        protectedIds.remove(id);
        trimFinished();
        return true;
    }

    public BigNumber remaining(long gameTime, BigNumber capacity) {
        if (unreadable != null || !wholeAmount(capacity, true) || backwards(gameTime)) {
            return new BigNumber(0);
        }
        BigNumber occupied = held.deepCopy();
        if (hasPeriod && this.gameTime == gameTime) occupied.add(used.deepCopy());
        if (capacity.compareTo(occupied) <= 0) return new BigNumber(0);
        return capacity.deepCopy().subtract(occupied);
    }

    public UUID reserve(long gameTime, BigNumber amount, BigNumber capacity, Runnable changed) {
        UUID id;
        do {
            id = UUID.randomUUID();
        } while (pending.containsKey(id) || finished.containsKey(id) || protectedIds.contains(id));
        return reserve(id, gameTime, amount, capacity, changed) ? id : null;
    }

    public boolean reserve(UUID id, long gameTime, BigNumber amount, BigNumber capacity, Runnable changed) {
        if (unreadable != null || !validId(id) || changed == null || !wholeAmount(amount, false)) return false;
        Receipt previous = pending.get(id);
        if (previous != null) {
            if (!previous.amount().equals(CraftingQuantity.from(amount))) return false;
            changed.run();
            return true;
        }
        if (finished.containsKey(id) || pending.size() >= MAX_PENDING
                || !accepts(gameTime, amount, capacity, changed)) return false;
        CraftingQuantity quantity = CraftingQuantity.from(amount);
        BigNumber updatedHeld = held.deepCopy().add(quantity.toFluxValue());
        advance(gameTime);
        pending.put(id, new Receipt(id, quantity, Phase.PENDING));
        held = updatedHeld;
        changed.run();
        return true;
    }

    public boolean consumeAutomatic(long gameTime, BigNumber amount, BigNumber capacity, Runnable changed) {
        if (!accepts(gameTime, amount, capacity, changed)) return false;
        BigNumber updatedUsed = hasPeriod && this.gameTime == gameTime ? used.deepCopy() : new BigNumber(0);
        updatedUsed.add(amount.deepCopy());
        advance(gameTime);
        used = updatedUsed;
        changed.run();
        return true;
    }

    public boolean complete(UUID id, long gameTime, Runnable changed) {
        if (unreadable != null || !validId(id) || changed == null) return false;
        Receipt previous = finished.get(id);
        if (previous != null) return retry(previous, Phase.COMPLETED, changed);
        Receipt receipt = pending.get(id);
        if (receipt == null || backwards(gameTime)) return false;
        BigNumber updatedUsed = hasPeriod && this.gameTime == gameTime ? used.deepCopy() : new BigNumber(0);
        updatedUsed.add(receipt.amount().toFluxValue());
        advance(gameTime);
        used = updatedUsed;
        settle(receipt, Phase.COMPLETED, changed);
        return true;
    }

    public boolean refund(UUID id, Runnable changed) {
        if (unreadable != null || !validId(id) || changed == null) return false;
        Receipt previous = finished.get(id);
        if (previous != null) return retry(previous, Phase.REFUNDED, changed);
        Receipt receipt = pending.get(id);
        if (receipt == null) return false;
        settle(receipt, Phase.REFUNDED, changed);
        return true;
    }

    public void write(CompoundTag owner) {
        if (unreadable != null) {
            owner.put(NBT_KEY, unreadable.copy());
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1);
        tag.putUUID("identity", identity);
        tag.putBoolean("hasPeriod", hasPeriod);
        tag.putLong("gameTime", gameTime);
        tag.put("used", used.toTag());
        tag.put("pending", encode(pending));
        tag.put("finished", encode(finished));
        if (!protectedIds.isEmpty()) {
            ListTag protectedEntries = new ListTag();
            for (UUID id : protectedIds) {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("id", id);
                protectedEntries.add(entry);
            }
            tag.put("protected", protectedEntries);
        }
        owner.put(NBT_KEY, tag);
    }

    public static OreProcessingParallelQuota read(CompoundTag owner) {
        var result = new OreProcessingParallelQuota();
        Tag raw = owner.get(NBT_KEY);
        if (raw == null) return result;
        try {
            if (!(raw instanceof CompoundTag tag)
                    || tag.getAllKeys().size() != (tag.contains("protected") ? 8 : 7)
                    || !tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != 1
                    || !tag.hasUUID("identity") || !tag.contains("hasPeriod", Tag.TAG_BYTE)
                    || tag.getByte("hasPeriod") < 0 || tag.getByte("hasPeriod") > 1
                    || !tag.contains("gameTime", Tag.TAG_LONG)) throw invalid();
            result.identity = tag.getUUID("identity");
            if (!validId(result.identity)) throw invalid();
            if (tag.contains("protected")) result.readProtected(tag.get("protected"));
            result.hasPeriod = tag.getBoolean("hasPeriod");
            result.gameTime = tag.getLong("gameTime");
            result.used = readAmount(tag.get("used"), true).toFluxValue();
            result.decode(tag.get("pending"), true);
            result.decode(tag.get("finished"), false);
            if (result.unprotectedFinishedCount() > MAX_FINISHED) throw invalid();
            if (!result.hasPeriod && (result.gameTime != 0L || !result.used.isZero()
                    || !result.pending.isEmpty() || !result.finished.isEmpty())) throw invalid();
            result.recalculateHeld();
        } catch (RuntimeException malformed) {
            result.pending.clear();
            result.finished.clear();
            result.protectedIds.clear();
            result.unreadable = raw.copy();
        }
        return result;
    }

    private boolean accepts(long gameTime, BigNumber amount, BigNumber capacity, Runnable changed) {
        return unreadable == null && changed != null && wholeAmount(amount, false)
                && amount.compareTo(remaining(gameTime, capacity)) <= 0;
    }

    private boolean backwards(long gameTime) {
        return hasPeriod && gameTime < this.gameTime;
    }

    private void advance(long gameTime) {
        if (!hasPeriod || this.gameTime != gameTime) {
            hasPeriod = true;
            this.gameTime = gameTime;
            used = new BigNumber(0);
        }
    }

    private void settle(Receipt receipt, Phase phase, Runnable changed) {
        pending.remove(receipt.id());
        recalculateHeld();
        finished.put(receipt.id(), new Receipt(receipt.id(), receipt.amount(), phase));
        trimFinished();
        changed.run();
    }

    private void trimFinished() {
        int unprotected = unprotectedFinishedCount();
        var iterator = finished.keySet().iterator();
        while (unprotected > MAX_FINISHED && iterator.hasNext()) {
            if (!protectedIds.contains(iterator.next())) {
                iterator.remove();
                unprotected--;
            }
        }
    }

    private int unprotectedFinishedCount() {
        return (int) finished.keySet().stream().filter(id -> !protectedIds.contains(id)).count();
    }

    private void readProtected(Tag raw) {
        if (!(raw instanceof ListTag entries) || entries.size() > MAX_PENDING
                || entries.getElementType() != Tag.TAG_COMPOUND
                && !(entries.isEmpty() && entries.getElementType() == Tag.TAG_END)) throw invalid();
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 1 || !entry.hasUUID("id")
                    || !validId(entry.getUUID("id")) || !protectedIds.add(entry.getUUID("id"))) throw invalid();
        }
    }

    private static boolean validId(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0L || id.getLeastSignificantBits() != 0L);
    }

    private static boolean retry(Receipt receipt, Phase phase, Runnable changed) {
        if (receipt.phase() != phase) return false;
        changed.run();
        return true;
    }

    private void recalculateHeld() {
        BigNumber total = new BigNumber(0);
        for (Receipt receipt : pending.values()) total.add(receipt.amount().toFluxValue());
        held = total;
    }

    private static ListTag encode(Map<UUID, Receipt> receipts) {
        ListTag entries = new ListTag();
        for (Receipt receipt : receipts.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", receipt.id());
            entry.put("amount", receipt.amount().toTag());
            entry.putString("phase", receipt.phase().name());
            entries.add(entry);
        }
        return entries;
    }

    private void decode(Tag raw, boolean pendingEntries) {
        if (!(raw instanceof ListTag entries) || !entries.isEmpty() && entries.getElementType() != Tag.TAG_COMPOUND
                || entries.size() > (pendingEntries ? MAX_PENDING : MAX_FINISHED + MAX_PENDING)) throw invalid();
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 3 || !entry.hasUUID("id")
                    || !entry.contains("phase", Tag.TAG_STRING)) throw invalid();
            UUID id = entry.getUUID("id");
            CraftingQuantity amount = readAmount(entry.get("amount"), false);
            Phase phase = Phase.valueOf(entry.getString("phase"));
            if (!validId(id) || (phase == Phase.PENDING) != pendingEntries
                    || pending.containsKey(id) || finished.containsKey(id)) {
                throw invalid();
            }
            (pendingEntries ? pending : finished).put(id, new Receipt(id, amount, phase));
        }
    }

    private static CraftingQuantity readAmount(Tag raw, boolean allowZero) {
        BigNumber amount = BigNumberNbt.readStrict(raw);
        if (!wholeAmount(amount, allowZero)) throw invalid();
        return CraftingQuantity.from(amount);
    }

    private static boolean wholeAmount(BigNumber amount, boolean allowZero) {
        return amount != null && (allowZero ? amount.signum() >= 0 : amount.signum() > 0)
                && CraftingQuantity.from(amount).isWholeNumber();
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("Invalid ore processing parallel quota");
    }

    public enum Phase { PENDING, COMPLETED, REFUNDED }

    public record Receipt(UUID id, CraftingQuantity amount, Phase phase) {
        public Receipt {
            if (!validId(id)) throw invalid();
        }
    }
}
