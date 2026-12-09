package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchSourceAllocator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchOutputRouter;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchRequestRecovery;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CompiledWorkbenchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingPlanSession;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.PlanningFallback;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlanner;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchCompressionChain;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchMaterialPlan;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Transfer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

public final class DysonWorkbenchBatchExecutor {
    private static final int MAX_PLAN_NODES = 4096;
    private static final int MAX_OUTPUT_TRANSFERS_PER_CALL = 128;
    private static final long PLAN_BUDGET_NANOS = 25_000_000L;
    private static final Logger LOGGER = LogUtils.getLogger();

    private DysonWorkbenchBatchExecutor() {
    }

    static boolean hasBatchUnits(IGrid grid) {
        boolean crafting = false;
        boolean parallel = false;
        for (var machineClass : grid.getMachineClasses()) {
            if (!CraftingBlockEntity.class.isAssignableFrom(machineClass)) continue;
            for (var node : grid.getMachineNodes(machineClass)) {
                if (node.getGrid() != grid || !node.isActive()
                        || !(node.getOwner() instanceof CraftingBlockEntity unit)
                        || unit.isRemoved() || unit.getActionableNode() != node) continue;
                var state = unit.getBlockState();
                crafting |= DysonCraftingUnitBlock.isSymbolicCraftingUnit(state);
                parallel |= DysonCraftingUnitBlock.isSymbolicParallelUnit(state);
                if (crafting && parallel) return true;
            }
        }
        for (var cpu : grid.getCraftingService().getCpus()) {
            if (!(cpu instanceof CraftingCPUCluster cluster) || cluster.isDestroyed()
                    || !cluster.isActive() || cluster.getGrid() != grid) continue;
            var members = cluster.getBlockEntities();
            while (members.hasNext()) {
                var unit = members.next();
                if (unit.isRemoved() || unit.getCluster() != cluster) continue;
                var state = unit.getBlockState();
                crafting |= DysonCraftingUnitBlock.isSymbolicCraftingUnit(state);
                parallel |= DysonCraftingUnitBlock.isSymbolicParallelUnit(state);
                if (crafting && parallel) return true;
            }
        }
        return false;
    }

    static CompiledWorkbenchPlan<AEItemKey> planNewOutput(
            AEItemKey output, CraftingQuantity requested, Map<AEItemKey, CraftingQuantity> available,
            Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> loader) {
        return planMaterials(output, requested, available, loader).plan().compile();
    }

    static WorkbenchMaterialPlan<AEItemKey> planMaterials(
            AEItemKey output, CraftingQuantity requested, Map<AEItemKey, CraftingQuantity> available,
            Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> loader) {
        Map<AEItemKey, CraftingQuantity> inputs = new LinkedHashMap<>(available);
        inputs.remove(output);
        if (loader instanceof DysonWorkbenchPatterns.Loader indexed) {
            var base = indexed.compressionBase(output, inputs);
            if (base != null) {
                int tier = com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem
                        .getLevel(output.getReadOnlyStack()).intValueExact();
                return WorkbenchCompressionChain.planVerified(output, base, tier, requested, inputs);
            }
        }
        Map<String, WorkbenchRecipe<AEItemKey>> recipes = new LinkedHashMap<>();
        Map<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> cached = new LinkedHashMap<>();
        Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> tracked = key -> cached.computeIfAbsent(key, item -> {
            List<WorkbenchRecipe<AEItemKey>> candidates = loader.apply(item);
            candidates.forEach(recipe -> recipes.put(recipe.id(), recipe));
            return candidates;
        });
        if (BatchItemIdentity.isSupportedCompression(output)) {
            var chain = WorkbenchCompressionChain.plan(output, requested, inputs, tracked);
            if (chain != null) return chain;
        }
        var plan = new WorkbenchBatchPlanner<AEItemKey>(tracked).plan(output, requested, inputs,
                new CraftingPlanSession<>(MAX_PLAN_NODES, PLAN_BUDGET_NANOS));
        return WorkbenchMaterialPlan.from(plan, available, recipes);
    }

    public static Result execute(ServerLevel level, IGrid grid, IActionSource source,
                                 UUID owner, UUID terminal, UUID requestId,
                                 AEItemKey output, CraftingQuantity requested) {
        return execute(level, grid, source, DysonBatchRequestSavedData.get(level),
                owner, terminal, requestId, output, requested);
    }

