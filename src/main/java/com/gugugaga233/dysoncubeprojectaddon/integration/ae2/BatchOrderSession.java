package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class BatchOrderSession {
    public static final int MAX_AGE_TICKS = 100;
    private DysonBatchRequestSavedData journal;
    private UUID owner;
    private UUID terminal;
    private IGrid grid;
    private String snapshotId = "";
    private List<Request> visible = List.of();
    private List<Request> listed = List.of();
    private String encodedPage = "";
    private int page;
    private int refreshedAt;
    private boolean open;

    public String page(DysonBatchRequestSavedData journal, UUID owner, UUID terminal,
                        IGrid grid, int requestedPage, int tick) {
        if (journal == null || owner == null || terminal == null || grid == null || requestedPage < 0) {
            clear();
            return BatchOrderPage.error("invalid");
        }
        List<Request> pending = journal.pending(owner, terminal);
        if (this.journal == journal && owner.equals(this.owner) && terminal.equals(this.terminal)
                && this.grid == grid && page == requestedPage && listed.equals(pending)
                && !snapshotId.isEmpty()) {
            refreshedAt = tick;
            return encodedPage;
        }
        BatchOrderPage.View view = BatchOrderPage.prepare(pending, requestedPage);
        if (this.journal != journal || !owner.equals(this.owner) || !terminal.equals(this.terminal)
                || this.grid != grid || page != view.page() || !visible.equals(view.requests())
                || snapshotId.isEmpty()) {
            snapshotId = UUID.randomUUID().toString();
        }
        this.journal = journal;
        this.owner = owner;
        this.terminal = terminal;
        this.grid = grid;
        visible = view.requests();
        listed = pending;
        page = view.page();
        refreshedAt = tick;
        open = true;
        encodedPage = BatchOrderPage.encode(snapshotId, view);
        return encodedPage;
    }

    public Request select(String snapshotId, UUID requestId, DysonBatchRequestSavedData journal,
                           UUID owner, UUID terminal, IGrid grid, int tick) {
        if (!open || snapshotId == null || !snapshotId.equals(this.snapshotId) || requestId == null
                || journal == null || this.journal != journal || !Objects.equals(owner, this.owner)
                || !Objects.equals(terminal, this.terminal) || grid == null || this.grid != grid
                || tick < refreshedAt || (long) tick - refreshedAt > MAX_AGE_TICKS) return null;
        Request current = journal.get(requestId);
        if (current == null || !current.owner().equals(owner) || !current.terminal().equals(terminal)
                || !current.state().pending()) return null;
        return visible.stream().filter(current::equals).findFirst().orElse(null);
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
        listed = List.of();
        encodedPage = "";
    }

    public void clear() {
        invalidate();
        journal = null;
        owner = null;
        terminal = null;
        grid = null;
        page = 0;
        open = false;
    }
}
