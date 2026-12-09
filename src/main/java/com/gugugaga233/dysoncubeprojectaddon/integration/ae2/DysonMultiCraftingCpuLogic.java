package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingLink;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.crafting.execution.ElapsedTimeTracker;
import appeng.hooks.ticking.TickHandler;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import appeng.util.Platform;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.NetworkWorkbenchCraftingPlan;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;

public final class DysonMultiCraftingCpuLogic extends CraftingCpuLogic {
    public static final int MAX_SESSIONS = 64;
    private static final String SESSIONS = "DysonWorkbenchSessions";
    private final CraftingCPUCluster cpu;
    private final Predicate<ICraftingPlan> workbenchPlans;
    private final List<Session> sessions = new ArrayList<>();
    private final Set<Consumer<AEKey>> listeners = new HashSet<>();
    private long primaryBytes;
    private IGrid attachedGrid;
    private final int[] dispatchHistory = new int[3];
    private boolean dispatching;
    private int dispatchBudget;
    private int roundRobinStart;

    public DysonMultiCraftingCpuLogic(CraftingCPUCluster cpu) {
        this(cpu, plan -> {
            var grid = cpu.getGrid();
            var service = grid != null && grid.getCraftingService() instanceof CraftingService crafting
                    ? crafting : null;
            return DysonWorkbenchPatterns.isWorkbenchPlan(plan, cpu.getLevel(), grid, service);
        });
    }

    DysonMultiCraftingCpuLogic(CraftingCPUCluster cpu, Predicate<ICraftingPlan> workbenchPlans) {
        super(cpu);
        this.cpu = cpu;
        this.workbenchPlans = java.util.Objects.requireNonNull(workbenchPlans);
    }

    public int dispatchBudget(int requested) {
        return dispatching ? Math.max(0, Math.min(requested, dispatchBudget)) : requested;
    }

    public void recordDispatch(int dispatched) {
        if (dispatching) dispatchBudget = Math.max(0, dispatchBudget - Math.max(0, dispatched));
    }

    public long availableSessionBytes() {
        long available = cpu.getAvailableStorage();
        if (super.hasJob() || !super.getInventory().list.isEmpty()) {
            available = Math.max(0, available - Math.min(available, primaryBytes));
        }
        for (var session : sessions) {
            available = Math.max(0, available - Math.min(available, session.bytes()));
        }
        return available;
    }

    public boolean canSubmit(ICraftingPlan plan) {
        if (plan == null || plan.simulation()) return false;
        var grid = cpu.getGrid();
        boolean supported = plan instanceof NetworkWorkbenchCraftingPlan networkPlan
                ? networkPlan.grid() == grid && DysonWorkbenchBatchExecutor.hasBatchUnits(grid)
                : DysonWorkbenchParallelBridge.enabled(cpu, true) && workbenchPlans.test(plan);
        return supported
                && sessions.size() + (super.hasJob() ? 1 : 0) < MAX_SESSIONS
                && plan.bytes() >= 0 && plan.bytes() <= availableSessionBytes();
    }