    static Result execute(Level level, IGrid grid, IActionSource source,
                          DysonBatchRequestSavedData journal, UUID owner, UUID terminal, UUID requestId,
                          AEItemKey output, CraftingQuantity requested) {
        if (level == null || grid == null || source == null || owner == null || terminal == null
                || journal == null || requestId == null || output == null
                || !BatchItemIdentity.supported(output)
                || requested == null || requested.signum() <= 0) return Result.rejected("invalid");

        Request previous = journal.get(requestId);
        if (previous != null) {
            if (!matches(previous, owner, terminal) || !previous.output().equals(BatchItemIdentity.token(output))
                    || !previous.requested().equals(requested)) return Result.rejected("invalid");
            return resume(grid, source, journal, owner, terminal, requestId);
        }

        if (!grid.getEnergyService().isNetworkPowered()) return Result.rejected("power");

        DysonNetworkBatchSources.Snapshot snapshot;
        CompiledWorkbenchPlan<AEItemKey> plan;
        try {
            snapshot = DysonNetworkBatchSources.snapshot(grid, source);
            var recipeLoader = DysonWorkbenchPatterns.loader(level, grid);
            plan = planNewOutput(output, requested, snapshot.available(), recipeLoader);
        } catch (PlanningFallback | ArithmeticException failure) {
            LOGGER.debug("Dyson workbench planning rejected {} x {}: {}", requested, output, failure.getMessage());
            return Result.rejected(planningFailureStatus(failure));
        } catch (IllegalStateException unavailable) {
            return Result.rejected("network");
        }
        if (!plan.requiresExecution()) return new Result("stocked", requestId, "");
        return executePrepared(grid, source, journal, owner, terminal, requestId, plan, snapshot);
    }

    static Result executePrepared(IGrid grid, IActionSource source, DysonBatchRequestSavedData journal,
                                  UUID owner, UUID terminal, UUID requestId,
                                  CompiledWorkbenchPlan<AEItemKey> plan,
                                  DysonNetworkBatchSources.Snapshot snapshot) {
        if (journal.get(requestId) != null) return result(journal.get(requestId));
        var allocation = BatchSourceAllocator.allocate(plan.inputDebits(), snapshot.sources());
        if (allocation.isEmpty()) {
            return Result.rejected("inputs");
        }
        for (var claim : allocation.orElseThrow().claims()) {
            var origin = claim.source().token();
            if (!origin.permits(claim.source().key(), claim.amount(), true, source)) {
                return Result.rejected("inputs");
            }
        }
        Request request = journal.prepare(requestId, owner, terminal, BatchItemIdentity.token(plan.target()), plan.requestedAmount(),
                amounts(plan.inputDebits()), amounts(plan.finalOutputs()));
        journal.put(request.withState(State.EXTRACTING));
        try {
            for (var claim : allocation.orElseThrow().claims()) {
                request = journal.get(requestId);
                var origin = claim.source().token();
                Transfer transfer = transfer(request, origin.locator(true),
                        BatchItemIdentity.token(claim.source().key()), claim.amount(), true);
                journal.put(request.start(transfer));
                CraftingQuantity extracted;
                if (origin.cell() != null) {
                    boolean accepted = !transfer.cell().isEmpty() && apply(origin, transfer);
                    extracted = accepted ? claim.amount() : CraftingQuantity.zero();
                } else {
                    extracted = CraftingQuantity.of(origin.storage().extract(claim.source().key(),
                            finite(claim.amount()), Actionable.MODULATE, source));
                }
                request = journal.get(requestId).finish(extracted);
                journal.put(request);
                if (extracted.compareTo(claim.amount()) != 0) {
                    journal.put(request.withState(State.REFUND_PENDING));
                    return deliver(grid, source, journal, requestId);
                }
            }
            journal.put(journal.get(requestId).withState(State.OUTPUT_PENDING));
            return deliver(grid, source, journal, requestId);
        } catch (RuntimeException failure) {
            return interrupted(journal, requestId, failure);
        } finally {
            grid.getStorageService().invalidateCache();

        }
    }

    public static Result resume(ServerLevel level, IGrid grid, IActionSource source,
                                UUID owner, UUID terminal, UUID requestId) {
        return resume(grid, source, DysonBatchRequestSavedData.get(level), owner, terminal, requestId);
    }

