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
import appeng.crafting.pattern.AECraftingPattern;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import appeng.util.Platform;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class DysonMultiCraftingCpuLogic extends CraftingCpuLogic {
    private static final int MAX_SESSIONS = 64;
    private static final String SESSIONS = "DysonWorkbenchSessions";
    private static final String PRIMARY_BYTES = "DysonPrimaryBytes";
    private final CraftingCPUCluster cpu;
    private final List<Order> orders = new ArrayList<>();
    private final Set<Consumer<AEKey>> listeners = new HashSet<>();
    private final int[] recentOperations = new int[3];
    private IGrid attachedGrid;
    private long primaryBytes;
    private int remainingOperations;
    private int cursor;

    public DysonMultiCraftingCpuLogic(CraftingCPUCluster cpu) {
        super(cpu);
        this.cpu = cpu;
    }

    public boolean canJoin(ICraftingPlan plan) {
        boolean primaryOccupied = super.hasJob() || !getInventory().list.isEmpty();
        if (plan == null || plan.simulation() || plan.bytes() < 0 || plan.patternTimes().isEmpty()
                || !cpu.isActive() || cpu.isDestroyed() || orders.size() + (primaryOccupied ? 1 : 0) >= MAX_SESSIONS) {
            return false;
        }
        var grid = cpu.getGrid();
        if (grid == null || !hasParallelUnit()) return false;
        long free = cpu.getAvailableStorage();
        if (primaryOccupied) free -= Math.min(free, primaryBytes);
        for (var order : orders) free -= Math.min(free, order.bytes());
        return plan.bytes() <= free && plan.patternTimes().entrySet().stream().allMatch(entry -> {
            var pattern = entry.getKey();
            return entry.getValue() > 0 && (pattern.getClass() == AECraftingPattern.class
                    || pattern.getClass() == CompressionPatternDetails.class)
                    && grid.getCraftingService().getCraftingFor(pattern.getPrimaryOutput().what()).contains(pattern);
        });
    }

    private boolean hasParallelUnit() {
        var members = cpu.getBlockEntities();
        while (members.hasNext()) {
            var unit = members.next();
            if (!unit.isRemoved() && unit.getCluster() == cpu
                    && DysonCraftingUnitBlock.isSymbolicParallelUnit(unit.getBlockState())) return true;
        }
        return false;
    }

    @Override
    public ICraftingSubmitResult trySubmitJob(IGrid grid, ICraftingPlan plan, IActionSource source,
                                              ICraftingRequester requester) {
        if (!cpu.isActive() || cpu.isDestroyed() || cpu.getGrid() != grid) return CraftingSubmitResult.CPU_OFFLINE;
        if (plan == null || plan.simulation()) return CraftingSubmitResult.INCOMPLETE_PLAN;
        if (!hasJob()) {
            var result = super.trySubmitJob(grid, plan, source, requester);
            if (result.successful()) {
                primaryBytes = Math.max(0, plan.bytes());
                cpu.markDirty();
            }
            return result;
        }
        if (!canJoin(plan)) return CraftingSubmitResult.CPU_BUSY;
        var logic = new OrderLogic();
        listeners.forEach(logic::addListener);
        var result = logic.trySubmitJob(grid, plan, source, requester);
        if (result.successful()) {
            orders.add(new Order(logic, plan.bytes()));
            cpu.markDirty();
        }
        return result;
    }

    @Override
    public void tickCraftingLogic(IEnergyService energy, CraftingService service) {
        var grid = cpu.getGrid();
        if (grid == null || !cpu.isActive() || cpu.isDestroyed() || grid.getCraftingService() != service) {
            attachedGrid = null;
            return;
        }
        if (attachedGrid != grid) {
            attachedGrid = grid;
            for (var order : orders) {
                if (order.logic().getLastLink() instanceof CraftingLink link) service.addLink(link);
            }
        }
        var active = List.copyOf(orders);
        int count = active.size() + 1;
        long budget = 1L + cpu.getCoProcessors() - recentOperations[0] - recentOperations[1] - recentOperations[2];
        int allowance = (int) Math.max(0, Math.min(Integer.MAX_VALUE, budget));
        remainingOperations = allowance;
        for (int offset = 0; offset < count; offset++) {
            int index = (cursor + offset) % count;
            if (index == 0) super.tickCraftingLogic(energy, service);
            else active.get(index - 1).logic().tickCraftingLogic(energy, service);
        }
        cursor = (cursor + 1) % count;
        recentOperations[2] = recentOperations[1];
        recentOperations[1] = recentOperations[0];
        recentOperations[0] = allowance - remainingOperations;
        if (orders.removeIf(order -> !ownsState(order.logic()))) cpu.markDirty();
        if (!active.isEmpty()) cpu.updateOutput(getFinalJobOutput());
    }

    @Override
    public int executeCrafting(int requested, CraftingService service, IEnergyService energy, Level level) {
        if (remainingOperations <= 0) return 0;
        int dispatched = super.executeCrafting(Math.min(requested, remainingOperations), service, energy, level);
        remainingOperations -= dispatched;
        return dispatched;
    }

    @Override
    public boolean hasJob() {
        return super.hasJob() || !getInventory().list.isEmpty() || orders.stream().anyMatch(order -> ownsState(order.logic()));
    }

    @Override
    public long insert(AEKey key, long amount, Actionable mode) {
        if (orders.isEmpty() || key == null || amount <= 0) return super.insert(key, amount, mode);
        long primaryClaim = claim(super.getWaitingFor(key), super.getFinalJobOutput(), super.getLastLink(), key, amount);
        long accepted = primaryClaim > 0 ? super.insert(key, primaryClaim, mode) : 0;
        long remaining = amount - primaryClaim;
        for (var order : List.copyOf(orders)) {
            if (remaining == 0) break;
            var logic = order.logic();
            long claim = claim(logic.getWaitingFor(key), logic.getFinalJobOutput(), logic.getLastLink(), key, remaining);
            if (claim <= 0) continue;
            accepted += logic.insert(key, claim, mode);
            remaining -= claim;
        }
        return accepted;
    }

    private static long claim(long waiting, GenericStack output, ICraftingLink link, AEKey key, long amount) {
        long claim = Math.min(waiting, amount);
        if (claim > 0 && output != null && key.matches(output) && link instanceof CraftingLink nativeLink
                && !nativeLink.isStandalone()) {
            claim = Math.min(claim, Math.max(0L, nativeLink.insert(key, claim, Actionable.SIMULATE)));
        }
        return claim;
    }

    @Override
    public void cancel() {
        if (super.hasJob()) super.cancel();
        else for (var order : orders) {
            if (order.logic().hasJob()) {
                order.logic().cancel();
                break;
            }
        }
    }

    public void breakOrders(Level level, BlockPos position) {
        for (var order : List.copyOf(orders)) {
            var logic = order.logic();
            logic.cancel();
            var inventory = logic.getInventory();
            List<ItemStack> drops = new ArrayList<>();
            for (var entry : inventory.list) {
                entry.getKey().addDrops(entry.getLongValue(), drops, level, position);
            }
            Platform.spawnDrops(level, position, drops);
            inventory.clear();
        }
        orders.clear();
    }

    @Override
    public GenericStack getFinalJobOutput() {
        var visible = visibleOrder();
        return visible == null ? super.getFinalJobOutput() : visible.getFinalJobOutput();
    }

    @Override
    public ElapsedTimeTracker getElapsedTimeTracker() {
        var visible = visibleOrder();
        return visible == null ? super.getElapsedTimeTracker() : visible.getElapsedTimeTracker();
    }

    @Override
    public ICraftingLink getLastLink() {
        var visible = visibleOrder();
        return visible == null ? super.getLastLink() : visible.getLastLink();
    }

    private OrderLogic visibleOrder() {
        if (super.hasJob()) return null;
        for (var order : orders) if (order.logic().hasJob()) return order.logic();
        return null;
    }

    @Override
    public long getLastModifiedOnTick() {
        long latest = super.getLastModifiedOnTick();
        for (var order : orders) latest = Math.max(latest, order.logic().getLastModifiedOnTick());
        return latest;
    }

    @Override
    public long getStored(AEKey key) {
        return total(super.getStored(key), logic -> logic.getStored(key));
    }

    @Override
    public long getWaitingFor(AEKey key) {
        return total(super.getWaitingFor(key), logic -> logic.getWaitingFor(key));
    }

    @Override
    public long getPendingOutputs(AEKey key) {
        return total(super.getPendingOutputs(key), logic -> logic.getPendingOutputs(key));
    }

    private long total(long initial, ToLongFunction<OrderLogic> read) {
        long total = initial;
        for (var order : orders) total = add(total, read.applyAsLong(order.logic()));
        return total;
    }

    private static long add(long first, long second) {
        return first + Math.min(Long.MAX_VALUE - first, second);
    }

    @Override
    public void getAllWaitingFor(Set<AEKey> waiting) {
        super.getAllWaitingFor(waiting);
        for (var order : orders) order.logic().getAllWaitingFor(waiting);
    }

    @Override
    public void getAllItems(KeyCounter out) {
        super.getAllItems(out);
        for (var order : orders) {
            KeyCounter items = new KeyCounter();
            order.logic().getAllItems(items);
            for (var entry : items) out.set(entry.getKey(), add(out.get(entry.getKey()), entry.getLongValue()));
        }
    }

    @Override
    public boolean isCantStoreItems() {
        return super.isCantStoreItems() || orders.stream().anyMatch(order -> order.logic().isCantStoreItems());
    }

    @Override
    public void addListener(Consumer<AEKey> listener) {
        super.addListener(listener);
        listeners.add(listener);
        for (var order : orders) order.logic().addListener(listener);
    }

    @Override
    public void removeListener(Consumer<AEKey> listener) {
        super.removeListener(listener);
        listeners.remove(listener);
        for (var order : orders) order.logic().removeListener(listener);
    }

    @Override
    public void writeToNBT(CompoundTag data) {
        super.writeToNBT(data);
        data.putLong(PRIMARY_BYTES, primaryBytes);
        ListTag saved = new ListTag();
        for (var order : orders) {
            CompoundTag entry = new CompoundTag();
            order.logic().writeToNBT(entry);
            entry.putLong("bytes", order.bytes());
            saved.add(entry);
        }
        data.put(SESSIONS, saved);
    }

    @Override
    public void readFromNBT(CompoundTag data) {
        super.readFromNBT(data);
        primaryBytes = data.contains(PRIMARY_BYTES, Tag.TAG_LONG) ? Math.max(0L, data.getLong(PRIMARY_BYTES))
                : super.hasJob() || !getInventory().list.isEmpty() ? cpu.getAvailableStorage() : 0;
        orders.clear();
        for (var tag : data.getList(SESSIONS, Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            var logic = new OrderLogic();
            logic.readFromNBT(entry);
            listeners.forEach(logic::addListener);
            if (ownsState(logic)) orders.add(new Order(logic, Math.max(0L, entry.getLong("bytes"))));
        }
        attachedGrid = null;
    }

    private static boolean ownsState(CraftingCpuLogic logic) {
        return logic.hasJob() || !logic.getInventory().list.isEmpty();
    }

    private record Order(OrderLogic logic, long bytes) {}

    private final class OrderLogic extends CraftingCpuLogic {
        private OrderLogic() {
            super(cpu);
        }

        @Override
        public int executeCrafting(int requested, CraftingService service, IEnergyService energy, Level level) {
            if (remainingOperations <= 0) return 0;
            int dispatched = super.executeCrafting(Math.min(requested, remainingOperations), service, energy, level);
            remainingOperations -= dispatched;
            return dispatched;
        }
    }
}