    @Override
    public ICraftingSubmitResult trySubmitJob(IGrid grid, ICraftingPlan plan, IActionSource source,
                                              ICraftingRequester requester) {
        if (!cpu.isActive() || cpu.isDestroyed() || cpu.getGrid() != grid) return CraftingSubmitResult.CPU_OFFLINE;
        if (plan == null || plan.simulation() || source == null) return CraftingSubmitResult.INCOMPLETE_PLAN;
        boolean networkPlan = plan instanceof NetworkWorkbenchCraftingPlan;
        if (networkPlan && (requester != null || !canSubmit(plan))) return CraftingSubmitResult.INCOMPLETE_PLAN;
        if (requester == null && source.player().isPresent() && canSubmit(plan)
                && cpu.getLevel() instanceof ServerLevel level) {
            var direct = networkPlan ? (NetworkWorkbenchCraftingPlan) plan
                    : DysonWorkbenchBatchExecutor.calculateNormalPlan(level, grid, source,
                    plan.finalOutput().what(), plan.finalOutput().amount());
            if (direct != null) {
                UUID owner = source.player().orElseThrow().getUUID();
                var result = DysonWorkbenchBatchExecutor.executeNewOutput(level, grid, source, owner,
                        direct.requestId(), direct.execution().target(), direct.execution().requestedAmount());
                if (result.requestId() != null) {
                    NetworkBatchLogic logic = new NetworkBatchLogic(cpu, owner, result.requestId(),
                            direct.finalOutput(), source);
                    var request = logic.request();
                    if (request == null || request.state() != State.PREPARED
                            && request.state() != State.EXTRACTING
                            && request.state() != State.OUTPUT_PENDING
                            && request.state() != State.REFUND_PENDING
                            && request.state() != State.COMMITTED) {
                        return CraftingSubmitResult.INCOMPLETE_PLAN;
                    }
                    listeners.forEach(logic::addListener);
                    if (logic.hasJob() && sessions.stream().noneMatch(session ->
                            session.logic() instanceof NetworkBatchLogic pending
                                    && pending.requestId.equals(result.requestId()))) {
                        sessions.add(new Session(logic, direct.bytes()));
                    }
                    cpu.markDirty();
                    return CraftingSubmitResult.successful(null);
                }
                if (networkPlan) return CraftingSubmitResult.INCOMPLETE_PLAN;
            }
        }
        if (networkPlan) return CraftingSubmitResult.INCOMPLETE_PLAN;
        if (canSubmit(plan)) {
            CraftingCpuLogic logic = new CraftingCpuLogic(cpu);
            listeners.forEach(logic::addListener);
            var result = logic.trySubmitJob(grid, plan, source, requester);
            if (result.successful()) {
                sessions.add(new Session(logic, plan.bytes()));
                cpu.markDirty();
            }
            return result;
        }
        if (hasJob() || !sessions.isEmpty() || !super.getInventory().list.isEmpty()) {
            return CraftingSubmitResult.CPU_BUSY;
        }
        var result = super.trySubmitJob(grid, plan, source, requester);
        if (result.successful()) primaryBytes = Math.max(0, plan.bytes());
        return result;
    }

    @Override
    public void tickCraftingLogic(IEnergyService energy, CraftingService service) {
        var currentGrid = cpu.getGrid();
        if (currentGrid == null || !cpu.isActive() || cpu.isDestroyed()
                || currentGrid.getCraftingService() != service) {
            if (currentGrid == null) attachedGrid = null;
            return;
        }
        if (cpu.getGrid() != attachedGrid) {
            attachedGrid = cpu.getGrid();
            if (attachedGrid != null) {
                if (super.getLastLink() instanceof CraftingLink link && !link.isStandalone()) {
                    service.addLink(link);
                }
                for (var session : sessions) {
                    if (session.logic().getLastLink() instanceof CraftingLink link && !link.isStandalone()) {
                        service.addLink(link);
                    }
                }
            }
        }
        int allowance = DysonCraftingCapacity.remainingParallelAllowance(cpu.getCoProcessors(),
                dispatchHistory[0], dispatchHistory[1], dispatchHistory[2]);
        dispatchBudget = allowance;
        dispatching = true;
        try {
            List<Session> active = List.copyOf(sessions);
            int count = active.size() + 1;
            for (int offset = 0; offset < count; offset++) {
                int slot = (roundRobinStart + offset) % count;
                if (slot == 0) super.tickCraftingLogic(energy, service);
                else active.get(slot - 1).logic().tickCraftingLogic(energy, service);
            }
            roundRobinStart = (roundRobinStart + 1) % count;
        } finally {
            dispatching = false;
            dispatchHistory[2] = dispatchHistory[1];
            dispatchHistory[1] = dispatchHistory[0];
            dispatchHistory[0] = allowance - dispatchBudget;
        }
        if (sessions.removeIf(session -> !session.logic().hasJob()
                && session.logic().getInventory().list.isEmpty())) cpu.markDirty();
        var output = getFinalJobOutput();
        cpu.updateOutput(output);
    }

    @Override
    public boolean hasJob() {
        return super.hasJob() || !super.getInventory().list.isEmpty()
                || sessions.stream().anyMatch(session -> session.logic().hasJob()
                || !session.logic().getInventory().list.isEmpty());
    }