    static Result resume(IGrid grid, IActionSource source,
                                 DysonBatchRequestSavedData journal, UUID owner, UUID terminal, UUID requestId) {
        if (grid == null || source == null || owner == null || terminal == null
                || journal == null || requestId == null) return Result.rejected("invalid");
        Request request = journal.get(requestId);
        if (request == null || !matches(request, owner, terminal)) return Result.rejected("invalid");

        if (!request.state().pending()) return result(request);
        if (request.state() == State.NEEDS_REVIEW) return result(request);
        if (!grid.getEnergyService().isNetworkPowered()) return new Result("power", requestId, "");
        try {
            if (!recoverInFlight(grid, source, journal, requestId)) return result(journal.get(requestId));
            request = journal.get(requestId);
            journal.put(BatchRequestRecovery.afterExtraction(request));
            return deliver(grid, source, journal, requestId);
        } catch (RuntimeException failure) {
            return interrupted(journal, requestId, failure);
        } finally {
            grid.getStorageService().invalidateCache();

        }
    }

    static boolean recoverInFlight(IGrid grid, IActionSource source,
                                    DysonBatchRequestSavedData journal, UUID requestId) {
        Request request = journal.get(requestId);
        Transfer current = request.inFlight();
        if (current == null) return true;
        if (!current.cell().startsWith("dyson-cell/")) {
            journal.put(request.withState(State.NEEDS_REVIEW));
            return false;
        }
        var mounts = DysonNetworkBatchSources.mounts(grid).stream()
                .filter(candidate -> candidate.locator(false).equals(current.cell())).toList();
        if (mounts.isEmpty()) return false;
        if (mounts.size() != 1 || !mounts.get(0).cell().hasBatchReceipt(current.id())) {
            journal.put(request.withState(State.NEEDS_REVIEW));
            return false;
        }
        journal.put(request.finish(current.amount()));
        return true;
    }

    public static Result cancel(ServerLevel level, IGrid grid, IActionSource source,
                                UUID owner, UUID terminal, UUID requestId) {
        if (level == null) return Result.rejected("invalid");
        return cancel(level, grid, source, DysonBatchRequestSavedData.get(level), owner, terminal, requestId);
    }

    static Result cancel(Level level, IGrid grid, IActionSource source,
                         DysonBatchRequestSavedData journal, UUID owner, UUID terminal, UUID requestId) {
        if (level == null || grid == null || source == null || owner == null || terminal == null
                || journal == null || requestId == null) return Result.rejected("invalid");
        Request request = journal.get(requestId);
        if (request == null || !matches(request, owner, terminal)) return Result.rejected("invalid");
        if (request.state() == State.OUTPUT_PENDING) return result(request);
        try {
            if (request.inFlight() != null) {
                if (!grid.getEnergyService().isNetworkPowered()) return result(request);
                if (!recoverInFlight(grid, source, journal, requestId)) return result(journal.get(requestId));
            }
            request = journal.get(requestId);
            Request cancelled = BatchRequestRecovery.cancel(request);
            if (cancelled == request) return result(request);
            journal.put(cancelled);
            if (!grid.getEnergyService().isNetworkPowered()) return result(cancelled);
            return deliver(grid, source, journal, requestId);
        } catch (RuntimeException failure) {
            return interrupted(journal, requestId, failure);
        } finally {
            grid.getStorageService().invalidateCache();

        }
    }

    public static List<Request> pending(ServerLevel level, UUID owner, UUID terminal) {
        if (level == null || owner == null || terminal == null) return List.of();
        return DysonBatchRequestSavedData.get(level).pending(owner, terminal);
    }

