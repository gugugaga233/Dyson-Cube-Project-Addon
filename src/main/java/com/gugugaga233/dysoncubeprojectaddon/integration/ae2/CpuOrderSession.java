package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class CpuOrderSession {
    public static final int MAX_AGE_TICKS = 100;
    private static final int MAX_SCANNED_CPUS = 512;
    private static final int MAX_LISTED_ORDERS = 4096;
    private final Map<CraftingCPUCluster, UUID> identities = new IdentityHashMap<>();
    private IGrid grid;
    private UUID owner;
    private UUID terminal;
    private String snapshotId = "";
    private List<Entry> visible = List.of();
    private int page;
    private int refreshedAt;
    private boolean open;

    public String page(IGrid grid, UUID owner, UUID terminal, int requestedPage, int tick) {
        if (grid == null || owner == null || terminal == null || requestedPage < 0) {
            clear();
            return CpuOrderPage.error("network");
        }
        if (this.grid != grid || !Objects.equals(this.owner, owner) || !Objects.equals(this.terminal, terminal)) {
            clear();
        }
        this.grid = grid;
        this.owner = owner;
        this.terminal = terminal;
        List<Entry> all = new ArrayList<>();
        var cpus = grid.getCraftingService().getCpus();
        identities.keySet().removeIf(cpu -> !cpus.contains(cpu));
        int scanned = 0;
        for (var candidate : cpus) {
            if (++scanned > MAX_SCANNED_CPUS) return limit();
            if (!(candidate instanceof CraftingCPUCluster cpu) || !cpu.isActive() || cpu.isDestroyed()
                    || cpu.getGrid() != grid || !(cpu.craftingLogic instanceof DysonMultiCraftingCpuLogic logic)) continue;
            UUID identity = identities.computeIfAbsent(cpu, ignored -> UUID.randomUUID());
            for (var order : logic.orders()) {
                if (all.size() == MAX_LISTED_ORDERS) return limit();
                var name = cpu.getName();
                String cpuName = name == null || name.getString().isBlank() ? "CPU" : name.getString();
                var row = new CpuOrderPage.Row(identity.toString(), order.id().toString(), cpuName,
                        order.output().what().getDisplayName().getString(), BatchPlanPreview.count(order.amount()),
                        order.suspended(), order.cancellable());
                all.add(new Entry(cpu, logic, order, row));
            }
        }
        all.sort(Comparator.comparing((Entry entry) -> entry.row().cpu()).thenComparing(entry -> entry.row().id()));
        int pages = Math.max(1, (all.size() + CpuOrderPage.PAGE_SIZE - 1) / CpuOrderPage.PAGE_SIZE);
        int selectedPage = Math.min(requestedPage, pages - 1);
        int first = selectedPage * CpuOrderPage.PAGE_SIZE;
        List<Entry> selected = List.copyOf(all.subList(first, Math.min(all.size(), first + CpuOrderPage.PAGE_SIZE)));
        if (snapshotId.isEmpty() || this.page != selectedPage || !visible.equals(selected)) {
            snapshotId = UUID.randomUUID().toString();
        }
        String encoded;
        try {
            encoded = CpuOrderPage.encode(snapshotId, selectedPage, pages, all.size(),
                    selected.stream().map(Entry::row).toList());
        } catch (IllegalArgumentException oversized) {
            return limit();
        }
        this.grid = grid;
        this.owner = owner;
        this.terminal = terminal;
        visible = selected;
        page = selectedPage;
        refreshedAt = tick;
        open = true;
        return encoded;
    }

    public String act(String snapshot, UUID cpu, UUID request, String action, IGrid grid,
                      UUID owner, UUID terminal, int tick) {
        if (action == null || !List.of("pause", "resume", "cancel").contains(action)) return "invalid";
        if (!open || snapshot == null || snapshot.isEmpty() || !snapshot.equals(snapshotId)
                || this.grid != grid || grid == null || !Objects.equals(this.owner, owner)
                || !Objects.equals(this.terminal, terminal) || tick < refreshedAt
                || (long) tick - refreshedAt > MAX_AGE_TICKS) return "stale_order";
        Entry selected = visible.stream().filter(entry -> entry.row().cpu().equals(String.valueOf(cpu))
                && entry.order().id().equals(request)).findFirst().orElse(null);
        if (selected == null || !selected.cpu().isActive() || selected.cpu().isDestroyed()
                || selected.cpu().getGrid() != grid || selected.cpu().craftingLogic != selected.logic()
                || !grid.getCraftingService().getCpus().contains(selected.cpu())
                || selected.logic().orders().stream().noneMatch(selected.order()::equals)) return "stale_order";
        if (action.equals("cancel") && !selected.order().cancellable()
                || action.equals("pause") && selected.order().suspended()
                || action.equals("resume") && !selected.order().suspended()) return "stale_order";
        invalidate();
        boolean changed = action.equals("cancel") ? selected.logic().cancel(request)
                : selected.logic().setSuspended(request, action.equals("pause"));
        return changed ? "updated" : "stale_order";
    }

    private String limit() {
        clear();
        return CpuOrderPage.error("limit");
    }

    public boolean isOpen() {
        return open;
    }

    public int page() {
        return page;
    }

    void invalidate() {
        snapshotId = "";
        visible = List.of();
    }

    public void clear() {
        invalidate();
        identities.clear();
        grid = null;
        owner = null;
        terminal = null;
        page = 0;
        open = false;
    }

    private record Entry(CraftingCPUCluster cpu, DysonMultiCraftingCpuLogic logic,
                         DysonMultiCraftingCpuLogic.Order order, CpuOrderPage.Row row) {
    }
}