    @Override
    public long insert(AEKey key, long amount, Actionable mode) {
        if (amount <= 0) return 0;
        long remaining = amount;
        long accepted = 0;
        long claim = Math.min(remaining, super.getWaitingFor(key));
        var primaryOutput = super.getFinalJobOutput();
        if (claim > 0 && primaryOutput != null && key.matches(primaryOutput)
                && super.getLastLink() instanceof CraftingLink link && !link.isStandalone()) {
            claim = Math.min(claim, Math.max(0L, link.insert(key, claim, Actionable.SIMULATE)));
        }
        if (claim > 0) {
            accepted += super.insert(key, claim, mode);
            remaining -= claim;
        }
        for (var session : List.copyOf(sessions)) {
            if (remaining == 0) break;
            claim = Math.min(remaining, session.logic().getWaitingFor(key));
            if (claim <= 0) continue;
            var output = session.logic().getFinalJobOutput();
            if (output != null && key.matches(output)
                    && session.logic().getLastLink() instanceof CraftingLink link
                    && !link.isStandalone()) {
                long deliverable = link.insert(key, claim, Actionable.SIMULATE);
                if (deliverable <= 0) continue;
                claim = Math.min(claim, deliverable);
            }
            accepted += session.logic().insert(key, claim, mode);
            remaining -= claim;
        }
        return accepted;
    }

    public List<UUID> pending() {
        List<UUID> result = new ArrayList<>();
        if (super.hasJob() && super.getLastLink() != null
                && !super.getLastLink().isDone() && !super.getLastLink().isCanceled()) {
            result.add(super.getLastLink().getCraftingID());
        }
        for (var session : sessions) {
            if (session.logic().hasJob() && session.logic().getLastLink() != null
                    && !session.logic().getLastLink().isDone()
                    && !session.logic().getLastLink().isCanceled()) {
                result.add(session.logic().getLastLink().getCraftingID());
            }
        }
        return List.copyOf(result);
    }

    public List<Order> orders() {
        List<Order> result = new ArrayList<>();
        if (super.hasJob() && super.getLastLink() != null && super.getFinalJobOutput() != null
                && !super.getLastLink().isDone() && !super.getLastLink().isCanceled()) {
            result.add(new Order(super.getLastLink().getCraftingID(), super.getFinalJobOutput(),
                    CraftingQuantity.of(super.getFinalJobOutput().amount()), super.isJobSuspended(), true));
        }
        for (var session : sessions) {
            CraftingCpuLogic logic = session.logic();
            ICraftingLink link = logic.getLastLink();
            GenericStack output = logic.getFinalJobOutput();
            if (!logic.hasJob() || link == null || output == null || link.isDone() || link.isCanceled()) continue;
            CraftingQuantity amount = CraftingQuantity.of(output.amount());
            boolean cancellable = true;
            if (logic instanceof NetworkBatchLogic batch) {
                var request = batch.request();
                if (request != null) amount = request.requested();
                cancellable = request != null && (request.state() == State.PREPARED
                        || request.state() == State.EXTRACTING);
            }
            result.add(new Order(link.getCraftingID(), output, amount, logic.isJobSuspended(), cancellable));
        }
        return List.copyOf(result);
    }

    public boolean setSuspended(UUID id, boolean suspended) {
        if (id == null) return false;
        if (super.hasJob() && super.getLastLink() != null && !super.getLastLink().isDone()
                && !super.getLastLink().isCanceled() && id.equals(super.getLastLink().getCraftingID())) {
            super.setJobSuspended(suspended);
            cpu.markDirty();
            return true;
        }
        for (var session : sessions) {
            CraftingCpuLogic logic = session.logic();
            ICraftingLink link = logic.getLastLink();
            if (logic.hasJob() && link != null && !link.isDone() && !link.isCanceled()
                    && id.equals(link.getCraftingID())) {
                logic.setJobSuspended(suspended);
                cpu.markDirty();
                return true;
            }
        }
        return false;
    }

    public record Order(UUID id, GenericStack output, CraftingQuantity amount,
                        boolean suspended, boolean cancellable) {
    }

    public boolean cancel(UUID id) {
        if (id == null) return false;
        if (super.getLastLink() != null && id.equals(super.getLastLink().getCraftingID())) {
            super.cancel();
            cpu.markDirty();
            return true;
        }
        for (var session : List.copyOf(sessions)) {
            if (session.logic().getLastLink() != null
                    && id.equals(session.logic().getLastLink().getCraftingID())) {
                session.logic().cancel();
                cpu.markDirty();
                return true;
            }
        }
        return false;
    }

    @Override
    public void cancel() {
        if (super.hasJob()) {
            super.cancel();
            cpu.markDirty();
        } else {
            for (var session : List.copyOf(sessions)) {
                if (session.logic().hasJob()) {
                    session.logic().cancel();
                    cpu.markDirty();
                    break;
                }
            }
        }
    }

