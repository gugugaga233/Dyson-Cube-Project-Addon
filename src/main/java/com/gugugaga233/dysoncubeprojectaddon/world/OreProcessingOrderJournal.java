package com.gugugaga233.dysoncubeprojectaddon.world;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class OreProcessingOrderJournal extends SavedData {
    public static final int MAX_PENDING = 1024;
    public static final int MAX_FINISHED = 1024;
    public static final int MAX_PROTECTED = 1024;

    private static final String DATA_ID = "dyson_ore_processing_order_journal";
    private static final int SCHEMA = 1;
    private static final int MAX_ORDERS = MAX_PENDING + MAX_FINISHED + MAX_PROTECTED;
    private static final int MAX_RESOURCE_ID_LENGTH = 4096;
    private static final int MAX_LOCATOR_LENGTH = 256;
    private static final Set<String> ORDER_FIELDS = Set.of(
            "id", "owner", "terminal", "machineDimension", "machinePosition", "parallelAccount",
            "hubDimension", "hubPosition", "inputIdentity", "recipe", "input", "output",
            "operations", "inputAmount", "energyAmount", "outputAmount", "remainingOutput",
            "inputTransaction", "energyReservation", "parallelReservation", "stage",
            "deliveryOperation", "inFlight", "inputSettled", "energySettled", "parallelSettled",
            "hubAccount");

    private final Map<UUID, Order> orders = new LinkedHashMap<>();
    private final Map<UUID, ReceiptProtection> protections = new LinkedHashMap<>();
    private CompoundTag unreadable;

    public static OreProcessingOrderJournal get(ServerLevel level) {
        Objects.requireNonNull(level, "level");
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(OreProcessingOrderJournal::new, OreProcessingOrderJournal::load), DATA_ID);
    }

    public synchronized boolean isWritable() {
        return unreadable == null;
    }

    public synchronized Order get(UUID id) {
        return unreadable == null && id != null ? orders.get(id) : null;
    }

    public synchronized List<Order> pending(UUID owner, UUID terminal) {
        if (unreadable != null || owner == null || terminal == null) return List.of();
        return orders.values().stream().filter(order -> order.owner().equals(owner)
                && order.terminal().equals(terminal) && order.stage().pending()).toList();
    }

    public synchronized List<Order> protectedOrders(UUID owner, UUID terminal) {
        if (unreadable != null || owner == null || terminal == null) return List.of();
        return orders.values().stream().filter(order -> order.owner().equals(owner)
                && order.terminal().equals(terminal) && protections.containsKey(order.id())).toList();
    }

    public synchronized ReceiptProtection protection(UUID id) {
        return unreadable == null ? protections.get(id) : null;
    }

    public synchronized void protectSources(UUID id) {
        requireWritable();
        Order order = requireOrder(id);
        if (order.stage() != Stage.ACQUIRING && order.stage() != Stage.COMMITTING
                && order.stage() != Stage.REFUNDING) throw invalidTransition(order.stage(), Stage.ACQUIRING);
        ReceiptProtection current = protections.get(id);
        ReceiptProtection updated = new ReceiptProtection(!order.inputSettled() || current != null && current.input(),
                !order.energySettled() || current != null && current.energy(),
                !order.parallelSettled() || current != null && current.parallel(), current == null ? null : current.output());
        if (!updated.empty()) {
            requireProtectionCapacity(id);
            protections.put(id, updated);
        } else protections.remove(id);
        setDirty();
    }

    public synchronized void releaseProtection(UUID id, String account) {
        requireWritable();
        Order order = requireOrder(id);
        ReceiptProtection current = protections.get(id);
        if (current == null) return;
        ReceiptProtection updated = switch (account) {
            case "input" -> {
                if (!order.inputSettled()) throw new IllegalStateException("input is not confirmed");
                yield new ReceiptProtection(false, current.energy(), current.parallel(), current.output());
            }
            case "energy" -> {
                if (!order.energySettled()) throw new IllegalStateException("energy is not confirmed");
                yield new ReceiptProtection(current.input(), false, current.parallel(), current.output());
            }
            case "parallel" -> {
                if (!order.parallelSettled()) throw new IllegalStateException("parallel is not confirmed");
                yield new ReceiptProtection(current.input(), current.energy(), false, current.output());
            }
            case "output" -> {
                if (order.inFlight() != null) throw new IllegalStateException("output is not acknowledged");
                yield new ReceiptProtection(current.input(), current.energy(), current.parallel(), null);
            }
            default -> throw new IllegalArgumentException("unknown protected account");
        };
        if (updated.empty()) protections.remove(id); else protections.put(id, updated);
        store(order);
    }

    public synchronized Order prepare(Order order) {
        requireWritable();
        Objects.requireNonNull(order, "order");
        if (order.stage() != Stage.PREPARED || order.deliveryOperation() != 0L || order.inFlight() != null
                || !order.remainingOutput().equals(order.outputAmount())
                || order.inputSettled() || order.energySettled() || order.parallelSettled()) {
            throw new IllegalArgumentException("new orders must be unsettled PREPARED orders");
        }
        Order existing = orders.get(order.id());
        if (existing != null) {
            if (!existing.stage().pending() || !sameRequest(existing, order)) {
                throw new IllegalArgumentException("order ID already belongs to another or finished order");
            }
            setDirty();
            return existing;
        }
        if (pendingCount() >= MAX_PENDING) throw new IllegalStateException("too many pending ore processing orders");
        orders.put(order.id(), order);
        setDirty();
        return order;
    }

    public synchronized Order transition(UUID id, Stage next) {
        requireWritable();
        Objects.requireNonNull(next, "next");
        Order current = requireOrder(id);
        if (current.stage() == next) {
            if (!current.stage().pending()) throw invalidTransition(current.stage(), next);
            setDirty();
            return current;
        }
        if (!allows(current.stage(), next)) throw invalidTransition(current.stage(), next);
        if (next == Stage.MANUALLY_RESOLVED && protections.containsKey(id)) {
            throw new IllegalStateException("protected receipts must be settled before manual resolution");
        }
        if (next == Stage.OUTPUT_PENDING && !allSettled(current)) {
            throw new IllegalStateException("all source accounts must be settled before output");
        }
        if (next == Stage.REFUNDED && !allSettled(current)) {
            throw new IllegalStateException("all source accounts must be settled before refund completion");
        }
        Transfer transfer = next == Stage.MANUALLY_RESOLVED ? null : current.inFlight();
        Order updated = copy(current, next, current.remainingOutput(), current.deliveryOperation(), transfer,
                current.inputSettled(), current.energySettled(), current.parallelSettled());
        store(updated);
        return updated;
    }

    public synchronized Order confirmSettlement(UUID id, String account) {
        requireWritable();
        Order current = requireOrder(id);
        if (current.stage() != Stage.COMMITTING && current.stage() != Stage.REFUNDING) {
            throw new IllegalStateException("account settlement is only valid while committing or refunding");
        }
        Order updated = switch (Objects.requireNonNull(account, "account")) {
            case "input" -> copy(current, current.stage(), current.remainingOutput(), current.deliveryOperation(),
                    current.inFlight(), true, current.energySettled(), current.parallelSettled());
            case "energy" -> copy(current, current.stage(), current.remainingOutput(), current.deliveryOperation(),
                    current.inFlight(), current.inputSettled(), true, current.parallelSettled());
            case "parallel" -> copy(current, current.stage(), current.remainingOutput(), current.deliveryOperation(),
                    current.inFlight(), current.inputSettled(), current.energySettled(), true);
            default -> throw new IllegalArgumentException("account must be input, energy, or parallel");
        };
        orders.put(id, updated);
        setDirty();
        return updated;
    }

    public synchronized Order startOutput(UUID id, String locator, ResourceLocation item,
                                          CraftingQuantity amount, boolean exact) {
        requireWritable();
        Order current = requireOrder(id);
        if (current.stage() != Stage.OUTPUT_PENDING || current.inFlight() != null) {
            throw new IllegalStateException("order is not ready to start an output transfer");
        }
        ReceiptProtection protection = protections.get(id);
        if (protection != null && protection.output() != null) {
            throw new IllegalStateException("previous output protection has not been released");
        }
        if (current.deliveryOperation() == Long.MAX_VALUE) {
            throw new IllegalStateException("output operation counter is exhausted");
        }
        requireQuantity(amount, false, "transfer amount");
        if (amount.compareTo(current.remainingOutput()) > 0) {
            throw new IllegalArgumentException("transfer amount exceeds remaining output");
        }
        UUID transferId = transferId(current.id(), current.deliveryOperation());
        Transfer transfer = new Transfer(transferId, locator, item, amount, exact, false,
                CraftingQuantity.zero());
        if (exact) {
            ReceiptProtection currentProtection = protections.getOrDefault(id,
                    new ReceiptProtection(false, false, false, null));
            requireProtectionCapacity(id);
            protections.put(id, new ReceiptProtection(currentProtection.input(), currentProtection.energy(),
                    currentProtection.parallel(), transfer));
        }
        Order updated = copy(current, current.stage(), current.remainingOutput(), current.deliveryOperation(),
                transfer, current.inputSettled(), current.energySettled(), current.parallelSettled());
        orders.put(id, updated);
        setDirty();
        return updated;
    }

    public synchronized Order settleOutput(UUID id, CraftingQuantity accepted) {
        requireWritable();
        Order current = requireOrder(id);
        Transfer transfer = current.inFlight();
        if (current.stage() != Stage.OUTPUT_PENDING || transfer == null) {
            throw new IllegalStateException("order has no output transfer to settle");
        }
        requireQuantity(accepted, true, "accepted amount");
        if (accepted.compareTo(transfer.amount()) > 0
                || transfer.exact() && !accepted.isZero() && !accepted.equals(transfer.amount())) {
            throw new IllegalArgumentException("invalid accepted output amount");
        }
        if (transfer.settled()) {
            if (!transfer.accepted().equals(accepted)) {
                throw new IllegalArgumentException("output transfer already settled with another amount");
            }
            setDirty();
            return current;
        }
        if (!transfer.exact() && !accepted.isZero()
                && current.remainingOutput().subtract(accepted).compareTo(current.remainingOutput()) >= 0) {
            throw new IllegalArgumentException("accepted amount does not advance the remaining Flux quantity");
        }
        Transfer settled = new Transfer(transfer.id(), transfer.locator(), transfer.item(), transfer.amount(),
                transfer.exact(), true, accepted);
        Order updated = copy(current, current.stage(), current.remainingOutput(), current.deliveryOperation(),
                settled, current.inputSettled(), current.energySettled(), current.parallelSettled());
        ReceiptProtection protection = protections.get(id);
        if (transfer.exact() && protection != null) {
            protections.put(id, new ReceiptProtection(protection.input(), protection.energy(), protection.parallel(), settled));
        }
        orders.put(id, updated);
        setDirty();
        return updated;
    }

    public synchronized Order acknowledgeOutput(UUID id) {
        requireWritable();
        Order current = requireOrder(id);
        Transfer transfer = current.inFlight();
        if (transfer == null) {
            throw new IllegalStateException("only a settled output transfer can be acknowledged");
        }
        return acknowledgeOutput(id, transfer.id());
    }

    public synchronized Order acknowledgeOutput(UUID id, UUID expectedTransferId) {
        requireWritable();
        Order current = requireOrder(id);
        Transfer transfer = current.inFlight();
        if (current.stage() != Stage.OUTPUT_PENDING || transfer == null || !transfer.settled()) {
            throw new IllegalStateException("only a settled output transfer can be acknowledged");
        }
        if (expectedTransferId == null || !transfer.id().equals(expectedTransferId)) {
            throw new IllegalArgumentException("output transfer ID does not match the active transfer");
        }
        CraftingQuantity remaining = current.remainingOutput().subtract(transfer.accepted());
        long nextOperation = Math.addExact(current.deliveryOperation(), 1L);
        Stage next = remaining.isZero() ? Stage.DELIVERED : Stage.OUTPUT_PENDING;
        Order updated = copy(current, next, remaining, nextOperation, null,
                current.inputSettled(), current.energySettled(), current.parallelSettled());
        if (transfer.exact() && protections.containsKey(id)) {
            ReceiptProtection protection = protections.get(id);
            protections.put(id, new ReceiptProtection(protection.input(), protection.energy(),
                    protection.parallel(), transfer));
        }
        store(updated);
        return updated;
    }

    public synchronized Order markNeedsReview(UUID id) {
        requireWritable();
        Order current = requireOrder(id);
        if (!current.stage().pending()) throw invalidTransition(current.stage(), Stage.NEEDS_REVIEW);
        if (current.stage() == Stage.NEEDS_REVIEW) {
            setDirty();
            return current;
        }
        return transition(id, Stage.NEEDS_REVIEW);
    }

    public synchronized Order resolveReview(UUID id) {
        requireWritable();
        Order current = requireOrder(id);
        if (current.stage() != Stage.NEEDS_REVIEW) {
            throw new IllegalStateException("only orders needing review can be resolved manually");
        }
        if (protections.containsKey(id)) {
            throw new IllegalStateException("protected receipts must be settled before manual resolution");
        }
        Order updated = copy(current, Stage.MANUALLY_RESOLVED, current.remainingOutput(),
                current.deliveryOperation(), null, current.inputSettled(), current.energySettled(),
                current.parallelSettled());
        store(updated);
        return updated;
    }

    public static OreProcessingOrderJournal load(CompoundTag raw, HolderLookup.Provider provider) {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        if (raw == null || raw.isEmpty()) return journal;
        try {
            boolean hasProtection = raw.contains("protected");
            if (raw.getAllKeys().size() != (hasProtection ? 3 : 2) || !raw.contains("schema", Tag.TAG_INT)
                    || raw.getInt("schema") != SCHEMA || !(raw.get("orders") instanceof ListTag entries)
                    || entries.getElementType() != Tag.TAG_COMPOUND
                    && (!entries.isEmpty() || entries.getElementType() != Tag.TAG_END)
                    || entries.size() > MAX_ORDERS) throw invalidNbt();
            for (int index = 0; index < entries.size(); index++) {
                Order order = readOrder(entries.getCompound(index));
                if (journal.orders.putIfAbsent(order.id(), order) != null) throw invalidNbt();
            }
            if (hasProtection) journal.readProtections(raw);
            if (journal.pendingCount() > MAX_PENDING || journal.unprotectedFinishedCount() > MAX_FINISHED
                    || journal.protections.size() > MAX_PROTECTED) {
                throw invalidNbt();
            }
            for (Order order : new ArrayList<>(journal.orders.values())) {
                Transfer transfer = order.inFlight();
                if (order.stage() == Stage.OUTPUT_PENDING && transfer != null
                        && !transfer.settled() && !transfer.exact()) {
                    journal.orders.put(order.id(), copy(order, Stage.NEEDS_REVIEW, order.remainingOutput(),
                            order.deliveryOperation(), transfer, order.inputSettled(), order.energySettled(),
                            order.parallelSettled()));
                    journal.setDirty();
                }
            }
        } catch (RuntimeException malformed) {
            journal.orders.clear();
            journal.protections.clear();
            journal.unreadable = raw.copy();
            journal.setDirty(false);
        }
        return journal;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        Objects.requireNonNull(root, "root");
        for (String key : List.copyOf(root.getAllKeys())) root.remove(key);
        if (unreadable != null) {
            for (String key : unreadable.getAllKeys()) root.put(key, unreadable.get(key).copy());
            return root;
        }
        root.putInt("schema", SCHEMA);
        ListTag entries = new ListTag();
        orders.values().forEach(order -> entries.add(writeOrder(order)));
        root.put("orders", entries);
        if (!protections.isEmpty()) {
            ListTag protectedEntries = new ListTag();
            protections.forEach((id, protection) -> {
                CompoundTag tag = new CompoundTag();
                tag.putUUID("id", id);
                tag.putBoolean("input", protection.input());
                tag.putBoolean("energy", protection.energy());
                tag.putBoolean("parallel", protection.parallel());
                if (protection.output() != null) tag.put("output", writeTransfer(protection.output()));
                protectedEntries.add(tag);
            });
            root.put("protected", protectedEntries);
        }
        return root;
    }

    private void readProtections(CompoundTag raw) {
        if (!(raw.get("protected") instanceof ListTag entries) || entries.isEmpty()
                || entries.getElementType() != Tag.TAG_COMPOUND || entries.size() > MAX_PROTECTED) throw invalidNbt();
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag tag = entries.getCompound(index);
            boolean hasOutput = tag.contains("output");
            if (tag.getAllKeys().size() != (hasOutput ? 5 : 4) || !tag.hasUUID("id")
                    || !isBoolean(tag, "input") || !isBoolean(tag, "energy") || !isBoolean(tag, "parallel")
                    || hasOutput && !tag.contains("output", Tag.TAG_COMPOUND)) throw invalidNbt();
            UUID id = readUuid(tag, "id");
            Order order = orders.get(id);
            Transfer output = hasOutput ? readTransfer(tag.getCompound("output")) : null;
            ReceiptProtection protection = new ReceiptProtection(tag.getBoolean("input"), tag.getBoolean("energy"),
                    tag.getBoolean("parallel"), output);
            if (order == null || protection.empty() || protections.putIfAbsent(id, protection) != null) throw invalidNbt();
            if (output != null && (!output.exact() || !output.item().equals(order.output())
                    || order.inFlight() != null && !order.inFlight().equals(output)
                    || order.inFlight() == null && (!output.settled() || order.deliveryOperation() == 0L
                    || !output.id().equals(transferId(id, order.deliveryOperation() - 1L))))) throw invalidNbt();
        }
    }

    private void store(Order order) {
        if (order.stage().finished()) {
            orders.remove(order.id());
            orders.put(order.id(), order);
            trimFinished();
        } else {
            orders.put(order.id(), order);
        }
        setDirty();
    }

    private void trimFinished() {
        int finished = unprotectedFinishedCount();
        Iterator<Map.Entry<UUID, Order>> iterator = orders.entrySet().iterator();
        while (finished > MAX_FINISHED && iterator.hasNext()) {
            var entry = iterator.next();
            if (entry.getValue().stage().finished() && !protections.containsKey(entry.getKey())) {
                iterator.remove();
                finished--;
            }
        }
    }

    private int pendingCount() {
        return (int) orders.values().stream().filter(order -> order.stage().pending()).count();
    }

    private int unprotectedFinishedCount() {
        return (int) orders.values().stream().filter(order -> order.stage().finished()
                && !protections.containsKey(order.id())).count();
    }

    private void requireProtectionCapacity(UUID id) {
        if (!protections.containsKey(id) && protections.size() >= MAX_PROTECTED) {
            throw new IllegalStateException("too many protected ore processing order receipts");
        }
    }

    private void requireWritable() {
        if (unreadable != null) throw new IllegalStateException("unreadable order journal is read-only");
    }

    private Order requireOrder(UUID id) {
        if (id == null) throw new IllegalArgumentException("order ID is required");
        Order order = orders.get(id);
        if (order == null) throw new IllegalArgumentException("unknown order ID: " + id);
        return order;
    }

    private static boolean sameRequest(Order left, Order right) {
        return left.id().equals(right.id()) && left.owner().equals(right.owner())
                && left.terminal().equals(right.terminal())
                && left.machineDimension().equals(right.machineDimension())
                && left.machinePosition() == right.machinePosition()
                && left.parallelAccount().equals(right.parallelAccount())
                && left.hubDimension().equals(right.hubDimension())
                && left.hubPosition() == right.hubPosition()
                && left.inputIdentity().equals(right.inputIdentity())
                && left.hubAccount().equals(right.hubAccount())
                && left.recipe().equals(right.recipe()) && left.input().equals(right.input())
                && left.output().equals(right.output()) && left.operations().equals(right.operations())
                && left.inputAmount().equals(right.inputAmount())
                && left.energyAmount().equals(right.energyAmount())
                && left.outputAmount().equals(right.outputAmount())
                && left.inputTransaction().equals(right.inputTransaction())
                && left.energyReservation().equals(right.energyReservation())
                && left.parallelReservation().equals(right.parallelReservation());
    }

    private static boolean allows(Stage current, Stage next) {
        return switch (current) {
            case PREPARED -> next == Stage.ACQUIRING || next == Stage.REFUNDING || next == Stage.NEEDS_REVIEW;
            case ACQUIRING -> next == Stage.COMMITTING || next == Stage.REFUNDING || next == Stage.NEEDS_REVIEW;
            case COMMITTING -> next == Stage.OUTPUT_PENDING || next == Stage.NEEDS_REVIEW;
            case OUTPUT_PENDING -> next == Stage.DELIVERED || next == Stage.NEEDS_REVIEW;
            case REFUNDING -> next == Stage.REFUNDED || next == Stage.NEEDS_REVIEW;
            case NEEDS_REVIEW -> next == Stage.MANUALLY_RESOLVED;
            case DELIVERED, REFUNDED, MANUALLY_RESOLVED -> false;
        };
    }

    private static boolean allSettled(Order order) {
        return order.inputSettled() && order.energySettled() && order.parallelSettled();
    }

    private static Order copy(Order order, Stage stage, CraftingQuantity remaining, long operation,
                              Transfer transfer, boolean inputSettled, boolean energySettled,
                              boolean parallelSettled) {
        return new Order(order.id(), order.owner(), order.terminal(), order.machineDimension(),
                order.machinePosition(), order.parallelAccount(), order.hubDimension(), order.hubPosition(),
                order.inputIdentity(), order.recipe(), order.input(), order.output(), order.operations(),
                order.inputAmount(), order.energyAmount(), order.outputAmount(), remaining,
                order.inputTransaction(), order.energyReservation(), order.parallelReservation(), stage,
                operation, transfer, inputSettled, energySettled, parallelSettled, order.hubAccount());
    }

    private static UUID transferId(UUID orderId, long operation) {
        return UUID.nameUUIDFromBytes((orderId + "/" + operation).getBytes(StandardCharsets.UTF_8));
    }

    private static IllegalStateException invalidTransition(Stage current, Stage next) {
        return new IllegalStateException("invalid ore processing order transition: " + current + " -> " + next);
    }

    private static IllegalStateException invalidNbt() {
        return new IllegalStateException("Invalid ore processing order journal NBT");
    }

    private static Order readOrder(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("owner") || !tag.hasUUID("terminal")
                || !tag.hasUUID("parallelAccount") || !tag.hasUUID("inputIdentity")
                || !tag.hasUUID("inputTransaction") || !tag.hasUUID("energyReservation")
                || !tag.hasUUID("parallelReservation") || !tag.hasUUID("hubAccount")
                || !tag.contains("machineDimension", Tag.TAG_STRING)
                || !tag.contains("machinePosition", Tag.TAG_LONG)
                || !tag.contains("hubDimension", Tag.TAG_STRING)
                || !tag.contains("hubPosition", Tag.TAG_LONG)
                || !tag.contains("recipe", Tag.TAG_STRING) || !tag.contains("input", Tag.TAG_STRING)
                || !tag.contains("output", Tag.TAG_STRING) || !tag.contains("stage", Tag.TAG_STRING)
                || !tag.contains("deliveryOperation", Tag.TAG_LONG)
                || !isBoolean(tag, "inputSettled") || !isBoolean(tag, "energySettled")
                || !isBoolean(tag, "parallelSettled")) throw invalidNbt();
        boolean hasTransfer = tag.contains("inFlight");
        if (tag.getAllKeys().size() != ORDER_FIELDS.size() - (hasTransfer ? 0 : 1)
                || !ORDER_FIELDS.containsAll(tag.getAllKeys())
                || hasTransfer && !tag.contains("inFlight", Tag.TAG_COMPOUND)) throw invalidNbt();
        UUID id = readUuid(tag, "id");
        ResourceLocation machineDimension = readResourceLocation(tag.getString("machineDimension"));
        ResourceLocation hubDimension = readResourceLocation(tag.getString("hubDimension"));
        ResourceLocation recipe = readResourceLocation(tag.getString("recipe"));
        ResourceLocation input = readResourceLocation(tag.getString("input"));
        ResourceLocation output = readResourceLocation(tag.getString("output"));
        Stage stage = Stage.valueOf(tag.getString("stage"));
        Transfer transfer = hasTransfer ? readTransfer(tag.getCompound("inFlight")) : null;
        return new Order(id, readUuid(tag, "owner"), readUuid(tag, "terminal"), machineDimension,
                tag.getLong("machinePosition"), readUuid(tag, "parallelAccount"), hubDimension,
                tag.getLong("hubPosition"), readUuid(tag, "inputIdentity"), recipe, input, output,
                readQuantity(tag, "operations", false), readQuantity(tag, "inputAmount", false),
                readQuantity(tag, "energyAmount", true), readQuantity(tag, "outputAmount", false),
                readQuantity(tag, "remainingOutput", true), readUuid(tag, "inputTransaction"),
                readUuid(tag, "energyReservation"), readUuid(tag, "parallelReservation"), stage,
                tag.getLong("deliveryOperation"), transfer, tag.getBoolean("inputSettled"),
                tag.getBoolean("energySettled"), tag.getBoolean("parallelSettled"), readUuid(tag, "hubAccount"));
    }

    private static Transfer readTransfer(CompoundTag tag) {
        if (tag.getAllKeys().size() != 7 || !tag.hasUUID("id")
                || !tag.contains("locator", Tag.TAG_STRING) || !tag.contains("item", Tag.TAG_STRING)
                || !tag.contains("amount", Tag.TAG_COMPOUND) || !isBoolean(tag, "exact")
                || !isBoolean(tag, "settled") || !tag.contains("accepted", Tag.TAG_COMPOUND)) {
            throw invalidNbt();
        }
        return new Transfer(readUuid(tag, "id"), tag.getString("locator"),
                readResourceLocation(tag.getString("item")), readQuantity(tag, "amount", false),
                tag.getBoolean("exact"), tag.getBoolean("settled"), readQuantity(tag, "accepted", true));
    }

    private static CompoundTag writeOrder(Order order) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", order.id());
        tag.putUUID("owner", order.owner());
        tag.putUUID("terminal", order.terminal());
        tag.putString("machineDimension", order.machineDimension().toString());
        tag.putLong("machinePosition", order.machinePosition());
        tag.putUUID("parallelAccount", order.parallelAccount());
        tag.putString("hubDimension", order.hubDimension().toString());
        tag.putLong("hubPosition", order.hubPosition());
        tag.putUUID("inputIdentity", order.inputIdentity());
        tag.putString("recipe", order.recipe().toString());
        tag.putString("input", order.input().toString());
        tag.putString("output", order.output().toString());
        tag.put("operations", order.operations().toTag());
        tag.put("inputAmount", order.inputAmount().toTag());
        tag.put("energyAmount", order.energyAmount().toTag());
        tag.put("outputAmount", order.outputAmount().toTag());
        tag.put("remainingOutput", order.remainingOutput().toTag());
        tag.putUUID("inputTransaction", order.inputTransaction());
        tag.putUUID("energyReservation", order.energyReservation());
        tag.putUUID("parallelReservation", order.parallelReservation());
        tag.putString("stage", order.stage().name());
        tag.putLong("deliveryOperation", order.deliveryOperation());
        if (order.inFlight() != null) tag.put("inFlight", writeTransfer(order.inFlight()));
        tag.putBoolean("inputSettled", order.inputSettled());
        tag.putBoolean("energySettled", order.energySettled());
        tag.putBoolean("parallelSettled", order.parallelSettled());
        tag.putUUID("hubAccount", order.hubAccount());
        return tag;
    }

    private static CompoundTag writeTransfer(Transfer transfer) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", transfer.id());
        tag.putString("locator", transfer.locator());
        tag.putString("item", transfer.item().toString());
        tag.put("amount", transfer.amount().toTag());
        tag.putBoolean("exact", transfer.exact());
        tag.putBoolean("settled", transfer.settled());
        tag.put("accepted", transfer.accepted().toTag());
        return tag;
    }

    private static CraftingQuantity readQuantity(CompoundTag parent, String key, boolean allowZero) {
        if (!parent.contains(key, Tag.TAG_COMPOUND)) throw invalidNbt();
        CraftingQuantity quantity = CraftingQuantity.from(BigNumberNbt.readStrict(parent.get(key)));
        if (quantity.signum() < (allowZero ? 0 : 1) || !quantity.isWholeNumber()) throw invalidNbt();
        return quantity;
    }

    private static void requireQuantity(CraftingQuantity quantity, boolean allowZero, String name) {
        Objects.requireNonNull(quantity, name);
        if (quantity.signum() < (allowZero ? 0 : 1) || !quantity.isWholeNumber()) {
            throw new IllegalArgumentException(name + " must be a " + (allowZero ? "non-negative" : "positive")
                    + " whole quantity");
        }
    }

    private static ResourceLocation readResourceLocation(String value) {
        if (value.length() > MAX_RESOURCE_ID_LENGTH) throw invalidNbt();
        ResourceLocation parsed = ResourceLocation.tryParse(value);
        if (parsed == null || parsed.getNamespace().isEmpty() || parsed.getPath().isEmpty()
                || !parsed.toString().equals(value)) throw invalidNbt();
        return parsed;
    }

    private static UUID readUuid(CompoundTag tag, String key) {
        UUID id = tag.getUUID(key);
        if (id.getMostSignificantBits() == 0L && id.getLeastSignificantBits() == 0L) throw invalidNbt();
        return id;
    }

    private static boolean isBoolean(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_BYTE)) return false;
        byte value = tag.getByte(key);
        return value == 0 || value == 1;
    }

    public enum Stage {
        PREPARED, ACQUIRING, COMMITTING, OUTPUT_PENDING, DELIVERED, REFUNDED,
        NEEDS_REVIEW, MANUALLY_RESOLVED, REFUNDING;

        public boolean pending() {
            return switch (this) {
                case PREPARED, ACQUIRING, COMMITTING, OUTPUT_PENDING, REFUNDING, NEEDS_REVIEW -> true;
                case DELIVERED, REFUNDED, MANUALLY_RESOLVED -> false;
            };
        }

        public boolean finished() {
            return !pending();
        }
    }

    public record ReceiptProtection(boolean input, boolean energy, boolean parallel, Transfer output) {
        private boolean empty() {
            return !input && !energy && !parallel && output == null;
        }
    }

    public record Transfer(UUID id, String locator, ResourceLocation item, CraftingQuantity amount,
                           boolean exact, boolean settled, CraftingQuantity accepted) {
        public Transfer {
            requireId(id, "id");
            Objects.requireNonNull(locator, "locator");
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(accepted, "accepted");
            readResourceLocation(item.toString());
            requireQuantity(amount, false, "transfer amount");
            requireQuantity(accepted, true, "accepted amount");
            if (locator.length() > MAX_LOCATOR_LENGTH || accepted.compareTo(amount) > 0
                    || !settled && !accepted.isZero()
                    || exact && !accepted.isZero() && !accepted.equals(amount)) {
                throw new IllegalArgumentException("invalid ore processing output transfer");
            }
            validateLocator(locator, exact);
        }
    }

    public record Order(UUID id, UUID owner, UUID terminal,
                        ResourceLocation machineDimension, long machinePosition, UUID parallelAccount,
                        ResourceLocation hubDimension, long hubPosition, UUID inputIdentity,
                        ResourceLocation recipe, ResourceLocation input, ResourceLocation output,
                        CraftingQuantity operations, CraftingQuantity inputAmount, CraftingQuantity energyAmount,
                        CraftingQuantity outputAmount, CraftingQuantity remainingOutput,
                        UUID inputTransaction, UUID energyReservation, UUID parallelReservation,
                        Stage stage, long deliveryOperation, Transfer inFlight,
                        boolean inputSettled, boolean energySettled, boolean parallelSettled, UUID hubAccount) {
        public Order {
            requireId(id, "id");
            requireId(owner, "owner");
            requireId(terminal, "terminal");
            requireId(parallelAccount, "parallelAccount");
            requireId(inputIdentity, "inputIdentity");
            requireId(inputTransaction, "inputTransaction");
            requireId(energyReservation, "energyReservation");
            requireId(parallelReservation, "parallelReservation");
            requireId(hubAccount, "hubAccount");
            Objects.requireNonNull(machineDimension, "machineDimension");
            Objects.requireNonNull(hubDimension, "hubDimension");
            Objects.requireNonNull(recipe, "recipe");
            Objects.requireNonNull(input, "input");
            Objects.requireNonNull(output, "output");
            readResourceLocation(machineDimension.toString());
            readResourceLocation(hubDimension.toString());
            readResourceLocation(recipe.toString());
            readResourceLocation(input.toString());
            readResourceLocation(output.toString());
            Objects.requireNonNull(stage, "stage");
            Objects.requireNonNull(remainingOutput, "remainingOutput");
            requireQuantity(operations, false, "operations");
            requireQuantity(inputAmount, false, "inputAmount");
            requireQuantity(energyAmount, true, "energyAmount");
            requireQuantity(outputAmount, false, "outputAmount");
            requireQuantity(remainingOutput, true, "remainingOutput");
            boolean beforeOutput = stage == Stage.PREPARED || stage == Stage.ACQUIRING
                    || stage == Stage.COMMITTING || stage == Stage.REFUNDING || stage == Stage.REFUNDED;
            if (deliveryOperation < 0L || remainingOutput.compareTo(outputAmount) > 0
                    || beforeOutput && (deliveryOperation != 0L || !remainingOutput.equals(outputAmount))
                    || deliveryOperation == 0L && !remainingOutput.equals(outputAmount)
                    || deliveryOperation > 0L && !(inputSettled && energySettled && parallelSettled)
                    || (stage == Stage.PREPARED || stage == Stage.ACQUIRING)
                    && (inputSettled || energySettled || parallelSettled)
                    || (stage == Stage.OUTPUT_PENDING || stage == Stage.DELIVERED || stage == Stage.REFUNDED)
                    && !(inputSettled && energySettled && parallelSettled)
                    || stage == Stage.DELIVERED && !remainingOutput.isZero()
                    || stage == Stage.DELIVERED && deliveryOperation == 0L
                    || stage != Stage.DELIVERED && remainingOutput.isZero()
                    || stage == Stage.OUTPUT_PENDING && inFlight == null && remainingOutput.isZero()
                    || stage == Stage.REFUNDED && inFlight != null
                    || stage.finished() && inFlight != null
                    || inFlight != null && stage != Stage.OUTPUT_PENDING && stage != Stage.NEEDS_REVIEW) {
                throw new IllegalArgumentException("inconsistent ore processing order state");
            }
            if (inFlight != null && (!inFlight.id().equals(transferId(id, deliveryOperation))
                    || !inFlight.item().equals(output)
                    || !(inputSettled && energySettled && parallelSettled)
                    || inFlight.amount().compareTo(remainingOutput) > 0
                    || !inFlight.exact() && inFlight.settled() && !inFlight.accepted().isZero()
                    && remainingOutput.subtract(inFlight.accepted()).compareTo(remainingOutput) >= 0)) {
                throw new IllegalArgumentException("output transfer does not match its order operation");
            }
        }
    }

    private static void requireId(UUID id, String name) {
        Objects.requireNonNull(id, name);
        if (id.getMostSignificantBits() == 0L && id.getLeastSignificantBits() == 0L) {
            throw new IllegalArgumentException(name + " must not be the zero UUID");
        }
    }

    private static void validateLocator(String locator, boolean exact) {
        if (locator.isEmpty()) {
            if (exact) throw new IllegalArgumentException("exact transfers require a Dyson cell locator");
            return;
        }
        String prefix = "dyson-cell/";
        if (!exact || !locator.startsWith(prefix)) throw new IllegalArgumentException("invalid output locator");
        String identity = locator.substring(prefix.length());
        try {
            UUID cell = UUID.fromString(identity);
            if (!cell.toString().equals(identity) || cell.getMostSignificantBits() == 0L
                    && cell.getLeastSignificantBits() == 0L) throw new IllegalArgumentException("invalid cell UUID");
        } catch (RuntimeException malformed) {
            throw new IllegalArgumentException("invalid Dyson cell locator", malformed);
        }
    }
}