    static Result deliver(IGrid grid, IActionSource source,
                          DysonBatchRequestSavedData journal, UUID requestId) {
        int transfers = 0;
        Request initial = journal.get(requestId);
        if (initial.inFlight() != null || initial.state() != State.OUTPUT_PENDING
                && initial.state() != State.REFUND_PENDING) return result(initial);
        boolean refund = initial.state() == State.REFUND_PENDING;
        var outstanding = refund ? initial.escrow() : initial.remaining();
        var mounts = DysonNetworkBatchSources.mounts(grid);
        for (ResourceLocation item : outstanding.keySet()) {
            AEItemKey key = BatchItemIdentity.resolve(item);
            if (key == null) continue;
            var destinations = mounts.stream().map(mount -> new BatchOutputRouter.Destination<>(
                    mount, mount.priority(), mount.storage().isPreferredStorageFor(key, source))).toList();
            for (var route : BatchOutputRouter.ordered(destinations)) {
                Request request = journal.get(requestId);
                CraftingQuantity amount = (refund ? request.escrow() : request.remaining())
                        .getOrDefault(item, CraftingQuantity.zero());
                if (amount.isZero()) break;
                var mount = route.storage();
                boolean exact = mount.cell() != null;
                if (exact) {
                    if (!mount.permits(key, amount, false, source)) continue;
                } else {
                    long bounded = finite(amount);
                    if (bounded <= 0L) continue;
                    long simulated = mount.storage().insert(key, bounded, Actionable.SIMULATE, source);
                    if (simulated <= 0L) continue;
                    amount = CraftingQuantity.of(simulated);
                }
                if (transfers++ >= MAX_OUTPUT_TRANSFERS_PER_CALL) return result(request);
                String locator = mount.locator(true);
                if (exact && locator.isEmpty()) continue;
                Transfer transfer = transfer(request, locator, item, amount, false);
                journal.put(request.start(transfer));
                CraftingQuantity accepted = exact
                        ? apply(mount, transfer) ? amount : CraftingQuantity.zero()
                        : CraftingQuantity.of(mount.storage().insert(key, finite(amount), Actionable.MODULATE, source));
                journal.put(journal.get(requestId).finish(accepted));
            }
        }
        Request request = journal.get(requestId);
        if ((refund ? request.escrow() : request.remaining()).isEmpty()) {
            journal.put(request.withState(refund ? State.ROLLED_BACK : State.COMMITTED));
        }
        return result(journal.get(requestId));
    }

    private static boolean apply(DysonNetworkBatchSources.Mount mount, Transfer transfer) {
        return mount.cell().applyBatchTransfer(transfer.id(), transfer.item(),
                DysonStorageAmount.fromLedger(transfer.amount().toFluxValue()), transfer.debit());
    }

    private static Transfer transfer(Request request, String cell, ResourceLocation key,
                                     CraftingQuantity amount, boolean debit) {
        UUID id = UUID.nameUUIDFromBytes((request.id() + "/" + request.operation())
                .getBytes(StandardCharsets.UTF_8));
        return new Transfer(id, cell, key, amount, debit);
    }

    private static Result interrupted(DysonBatchRequestSavedData journal, UUID id, RuntimeException failure) {
        LOGGER.error("Dyson workbench order {} interrupted", id, failure);
        Request request = journal.get(id);
        if (request.inFlight() != null && request.inFlight().cell().isEmpty()) {
            journal.put(request.withState(State.NEEDS_REVIEW));
        }
        return result(journal.get(id));
    }

    static String planningFailureStatus(RuntimeException failure) {
        return failure instanceof PlanningFallback fallback
                && fallback.reason() == PlanningFallback.Reason.MISSING_INPUTS ? "inputs" : "recipe";
    }

    private static boolean matches(Request request, UUID owner, UUID terminal) {
        return request.owner().equals(owner) && request.terminal().equals(terminal);
    }

    private static long finite(CraftingQuantity amount) {
        return BatchOutputRouter.ordinaryAmount(amount);
    }

    private static Map<ResourceLocation, CraftingQuantity> amounts(Map<AEItemKey, CraftingQuantity> source) {
        Map<ResourceLocation, CraftingQuantity> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(BatchItemIdentity.token(key), value));
        return Map.copyOf(result);
    }

    private static Result result(Request request) {
        String status = switch (request.state()) {
            case COMMITTED -> "committed";
            case ROLLED_BACK -> "refunded";
            case NEEDS_REVIEW -> "review";
            case MANUALLY_RESOLVED -> "review_resolved";
            case REFUND_PENDING -> "refund_pending";
            default -> "pending";
        };
        String remaining = (request.state() == State.REFUND_PENDING ? request.escrow() : request.remaining())
                .values().stream().reduce(CraftingQuantity.zero(), CraftingQuantity::add).toString();
        return new Result(status, request.id(), remaining);
    }

    public record Result(String status, UUID requestId, String remaining) {
        static Result rejected(String reason) {
            return new Result(reason, null, "");
        }
    }
}