    public void breakSessions(Level level, BlockPos position) {
        for (var session : List.copyOf(sessions)) {
            session.logic().cancel();
            var inventory = session.logic().getInventory();
            for (var entry : inventory.list) {
                List<ItemStack> drops = new ArrayList<>();
                entry.getKey().addDrops(entry.getLongValue(), drops, level, position);
                Platform.spawnDrops(level, position, drops);
            }
            inventory.clear();
        }
        sessions.clear();
    }

    private CraftingCpuLogic visibleSession() {
        for (var session : sessions) if (session.logic().hasJob()) return session.logic();
        return null;
    }

    @Override
    public GenericStack getFinalJobOutput() {
        var primary = super.getFinalJobOutput();
        var visible = visibleSession();
        return primary != null ? primary : visible == null ? null : visible.getFinalJobOutput();
    }

    @Override
    public ElapsedTimeTracker getElapsedTimeTracker() {
        var visible = visibleSession();
        return super.hasJob() || visible == null ? super.getElapsedTimeTracker() : visible.getElapsedTimeTracker();
    }

    @Override
    public ICraftingLink getLastLink() {
        var visible = visibleSession();
        return super.hasJob() || visible == null ? super.getLastLink() : visible.getLastLink();
    }

    @Override
    public boolean isJobSuspended() {
        var visible = visibleSession();
        return super.hasJob() || visible == null ? super.isJobSuspended() : visible.isJobSuspended();
    }

    @Override
    public void setJobSuspended(boolean suspended) {
        var visible = visibleSession();
        if (super.hasJob() || visible == null) super.setJobSuspended(suspended);
        else visible.setJobSuspended(suspended);
        cpu.markDirty();
    }

    @Override
    public long getLastModifiedOnTick() {
        long latest = super.getLastModifiedOnTick();
        for (var session : sessions) latest = Math.max(latest, session.logic().getLastModifiedOnTick());
        return latest;
    }

    @Override
    public long getStored(AEKey key) {
        long amount = super.getStored(key);
        for (var session : sessions) amount = add(amount, session.logic().getStored(key));
        return amount;
    }

    @Override
    public long getWaitingFor(AEKey key) {
        long amount = super.getWaitingFor(key);
        for (var session : sessions) amount = add(amount, session.logic().getWaitingFor(key));
        return amount;
    }

    @Override
    public long getPendingOutputs(AEKey key) {
        long amount = super.getPendingOutputs(key);
        for (var session : sessions) amount = add(amount, session.logic().getPendingOutputs(key));
        return amount;
    }

    private static long add(long first, long second) {
        return first >= Long.MAX_VALUE - second ? Long.MAX_VALUE : first + second;
    }

    @Override
    public void getAllWaitingFor(Set<AEKey> waiting) {
        super.getAllWaitingFor(waiting);
        for (var session : sessions) session.logic().getAllWaitingFor(waiting);
    }

    @Override
    public void getAllItems(KeyCounter out) {
        KeyCounter combined = new KeyCounter();
        super.getAllItems(combined);
        for (var session : sessions) {
            KeyCounter items = new KeyCounter();
            session.logic().getAllItems(items);
            for (var entry : items) combined.set(entry.getKey(), add(combined.get(entry.getKey()), entry.getLongValue()));
        }
        for (var entry : combined) out.set(entry.getKey(), add(out.get(entry.getKey()), entry.getLongValue()));
    }

    @Override
    public boolean isCantStoreItems() {
        return super.isCantStoreItems() || sessions.stream().anyMatch(session -> session.logic().isCantStoreItems());
    }

    @Override
    public void addListener(Consumer<AEKey> listener) {
        super.addListener(listener);
        listeners.add(listener);
        for (var session : sessions) session.logic().addListener(listener);
    }

