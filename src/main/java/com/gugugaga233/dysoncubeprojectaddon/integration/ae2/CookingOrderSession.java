package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Order;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class CookingOrderSession {
    public static final int MAX_AGE_TICKS = 100;
    private OreProcessingOrderJournal journal;
    private UUID owner;
    private UUID terminal;
    private IGrid grid;
    private String snapshotId = "";
    private List<Order> visible = List.of();
    private List<Order> listed = List.of();
    private String encodedPage = "";
    private int page;
    private int refreshedAt;
    private boolean open;

    public synchronized String page(OreProcessingOrderJournal journal, UUID owner, UUID terminal,
                                   IGrid grid, int requestedPage, int tick) {
        if (journal == null || owner == null || terminal == null || requestedPage < 0) {
            clear();
            return CookingOrderPage.error("invalid");
        }
        if (grid == null) {
            clear();
            return CookingOrderPage.error("network");
        }
        if (!journal.isWritable()) {
            clear();
            return CookingOrderPage.error("invalid");
        }
        List<Order> pending = journal.pending(owner, terminal);
        if (open && this.journal == journal && owner.equals(this.owner) && terminal.equals(this.terminal)
                && this.grid == grid && page == requestedPage && listed.equals(pending)
                && !snapshotId.isEmpty()) {
            refreshedAt = tick;
            return encodedPage;
        }
        try {
            CookingOrderPage.View view = CookingOrderPage.prepare(pending, owner, terminal, requestedPage);
            if (this.journal != journal || !owner.equals(this.owner) || !terminal.equals(this.terminal)
                    || this.grid != grid || page != view.page() || !visible.equals(view.orders())
                    || snapshotId.isEmpty()) {
                snapshotId = UUID.randomUUID().toString();
            }
            this.journal = journal;
            this.owner = owner;
            this.terminal = terminal;
            this.grid = grid;
            visible = view.orders();
            listed = pending;
            page = view.page();
            refreshedAt = tick;
            open = true;
            encodedPage = CookingOrderPage.encode(snapshotId, view);
            return encodedPage;
        } catch (RuntimeException invalid) {
            clear();
            return CookingOrderPage.error("invalid");
        }
    }

    public synchronized Order select(String snapshotId, UUID orderId, OreProcessingOrderJournal journal,
                                     UUID owner, UUID terminal, IGrid grid, int tick) {
        if (!open || snapshotId == null || !snapshotId.equals(this.snapshotId) || orderId == null
                || journal == null || !journal.isWritable() || this.journal != journal
                || !Objects.equals(owner, this.owner) || !Objects.equals(terminal, this.terminal)
                || grid == null || this.grid != grid || tick < refreshedAt
                || (long) tick - refreshedAt > MAX_AGE_TICKS) return null;
        Order current = journal.get(orderId);
        if (current == null || !current.owner().equals(owner) || !current.terminal().equals(terminal)
                || !current.stage().pending()) return null;
        return visible.stream().filter(order -> order.id().equals(orderId) && order.equals(current))
                .findFirst().orElse(null);
    }

    public synchronized boolean isOpen() {
        return open;
    }

    public synchronized int page() {
        return page;
    }

    public synchronized void invalidate() {
        snapshotId = "";
        visible = List.of();
        listed = List.of();
        encodedPage = "";
    }

    public synchronized void clear() {
        invalidate();
        journal = null;
        owner = null;
        terminal = null;
        grid = null;
        page = 0;
        open = false;
    }
}
