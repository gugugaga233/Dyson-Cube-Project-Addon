package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Receipt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class OreProcessingEnergyReservations {
    public static final String NBT_KEY = "processingEnergyReservations";
    public static final int MAX_PENDING = 1024;
    public static final int MAX_FINISHED = 1024;
    public static final int MAX_SOURCES = 8;
    private final Map<UUID, Reservation> reservations = new LinkedHashMap<>();
    private final Set<UUID> protectedIds = new LinkedHashSet<>();
    private final Map<UUID, Set<UUID>> pendingReleases = new LinkedHashMap<>();
    private Tag unreadable;

    public UUID prepare(BigNumber requested, List<Snapshot> sources, Runnable changed) {
        UUID id;
        do {
            id = UUID.randomUUID();
        } while (reservations.containsKey(id) || protectedIds.contains(id));
        return prepare(id, requested, sources, changed) ? id : null;
    }

    public boolean prepare(UUID id, BigNumber requested, List<Snapshot> sources, Runnable changed) {
        if (unreadable != null || !validId(id) || changed == null || requested == null
                || requested.signum() < 0 || sources == null) return false;
        CraftingQuantity amount = CraftingQuantity.from(requested);
        if (!amount.isWholeNumber()) return false;
        Reservation previous = reservations.get(id);
        if (previous != null) {
            if (!previous.amount().equals(amount) || previous.phase() != Phase.PREPARED
                    && previous.phase() != Phase.RESERVING && previous.phase() != Phase.RESERVED) return false;
            changed.run();
            return true;
        }
        if (sources.size() > MAX_SOURCES || pendingCount() >= MAX_PENDING) return false;
        CraftingQuantity remaining = amount;
        List<Allocation> allocations = new ArrayList<>();
        var accounts = new HashSet<UUID>();
        for (Snapshot source : sources) {
            if (source == null || !accounts.add(source.source().account())) return false;
            if (remaining.isZero()) continue;
            CraftingQuantity taken = remaining.min(source.available());
            if (!taken.isZero()) {
                allocations.add(new Allocation(source.source(), taken, Step.PLANNED));
                remaining = remaining.subtract(taken);
            }
        }
        if (!remaining.isZero()) return false;
        Reservation reservation = new Reservation(id, amount, Phase.PREPARED, allocations);
        if (!valid(reservation)) return false;
        reservations.put(id, reservation);
        changed.run();
        return true;
    }

    public Reservation get(UUID id) {
        return unreadable == null ? reservations.get(id) : null;
    }

    public boolean protect(UUID id) {
        if (unreadable != null || !validId(id)) return false;
        if (protectedIds.contains(id)) return true;
        if (!pendingReleases.containsKey(id) && retainedRequestCount() >= MAX_PENDING) return false;
        return protectedIds.add(id);
    }

    public boolean release(UUID id) {
        if (unreadable != null || !validId(id)) return false;
        protectedIds.remove(id);
        trimFinished();
        return true;
    }

    public List<Reservation> pending() {
        return unreadable == null ? reservations.values().stream()
                .filter(reservation -> !reservation.phase().finished()).toList() : List.of();
    }

    public List<Reservation> pendingReleases() {
        return unreadable == null ? pendingReleases.keySet().stream().map(reservations::get).toList() : List.of();
    }

    public boolean retryReleases(Resolver resolver, Runnable changed) {
        if (unreadable != null || resolver == null || changed == null) return false;
        changed.run();
        for (UUID id : List.copyOf(pendingReleases.keySet())) {
            releaseConfirmed(reservations.get(id), resolver, changed);
        }
        return pendingReleases.isEmpty();
    }

    public Result apply(UUID id, Action action, Resolver resolver, Runnable changed) {
        if (unreadable != null) return new Result(null, Blocked.UNREADABLE);
        Reservation reservation = reservations.get(id);
        if (reservation == null) return new Result(null, Blocked.UNKNOWN_REQUEST);
        if (action == null || resolver == null || changed == null) {
            return new Result(reservation.phase(), Blocked.INVALID_REQUEST);
        }
        if (reservation.phase().finished()) {
            boolean same = action == Action.REFUND && reservation.phase() == Phase.REFUNDED
                    || action == Action.COMPLETE && reservation.phase() == Phase.COMPLETED;
            if (same) {
                changed.run();
                releaseConfirmed(reservation, resolver, changed);
            }
            return new Result(reservation.phase(), same ? Blocked.NONE : Blocked.INVALID_TRANSITION);
        }
        return switch (action) {
            case DEBIT -> reserve(reservation, resolver, changed);
            case REFUND -> refund(reservation, resolver, changed);
            case COMPLETE -> complete(reservation, resolver, changed);
        };
    }

    private Result reserve(Reservation current, Resolver resolver, Runnable changed) {
        if (current.phase() != Phase.PREPARED && current.phase() != Phase.RESERVING
                && current.phase() != Phase.RESERVED) {
            return new Result(current.phase(), Blocked.INVALID_TRANSITION);
        }
        current = update(current.withPhase(Phase.RESERVING), changed);
        for (int index = 0; index < current.allocations().size(); index++) {
            Allocation allocation = current.allocations().get(index);
            Account account = resolver.resolve(allocation.source());
            if (account == null) {
                return allocation.step() == Step.PLANNED
                        ? refund(current, resolver, changed)
                        : new Result(current.phase(), Blocked.SOURCE_UNAVAILABLE);
            }
            Receipt receipt = account.receipt(current.id());
            if (receipt != null && !matches(receipt, current.id(), allocation)) {
                return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
            }
            if (receipt != null) {
                if (receipt.state() == State.REFUNDED) return refund(current, resolver, changed);
                if (receipt.state() != State.DEBITED) return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
            } else {
                if (allocation.step() == Step.DEBITED) return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
                current = update(current.withStep(index, Step.DEBITING), changed);
                if (!account.apply(current.id(), allocation.amount().toFluxValue(), Action.DEBIT)) {
                    return refund(current, resolver, changed);
                }
            }
            current = update(current.withStep(index, Step.DEBITED), changed);
        }
        current = update(current.withPhase(Phase.RESERVED), changed);
        return new Result(current.phase(), Blocked.NONE);
    }

    private Result refund(Reservation current, Resolver resolver, Runnable changed) {
        if (current.phase() == Phase.COMPLETING) return new Result(current.phase(), Blocked.INVALID_TRANSITION);
        current = update(current.withPhase(Phase.REFUNDING), changed);
        releaseConfirmed(current, resolver, changed);
        for (int index = current.allocations().size() - 1; index >= 0; index--) {
            Allocation allocation = current.allocations().get(index);
            if (allocation.step() == Step.REFUNDED || allocation.step() == Step.SKIPPED) continue;
            if (allocation.step() == Step.PLANNED) {
                current = update(current.withStep(index, Step.SKIPPED), changed);
                continue;
            }
            Account account = resolver.resolve(allocation.source());
            if (account == null) return new Result(current.phase(), Blocked.SOURCE_UNAVAILABLE);
            Receipt receipt = account.receipt(current.id());
            if (receipt == null) {
                if (allocation.step() != Step.DEBITING || pendingReleases.getOrDefault(current.id(), Set.of())
                        .contains(allocation.source().account())) return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
                current = update(current.withStep(index, Step.SKIPPED), changed);
                continue;
            }
            if (!matches(receipt, current.id(), allocation) || receipt.state() == State.COMPLETED) {
                return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
            }
            if (!retainRelease(current, allocation, changed) || !account.protect(current.id())
                    || !account.apply(current.id(), allocation.amount().toFluxValue(), Action.REFUND)) {
                return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
            }
            current = update(current.withStep(index, Step.REFUNDED), changed);
            releaseSource(current, allocation, account, changed);
        }
        current = update(current.withPhase(Phase.REFUNDED), changed);
        return new Result(current.phase(), Blocked.NONE);
    }

    private Result complete(Reservation current, Resolver resolver, Runnable changed) {
        if (current.phase() != Phase.RESERVED && current.phase() != Phase.COMPLETING) {
            return new Result(current.phase(), Blocked.INVALID_TRANSITION);
        }
        current = update(current.withPhase(Phase.COMPLETING), changed);
        releaseConfirmed(current, resolver, changed);
        for (int index = 0; index < current.allocations().size(); index++) {
            Allocation allocation = current.allocations().get(index);
            if (allocation.step() == Step.COMPLETED) continue;
            Account account = resolver.resolve(allocation.source());
            if (account == null) return new Result(current.phase(), Blocked.SOURCE_UNAVAILABLE);
            Receipt receipt = account.receipt(current.id());
            if (receipt == null || !matches(receipt, current.id(), allocation)
                    || receipt.state() == State.REFUNDED
                    || !retainRelease(current, allocation, changed)
                    || !account.protect(current.id())
                    || !account.apply(current.id(), allocation.amount().toFluxValue(), Action.COMPLETE)) {
                return new Result(current.phase(), Blocked.RECEIPT_CONFLICT);
            }
            current = update(current.withStep(index, Step.COMPLETED), changed);
            releaseSource(current, allocation, account, changed);
        }
        current = update(current.withPhase(Phase.COMPLETED), changed);
        return new Result(current.phase(), Blocked.NONE);
    }

    private boolean retainRelease(Reservation reservation, Allocation allocation, Runnable changed) {
        Set<UUID> accounts = pendingReleases.get(reservation.id());
        if (accounts == null) {
            if (!protectedIds.contains(reservation.id()) && retainedRequestCount() >= MAX_PENDING) return false;
            accounts = new LinkedHashSet<>();
            pendingReleases.put(reservation.id(), accounts);
        }
        accounts.add(allocation.source().account());
        changed.run();
        return true;
    }

    private void releaseConfirmed(Reservation reservation, Resolver resolver, Runnable changed) {
        Set<UUID> accounts = pendingReleases.get(reservation.id());
        if (accounts == null) return;
        for (Allocation allocation : reservation.allocations()) {
            if (allocation.step() != Step.COMPLETED && allocation.step() != Step.REFUNDED) continue;
            if (!accounts.contains(allocation.source().account())) continue;
            Account account = resolver.resolve(allocation.source());
            if (account != null) releaseSource(reservation, allocation, account, changed);
        }
    }

    private void releaseSource(Reservation reservation, Allocation allocation, Account account, Runnable changed) {
        Set<UUID> accounts = pendingReleases.get(reservation.id());
        if (accounts == null || !accounts.contains(allocation.source().account()) || !account.release(reservation.id())) return;
        accounts.remove(allocation.source().account());
        if (accounts.isEmpty()) pendingReleases.remove(reservation.id());
        trimFinished();
        changed.run();
    }

    private int retainedRequestCount() {
        return protectedIds.size() + (int) pendingReleases.keySet().stream()
                .filter(id -> !protectedIds.contains(id)).count();
    }

    private Reservation update(Reservation next, Runnable changed) {
        Reservation previous = reservations.get(next.id());
        if (!next.equals(previous)) {
            if (next.phase().finished()) reservations.remove(next.id());
            reservations.put(next.id(), next);
            trimFinished();
        }
        changed.run();
        return next;
    }

    private int pendingCount() {
        return (int) reservations.values().stream().filter(reservation -> !reservation.phase().finished()).count();
    }

    private void trimFinished() {
        int finished = unprotectedFinishedCount();
        var iterator = reservations.values().iterator();
        while (finished > MAX_FINISHED && iterator.hasNext()) {
            Reservation reservation = iterator.next();
            if (reservation.phase().finished() && !protectedIds.contains(reservation.id())
                    && !pendingReleases.containsKey(reservation.id())) {
                iterator.remove();
                finished--;
            }
        }
    }

    private int unprotectedFinishedCount() {
        return (int) reservations.values().stream()
                .filter(reservation -> reservation.phase().finished() && !protectedIds.contains(reservation.id())
                        && !pendingReleases.containsKey(reservation.id())).count();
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

    public void write(CompoundTag owner) {
        if (unreadable != null) {
            owner.put(NBT_KEY, unreadable.copy());
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1);
        ListTag entries = new ListTag();
        reservations.values().forEach(reservation -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", reservation.id());
            entry.put("amount", reservation.amount().toTag());
            entry.putString("phase", reservation.phase().name());
            ListTag allocations = new ListTag();
            reservation.allocations().forEach(allocation -> {
                CompoundTag encoded = new CompoundTag();
                Source source = allocation.source();
                encoded.putString("kind", source.kind().name());
                encoded.putString("dimension", source.dimension().toString());
                encoded.putLong("position", source.position());
                encoded.putString("sphere", source.sphere());
                encoded.putUUID("account", source.account());
                encoded.put("amount", allocation.amount().toTag());
                encoded.putString("step", allocation.step().name());
                allocations.add(encoded);
            });
            entry.put("allocations", allocations);
            entries.add(entry);
        });
        tag.put("reservations", entries);
        if (!protectedIds.isEmpty()) {
            ListTag protectedEntries = new ListTag();
            for (UUID id : protectedIds) {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("id", id);
                protectedEntries.add(entry);
            }
            tag.put("protected", protectedEntries);
        }
        if (!pendingReleases.isEmpty()) {
            ListTag releases = new ListTag();
            pendingReleases.forEach((id, accounts) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("id", id);
                ListTag sources = new ListTag();
                for (UUID account : accounts) {
                    CompoundTag source = new CompoundTag();
                    source.putUUID("id", account);
                    sources.add(source);
                }
                entry.put("accounts", sources);
                releases.add(entry);
            });
            tag.put("pendingReleases", releases);
        }
        owner.put(NBT_KEY, tag);
    }

    public static OreProcessingEnergyReservations read(CompoundTag owner) {
        var result = new OreProcessingEnergyReservations();
        Tag raw = owner.get(NBT_KEY);
        if (raw == null) return result;
        try {
            if (!(raw instanceof CompoundTag tag)
                    || tag.getAllKeys().size() != 2 + (tag.contains("protected") ? 1 : 0)
                    + (tag.contains("pendingReleases") ? 1 : 0)
                    || !tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != 1
                    || !(tag.get("reservations") instanceof ListTag entries)
                    || !entries.isEmpty() && entries.getElementType() != Tag.TAG_COMPOUND
                    || entries.size() > MAX_PENDING + MAX_FINISHED + MAX_PENDING) throw invalid();
            if (tag.contains("protected")) result.readProtected(tag.get("protected"));
            for (int index = 0; index < entries.size(); index++) {
                CompoundTag entry = entries.getCompound(index);
                if (entry.getAllKeys().size() != 4 || !entry.hasUUID("id")
                        || !entry.contains("amount", Tag.TAG_COMPOUND) || !entry.contains("phase", Tag.TAG_STRING)
                        || !(entry.get("allocations") instanceof ListTag allocations)
                        || !allocations.isEmpty() && allocations.getElementType() != Tag.TAG_COMPOUND
                        || allocations.size() > MAX_SOURCES) throw invalid();
                List<Allocation> decoded = new ArrayList<>();
                for (int sourceIndex = 0; sourceIndex < allocations.size(); sourceIndex++) {
                    CompoundTag allocation = allocations.getCompound(sourceIndex);
                    if (allocation.getAllKeys().size() != 7 || !allocation.contains("kind", Tag.TAG_STRING)
                            || !allocation.contains("dimension", Tag.TAG_STRING) || !allocation.contains("position", Tag.TAG_LONG)
                            || !allocation.contains("sphere", Tag.TAG_STRING) || !allocation.hasUUID("account")
                            || !allocation.contains("amount", Tag.TAG_COMPOUND) || !allocation.contains("step", Tag.TAG_STRING)) throw invalid();
                    ResourceLocation dimension = ResourceLocation.parse(allocation.getString("dimension"));
                    if (!dimension.toString().equals(allocation.getString("dimension"))) throw invalid();
                    Source source = new Source(Kind.valueOf(allocation.getString("kind")), dimension,
                            allocation.getLong("position"), allocation.getString("sphere"), allocation.getUUID("account"));
                    decoded.add(new Allocation(source, readAmount(allocation.getCompound("amount")),
                            Step.valueOf(allocation.getString("step"))));
                }
                Reservation reservation = new Reservation(entry.getUUID("id"), readAmount(entry.getCompound("amount")),
                        Phase.valueOf(entry.getString("phase")), decoded);
                if (!valid(reservation) || result.reservations.putIfAbsent(reservation.id(), reservation) != null) throw invalid();
            }
            if (tag.contains("pendingReleases")) result.readPendingReleases(tag.get("pendingReleases"));
            int pending = result.pendingCount();
            if (pending > MAX_PENDING || result.unprotectedFinishedCount() > MAX_FINISHED
                    || result.retainedRequestCount() > MAX_PENDING) throw invalid();
        } catch (RuntimeException malformed) {
            result.reservations.clear();
            result.protectedIds.clear();
            result.pendingReleases.clear();
            result.unreadable = raw.copy();
        }
        return result;
    }

    private void readPendingReleases(Tag raw) {
        if (!(raw instanceof ListTag entries) || entries.size() > MAX_PENDING
                || entries.getElementType() != Tag.TAG_COMPOUND
                && !(entries.isEmpty() && entries.getElementType() == Tag.TAG_END)) throw invalid();
        for (int index = 0; index < entries.size(); index++) {
            CompoundTag entry = entries.getCompound(index);
            if (entry.getAllKeys().size() != 2 || !entry.hasUUID("id") || !validId(entry.getUUID("id"))
                    || !(entry.get("accounts") instanceof ListTag accounts) || accounts.isEmpty()
                    || accounts.size() > MAX_SOURCES || accounts.getElementType() != Tag.TAG_COMPOUND) throw invalid();
            UUID id = entry.getUUID("id");
            Reservation reservation = reservations.get(id);
            if (reservation == null || reservation.phase() != Phase.COMPLETING && reservation.phase() != Phase.COMPLETED
                    && reservation.phase() != Phase.REFUNDING && reservation.phase() != Phase.REFUNDED
                    || pendingReleases.containsKey(id)) throw invalid();
            Set<UUID> decoded = new LinkedHashSet<>();
            for (int sourceIndex = 0; sourceIndex < accounts.size(); sourceIndex++) {
                CompoundTag source = accounts.getCompound(sourceIndex);
                if (source.getAllKeys().size() != 1 || !source.hasUUID("id") || !validId(source.getUUID("id"))) throw invalid();
                UUID account = source.getUUID("id");
                if (!decoded.add(account) || reservation.allocations().stream().noneMatch(allocation ->
                        allocation.source().account().equals(account) && allocation.step() != Step.PLANNED
                                && allocation.step() != Step.SKIPPED)) throw invalid();
            }
            pendingReleases.put(id, decoded);
        }
    }

    private static CraftingQuantity readAmount(CompoundTag tag) {
        CraftingQuantity amount = CraftingQuantity.fromTag(tag);
        if (!tag.equals(amount.toTag())) throw invalid();
        return amount;
    }

    private static boolean valid(Reservation reservation) {
        if (!reservation.amount().isWholeNumber() || reservation.allocations().size() > MAX_SOURCES) return false;
        CraftingQuantity total = CraftingQuantity.zero();
        var accounts = new HashSet<UUID>();
        for (Allocation allocation : reservation.allocations()) {
            if (allocation.amount().isZero() || !accounts.add(allocation.source().account())) return false;
            boolean validStep = switch (reservation.phase()) {
                case PREPARED -> allocation.step() == Step.PLANNED;
                case RESERVING -> allocation.step() == Step.PLANNED || allocation.step() == Step.DEBITING || allocation.step() == Step.DEBITED;
                case RESERVED -> allocation.step() == Step.DEBITED;
                case REFUNDING -> allocation.step() != Step.COMPLETED;
                case REFUNDED -> allocation.step() == Step.REFUNDED || allocation.step() == Step.SKIPPED;
                case COMPLETING -> allocation.step() == Step.DEBITED || allocation.step() == Step.COMPLETED;
                case COMPLETED -> allocation.step() == Step.COMPLETED;
            };
            if (!validStep) return false;
            total = total.add(allocation.amount());
        }
        return total.equals(reservation.amount());
    }

    private static boolean matches(Receipt receipt, UUID transaction, Allocation allocation) {
        return receipt.id().equals(transaction) && receipt.amount().equals(allocation.amount())
                && receipt.input().equals(ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "processing_energy_fe"));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid processing energy reservation data");
    }

    public enum Kind { SPHERE, HUB, PORT }
    public enum Step { PLANNED, DEBITING, DEBITED, REFUNDED, SKIPPED, COMPLETED }
    public enum Phase {
        PREPARED, RESERVING, RESERVED, REFUNDING, REFUNDED, COMPLETING, COMPLETED;
        public boolean finished() { return this == REFUNDED || this == COMPLETED; }
    }
    public enum Blocked { NONE, UNKNOWN_REQUEST, INVALID_REQUEST, INVALID_TRANSITION, UNREADABLE, SOURCE_UNAVAILABLE, RECEIPT_CONFLICT }

    public record Source(Kind kind, ResourceLocation dimension, long position, String sphere, UUID account) {
        public Source {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(dimension, "dimension");
            Objects.requireNonNull(account, "account");
            if (!validId(account) || dimension.getPath().isEmpty() || sphere == null || sphere.length() > 256
                    || kind == Kind.SPHERE && (sphere.isBlank() || position != 0
                    || !dimension.equals(ResourceLocation.withDefaultNamespace("overworld")))
                    || kind != Kind.SPHERE && !sphere.isEmpty()) throw invalid();
        }
    }

    public record Snapshot(Source source, CraftingQuantity available) {
        public Snapshot {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(available, "available");
        }
    }

    public record Allocation(Source source, CraftingQuantity amount, Step step) {
        public Allocation {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(step, "step");
        }
    }

    public record Reservation(UUID id, CraftingQuantity amount, Phase phase, List<Allocation> allocations) {
        public Reservation {
            Objects.requireNonNull(id, "id");
            if (!validId(id)) throw invalid();
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(phase, "phase");
            allocations = List.copyOf(allocations);
        }
        private Reservation withPhase(Phase phase) { return new Reservation(id, amount, phase, allocations); }
        private Reservation withStep(int index, Step step) {
            List<Allocation> updated = new ArrayList<>(allocations);
            Allocation allocation = updated.get(index);
            updated.set(index, new Allocation(allocation.source(), allocation.amount(), step));
            return new Reservation(id, amount, phase, updated);
        }
    }

    public record Result(Phase phase, Blocked blocked) {
        public boolean reserved() { return phase == Phase.RESERVED && blocked == Blocked.NONE; }
    }

    public interface Account {
        Receipt receipt(UUID transaction);
        boolean apply(UUID transaction, BigNumber amount, Action action);
        default boolean protect(UUID transaction) { return true; }
        default boolean release(UUID transaction) { return true; }
    }

    @FunctionalInterface
    public interface Resolver { Account resolve(Source source); }
}
