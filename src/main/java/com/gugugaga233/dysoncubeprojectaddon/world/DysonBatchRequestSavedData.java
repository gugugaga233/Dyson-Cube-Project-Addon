package com.gugugaga233.dysoncubeprojectaddon.world;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class DysonBatchRequestSavedData extends SavedData {
    private static final String ID = "dyson_network_workbench_requests";
    private static final int MAX_FINISHED = 1024;
    private final Map<UUID, Request> requests = new LinkedHashMap<>();

    public static DysonBatchRequestSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(DysonBatchRequestSavedData::new, DysonBatchRequestSavedData::load), ID);
    }

    public Request get(UUID id) {
        return requests.get(id);
    }

    public List<Request> pending(UUID owner, UUID terminal) {
        return requests.values().stream().filter(request -> request.owner().equals(owner)
                && request.terminal().equals(terminal) && request.state().pending()).toList();
    }

    public Set<UUID> inFlightExactTransferIds(String cellLocator) {
        if (cellLocator == null || cellLocator.isEmpty()) return Set.of();
        Set<UUID> result = new LinkedHashSet<>();
        for (Request request : requests.values()) {
            Transfer transfer = request.inFlight();
            if (request.state().pending() && transfer != null
                    && transfer.cell().equals(cellLocator)) {
                result.add(transfer.id());
            }
        }
        return Set.copyOf(result);
    }

    public int acknowledgeNeedsReview(UUID owner, UUID terminal) {
        int resolved = 0;
        for (Map.Entry<UUID, Request> entry : requests.entrySet()) {
            Request request = entry.getValue();
            if (request.owner().equals(owner) && request.terminal().equals(terminal)
                    && request.state() == State.NEEDS_REVIEW) {
                entry.setValue(request.acknowledgeReview());
                resolved++;
            }
        }
        if (resolved > 0) setDirty();
        return resolved;
    }

    public boolean acknowledgeNeedsReview(UUID owner, UUID terminal, UUID requestId) {
        Request request = requests.get(requestId);
        if (request == null || !request.owner().equals(owner) || !request.terminal().equals(terminal)
                || request.state() != State.NEEDS_REVIEW) return false;
        put(request.acknowledgeReview());
        return true;
    }

    public Request prepare(UUID id, UUID owner, UUID terminal, ResourceLocation output,
                           CraftingQuantity requested, Map<ResourceLocation, CraftingQuantity> inputs,
                           Map<ResourceLocation, CraftingQuantity> outputs) {
        Request existing = requests.get(id);
        if (existing != null) {
            if (!existing.owner().equals(owner) || !existing.terminal().equals(terminal)
                    || !existing.output().equals(output) || !existing.requested().equals(requested)) {
                throw new IllegalArgumentException("request ID already belongs to another request");
            }
            return existing;
        }
        Request request = new Request(id, owner, terminal, output, requested, State.PREPARED,
                inputs, outputs, Map.of(), 0, null);
        put(request);
        return request;
    }

    public void put(Request request) {
        requests.put(request.id(), request);
        long finished = requests.values().stream().filter(value -> !value.state().pending()).count();
        var iterator = requests.entrySet().iterator();
        while (finished > MAX_FINISHED && iterator.hasNext()) {
            var entry = iterator.next();
            if (!entry.getValue().state().pending()) {
                iterator.remove();
                finished--;
            }
        }
        setDirty();
    }

    public static DysonBatchRequestSavedData load(CompoundTag root, HolderLookup.Provider provider) {
        DysonBatchRequestSavedData data = new DysonBatchRequestSavedData();
        ListTag list = root.getList("requests", Tag.TAG_COMPOUND);
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            if (!entry.hasUUID("id") || !entry.hasUUID("owner") || !entry.hasUUID("terminal")) {
                throw new IllegalStateException("Invalid saved Dyson batch request identity");
            }
            ResourceLocation output = ResourceLocation.tryParse(entry.getString("output"));
            if (output == null) throw new IllegalStateException("Invalid saved Dyson batch output");
            Transfer transfer = null;
            if (entry.contains("inFlight", Tag.TAG_COMPOUND)) {
                CompoundTag step = entry.getCompound("inFlight");
                transfer = new Transfer(step.getUUID("id"), step.getString("cell"),
                        ResourceLocation.parse(step.getString("item")),
                        CraftingQuantity.fromTag(step.getCompound("amount")), step.getBoolean("debit"));
            }
            Request request = new Request(entry.getUUID("id"), entry.getUUID("owner"),
                    entry.getUUID("terminal"), output,
                    CraftingQuantity.fromTag(entry.getCompound("requested")),
                    State.valueOf(entry.getString("state")), readAmounts(entry, "inputs"),
                    readAmounts(entry, "remaining"), readAmounts(entry, "escrow"),
                    entry.getInt("operation"), transfer);
            if (transfer != null && transfer.cell().isEmpty()) {
                request = request.withState(State.NEEDS_REVIEW);
            }
            data.requests.put(request.id(), request);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        root.putInt("schema", 1);
        ListTag list = new ListTag();
        for (Request request : requests.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", request.id());
            entry.putUUID("owner", request.owner());
            entry.putUUID("terminal", request.terminal());
            entry.putString("output", request.output().toString());
            entry.put("requested", request.requested().toTag());
            entry.putString("state", request.state().name());
            entry.put("inputs", writeAmounts(request.inputs()));
            entry.put("remaining", writeAmounts(request.remaining()));
            entry.put("escrow", writeAmounts(request.escrow()));
            entry.putInt("operation", request.operation());
            Transfer transfer = request.inFlight();
            if (transfer != null) {
                CompoundTag step = new CompoundTag();
                step.putUUID("id", transfer.id());
                step.putString("cell", transfer.cell());
                step.putString("item", transfer.item().toString());
                step.put("amount", transfer.amount().toTag());
                step.putBoolean("debit", transfer.debit());
                entry.put("inFlight", step);
            }
            list.add(entry);
        }
        root.put("requests", list);
        return root;
    }

    private static ListTag writeAmounts(Map<ResourceLocation, CraftingQuantity> values) {
        ListTag result = new ListTag();
        values.forEach((id, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.put("amount", amount.toTag());
            result.add(entry);
        });
        return result;
    }

    private static Map<ResourceLocation, CraftingQuantity> readAmounts(CompoundTag root, String key) {
        Map<ResourceLocation, CraftingQuantity> result = new LinkedHashMap<>();
        ListTag list = root.getList(key, Tag.TAG_COMPOUND);
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            if (id == null) throw new IllegalArgumentException("invalid batch item ID");
            CraftingQuantity amount = CraftingQuantity.fromTag(entry.getCompound("amount"));
            if (!amount.isZero()) result.put(id, amount);
        }
        return Map.copyOf(result);
    }

    public enum State {
        PREPARED, EXTRACTING, OUTPUT_PENDING, REFUND_PENDING, COMMITTED, ROLLED_BACK,
        NEEDS_REVIEW, MANUALLY_RESOLVED;

        public boolean pending() {
            return this != COMMITTED && this != ROLLED_BACK && this != MANUALLY_RESOLVED;
        }
    }

    public record Transfer(UUID id, String cell, ResourceLocation item, CraftingQuantity amount,
                           boolean debit) {
        public Transfer {
            if (id == null || cell == null || item == null || amount == null || amount.isZero()) {
                throw new IllegalArgumentException("invalid batch transfer");
            }
        }
    }

    public record Request(UUID id, UUID owner, UUID terminal, ResourceLocation output,
                          CraftingQuantity requested, State state,
                          Map<ResourceLocation, CraftingQuantity> inputs,
                          Map<ResourceLocation, CraftingQuantity> remaining,
                          Map<ResourceLocation, CraftingQuantity> escrow, int operation,
                          Transfer inFlight) {
        public Request {
            if (id == null || owner == null || terminal == null || output == null || requested == null
                    || requested.signum() <= 0 || state == null || operation < 0) {
                throw new IllegalArgumentException("invalid network batch request");
            }
            inputs = Map.copyOf(inputs);
            remaining = Map.copyOf(remaining);
            escrow = Map.copyOf(escrow);
        }

        public Request withState(State next) {
            return new Request(id, owner, terminal, output, requested, next, inputs, remaining,
                    escrow, operation, inFlight);
        }

        public Request acknowledgeReview() {
            if (state != State.NEEDS_REVIEW) {
                throw new IllegalStateException("only requests needing review can be acknowledged");
            }
            return new Request(id, owner, terminal, output, requested, State.MANUALLY_RESOLVED,
                    inputs, remaining, escrow, operation, null);
        }

        public Request start(Transfer transfer) {
            if (inFlight != null) throw new IllegalStateException("batch transfer already in flight");
            return new Request(id, owner, terminal, output, requested, state, inputs, remaining,
                    escrow, operation, transfer);
        }

        public Request finish(CraftingQuantity accepted) {
            if (inFlight == null || accepted.compareTo(inFlight.amount()) > 0) {
                throw new IllegalStateException("invalid batch transfer receipt");
            }
            Map<ResourceLocation, CraftingQuantity> updated = new LinkedHashMap<>(
                    state == State.OUTPUT_PENDING ? remaining : escrow);
            if (!accepted.isZero()) {
                if (inFlight.debit()) {
                    updated.merge(inFlight.item(), accepted, CraftingQuantity::add);
                } else {
                    CraftingQuantity left = updated.getOrDefault(inFlight.item(), CraftingQuantity.zero())
                            .subtract(accepted);
                    if (left.isZero()) updated.remove(inFlight.item());
                    else updated.put(inFlight.item(), left);
                }
            }
            return new Request(id, owner, terminal, output, requested, state, inputs,
                    state == State.OUTPUT_PENDING ? updated : remaining,
                    state == State.OUTPUT_PENDING ? escrow : updated, operation + 1, null);
        }
    }
}