    @Override
    public void removeListener(Consumer<AEKey> listener) {
        super.removeListener(listener);
        listeners.remove(listener);
        for (var session : sessions) session.logic().removeListener(listener);
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        data.putLong("DysonPrimaryBytes", primaryBytes);
        ListTag saved = new ListTag();
        for (var session : sessions) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("bytes", session.bytes());
            session.logic().writeToNBT(entry, registries);
            saved.add(entry);
        }
        data.put(SESSIONS, saved);
    }

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        sessions.clear();
        super.readFromNBT(data, registries);
        primaryBytes = data.contains("DysonPrimaryBytes", Tag.TAG_LONG)
                ? Math.max(0, data.getLong("DysonPrimaryBytes"))
                : super.hasJob() ? cpu.getAvailableStorage() : 0;
        ListTag saved = data.getList(SESSIONS, Tag.TAG_COMPOUND);
        for (int index = 0; index < saved.size(); index++) {
            CompoundTag entry = saved.getCompound(index);
            CraftingCpuLogic logic = entry.hasUUID("DysonNetworkBatchRequest")
                    ? new NetworkBatchLogic(cpu, entry.getUUID("DysonNetworkBatchOwner"),
                    entry.getUUID("DysonNetworkBatchRequest"),
                    GenericStack.readTag(registries, entry.getCompound("DysonNetworkBatchOutput")), cpu.getSrc())
                    : new CraftingCpuLogic(cpu);
            listeners.forEach(logic::addListener);
            logic.readFromNBT(entry, registries);
            sessions.add(new Session(logic, Math.max(0, entry.getLong("bytes"))));
        }
        attachedGrid = null;
    }

    private record Session(CraftingCpuLogic logic, long bytes) {
    }

    interface BatchRequestAccess {
        DysonBatchRequestSavedData.Request request();

        long gameTime();

        void resume(IGrid grid);

        void cancel(IGrid grid);
    }

    static final class NetworkBatchLogic extends CraftingCpuLogic {
        private final CraftingCPUCluster cpu;
        private final UUID owner;
        private final UUID requestId;
        private final GenericStack output;
        private final BatchRequestAccess requests;
        private final CraftingLink link;
        private final ElapsedTimeTracker timer = new ElapsedTimeTracker();
        private final Set<Consumer<AEKey>> requestListeners = new HashSet<>();
        private boolean suspended;
        private boolean cancelRequested;
        private long lastAttempt = Long.MIN_VALUE;
        private long lastRequestChangeTick;
        private DysonBatchRequestSavedData.Request lastRequest;

        private NetworkBatchLogic(CraftingCPUCluster cpu, UUID owner, UUID requestId,
                                  GenericStack output, IActionSource source) {
            this(cpu, owner, requestId, output, new BatchRequestAccess() {
                @Override
                public DysonBatchRequestSavedData.Request request() {
                    return cpu.getLevel() instanceof ServerLevel level
                            ? DysonBatchRequestSavedData.get(level).get(requestId) : null;
                }

                @Override
                public long gameTime() {
                    return cpu.getLevel() instanceof ServerLevel level ? level.getGameTime() : -1;
                }

                @Override
                public void resume(IGrid grid) {
                    if (cpu.getLevel() instanceof ServerLevel level) {
                        DysonWorkbenchBatchExecutor.resume(level, grid, source, owner,
                                DysonWorkbenchBatchExecutor.normalTerminal(owner), requestId);
                    }
                }

                @Override
                public void cancel(IGrid grid) {
                    if (cpu.getLevel() instanceof ServerLevel level) {
                        DysonWorkbenchBatchExecutor.cancel(level, grid, source, owner,
                                DysonWorkbenchBatchExecutor.normalTerminal(owner), requestId);
                    }
                }
            });
        }

        NetworkBatchLogic(CraftingCPUCluster cpu, UUID owner, UUID requestId,
                          GenericStack output, BatchRequestAccess requests) {
            super(cpu);
            this.cpu = cpu;
            this.owner = owner;
            this.requestId = requestId;
            this.output = java.util.Objects.requireNonNull(output, "saved batch output");
            this.requests = java.util.Objects.requireNonNull(requests);
            CompoundTag linkData = new CompoundTag();
            linkData.putUUID("craftId", requestId);
            linkData.putBoolean("standalone", true);
            linkData.putBoolean("req", false);
            this.link = new CraftingLink(linkData, cpu) {
                @Override
                public boolean isDone() {
                    var request = request();
                    return request != null && request.state() == State.COMMITTED;
                }

                @Override
                public boolean isCanceled() {
                    var request = request();
                    return request != null && !request.state().pending()
                            && request.state() != State.COMMITTED;
                }

                @Override
                public void cancel() {
                    NetworkBatchLogic.this.cancel();
                }
            };
            lastRequest = request();
        }

        private DysonBatchRequestSavedData.Request request() {
            return requests.request();
        }

        @Override
        public boolean hasJob() {
            var request = request();
            return request == null || request.state().pending();
        }

        @Override
        public void tickCraftingLogic(IEnergyService energy, CraftingService service) {
            if (!cpu.isActive() || cpu.isDestroyed() || cpu.getGrid() == null || suspended
                    || cpu.getGrid().getCraftingService() != service) return;
            long now = requests.gameTime();
            if (now < 0) return;
            if (lastAttempt != Long.MIN_VALUE && now >= lastAttempt && now - lastAttempt < 10) return;
            lastAttempt = now;
            if (cancelRequested) applyCancellation();
            if (!cancelRequested && hasJob()) requests.resume(cpu.getGrid());
            updateRequest();
        }

        @Override
        public void cancel() {
            cancelRequested = true;
            applyCancellation();
            updateRequest();
            cpu.markDirty();
        }

        private void applyCancellation() {
            if (cpu.getGrid() != null) requests.cancel(cpu.getGrid());
            var request = request();
            if (request != null && (request.state() == State.OUTPUT_PENDING
                    || request.state() == State.REFUND_PENDING || !request.state().pending())) {
                cancelRequested = false;
            }
        }

        private void updateRequest() {
            var current = request();
            if (!java.util.Objects.equals(lastRequest, current)) {
                Set<AEKey> changes = new HashSet<>();
                if (lastRequest != null) addChangedItems(lastRequest, changes);
                if (current != null) addChangedItems(current, changes);
                lastRequest = current;
                lastRequestChangeTick = TickHandler.instance().getCurrentTick();
                for (var listener : List.copyOf(requestListeners)) changes.forEach(listener);
                cpu.markDirty();
            }
        }

        private static void addChangedItems(DysonBatchRequestSavedData.Request request, Set<AEKey> changes) {
            Set<net.minecraft.resources.ResourceLocation> items = new HashSet<>(request.remaining().keySet());
            items.addAll(request.escrow().keySet());
            items.forEach(item -> BuiltInRegistries.ITEM.getOptional(item)
                    .ifPresent(value -> changes.add(appeng.api.stacks.AEItemKey.of(value))));
        }

        @Override
        public void addListener(Consumer<AEKey> listener) {
            super.addListener(listener);
            requestListeners.add(listener);
        }

        @Override
        public void removeListener(Consumer<AEKey> listener) {
            super.removeListener(listener);
            requestListeners.remove(listener);
        }

        @Override
        public long getLastModifiedOnTick() {
            return Math.max(super.getLastModifiedOnTick(), lastRequestChangeTick);
        }

        @Override
        public GenericStack getFinalJobOutput() {
            return hasJob() ? output : null;
        }

        @Override
        public ICraftingLink getLastLink() {
            return link;
        }

        @Override
        public ElapsedTimeTracker getElapsedTimeTracker() {
            return timer;
        }

        @Override
        public boolean isJobSuspended() {
            return suspended;
        }

        @Override
        public void setJobSuspended(boolean value) {
            suspended = value;
            cpu.markDirty();
        }

        @Override
        public boolean isCantStoreItems() {
            var request = request();
            return request != null && (request.state() == State.OUTPUT_PENDING
                    || request.state() == State.REFUND_PENDING);
        }

        @Override
        public long getPendingOutputs(AEKey key) {
            var request = request();
            return request == null || !request.state().pending()
                    || !(key instanceof appeng.api.stacks.AEItemKey)
                    ? 0L : (request.state() == State.REFUND_PENDING ? request.escrow() : request.remaining())
                    .getOrDefault(key.getId(), CraftingQuantity.zero())
                    .toFluxValue().quoteChunk(Long.MAX_VALUE);
        }

        @Override
        public void getAllItems(KeyCounter out) {
            var request = request();
            if (request == null || !request.state().pending()) return;
            (request.state() == State.REFUND_PENDING ? request.escrow() : request.remaining())
                    .forEach((item, amount) -> BuiltInRegistries.ITEM.getOptional(item)
                    .ifPresent(value -> out.set(appeng.api.stacks.AEItemKey.of(value),
                            amount.toFluxValue().quoteChunk(Long.MAX_VALUE))));
        }

        @Override
        public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
            data.putUUID("DysonNetworkBatchOwner", owner);
            data.putUUID("DysonNetworkBatchRequest", requestId);
            data.put("DysonNetworkBatchOutput", GenericStack.writeTag(registries, output));
            data.putBoolean("DysonNetworkBatchSuspended", suspended);
            data.putBoolean("DysonNetworkBatchCancelRequested", cancelRequested);
        }

        @Override
        public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
            suspended = data.getBoolean("DysonNetworkBatchSuspended");
            cancelRequested = data.getBoolean("DysonNetworkBatchCancelRequested");
        }
    }
}
