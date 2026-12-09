package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.menu.me.common.MEStorageMenu;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.DimensionalBlockPos;
import appeng.menu.guisync.GuiSync;
import appeng.util.Platform;
import net.minecraft.world.inventory.DataSlot;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

public final class DysonAETerminalMenu extends MEStorageMenu {
    static final boolean INSTANT_PROCESSING_ENABLED = false;
    private static final ConcurrentMap<UUID, Integer> LAST_REQUEST_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Integer> LAST_PREVIEW_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Integer> LAST_ORDERS_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Integer> LAST_CPU_ORDERS_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Integer> LAST_COOKING_PREVIEW_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Integer> LAST_COOKING_ACTION_TICK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Integer> LAST_COOKING_ORDERS_TICK = new ConcurrentHashMap<>();
    private static final int REQUEST_COOLDOWN_TICKS = 10;
    private String exactAmountSignature = "";
    private final int[] batchRequestStatus = new int[2];
    private final BatchPreviewSession previewSession = new BatchPreviewSession();
    private final BatchOrderSession orderSession = new BatchOrderSession();
    private final CpuOrderSession cpuOrderSession = new CpuOrderSession();
    private final CookingProcessingTerminalSession cookingSession = new CookingProcessingTerminalSession();
    private long batchActionRevision;
    private long cpuOrderActionRevision;
    private long cookingActionRevision;
    @GuiSync(32010)
    public String batchPlanJson = "";
    @GuiSync(32011)
    public String batchActionStatus = "";
    @GuiSync(32012)
    public String batchOrdersJson = "";
    @GuiSync(32013)
    public String cpuOrdersJson = "";
    @GuiSync(32014)
    public String cpuOrderActionStatus = "";
    @GuiSync(32015)
    public String cookingPlanJson = "";
    @GuiSync(32016)
    public String cookingOrdersJson = "";
    @GuiSync(32017)
    public String cookingActionStatus = "";

    public DysonAETerminalMenu(MenuType<DysonAETerminalMenu> menuType,
                               int containerId,
                               Inventory playerInventory,
                               DysonAETerminalPart host) {
        super(menuType, containerId, playerInventory, host);
        registerClientAction("DcpBatchSubmit", String.class, this::submitBatch);
        registerClientAction("DcpBatchPreview", String.class, this::previewBatch);
        registerClientAction("DcpBatchOrders", Integer.class, this::openBatchOrders);
        registerClientAction("DcpBatchOrderAction", String.class, this::actOnBatchOrder);
        registerClientAction("DcpBatchOrdersClose", this::closeOrders);
        registerClientAction("DcpCpuOrders", Integer.class, this::openCpuOrders);
        registerClientAction("DcpCpuOrderAction", String.class, this::actOnCpuOrder);
        registerClientAction("DcpCpuOrdersClose", this::closeCpuOrders);
        registerClientAction("DcpCookingPreview", String.class, this::previewCooking);
        registerClientAction("DcpCookingSubmit", String.class, this::submitCooking);
        registerClientAction("DcpCookingOrders", Integer.class, this::openCookingOrders);
        registerClientAction("DcpCookingOrderAction", String.class, this::actOnCookingOrder);
        registerClientAction("DcpCookingOrdersClose", this::closeCookingOrders);
        addDataSlot(DataSlot.shared(batchRequestStatus, 0));
        addDataSlot(DataSlot.shared(batchRequestStatus, 1));
    }

    @Override
    public void broadcastChanges() {
        if (!isClientSide() && getPlayer().tickCount % 10 == 0) {
            updateBatchRequestStatus();
            if (cpuOrderSession.isOpen()) refreshCpuOrders();
            if (cookingSession.ordersOpen()) refreshCookingOrders();
        }
        super.broadcastChanges();
        if (getPlayer().tickCount % 10 == 0) {
            exactAmountSignature = AE2ExactAmountSync.synchronize(this, exactAmountSignature);
        }
    }

    @Override
    public void removed(Player player) {
        cpuOrderSession.clear();
        orderSession.clear();
        previewSession.clear();
        cookingSession.clear();
        super.removed(player);
    }

    public boolean hasRecoverableBatchRequest() {
        return batchRequestStatus[0] != 0;
    }

    public boolean hasBatchRequestForReview() {
        return batchRequestStatus[1] != 0;
    }

    public String getBatchActionStatus() {
        int separator = batchActionStatus.indexOf('|');
        return separator < 0 ? "" : batchActionStatus.substring(separator + 1);
    }

    private void actionResult(String status) {
        batchActionStatus = ++batchActionRevision + "|" + status;
    }

    private void updateBatchRequestStatus() {
        if (!(getPlayer() instanceof ServerPlayer serverPlayer)
                || !(serverPlayer.level() instanceof ServerLevel level)) {
            batchRequestStatus[0] = 0;
            batchRequestStatus[1] = 0;
            return;
        }
        UUID terminal = terminalId();
        if (terminal == null) {
            batchRequestStatus[0] = 0;
            batchRequestStatus[1] = 0;
            if (orderSession.isOpen()) invalidateOrders("network");
            return;
        }
        var pending = DysonWorkbenchBatchExecutor.pending(level, serverPlayer.getUUID(), terminal);
        batchRequestStatus[0] = pending.stream().anyMatch(request ->
                request.state() != DysonBatchRequestSavedData.State.NEEDS_REVIEW) ? 1 : 0;
        batchRequestStatus[1] = pending.stream().anyMatch(request ->
                request.state() == DysonBatchRequestSavedData.State.NEEDS_REVIEW) ? 1 : 0;
        if (orderSession.isOpen()) refreshBatchOrders(serverPlayer, level, terminal);
    }

    public void sendBatchRequest(String output, String amount) {
        if (isClientSide() && output != null && amount != null
                && output.length() <= 256 && amount.length() <= BatchQuantityInput.MAX_LENGTH) {
            sendClientAction("DcpBatchSubmit", UUID.randomUUID() + "|" + output.strip() + "|" + amount.strip());
        }
    }

    public void requestCookingPreview(AEItemKey output, String amount, String previewId, int page) {
        if (!isClientSide() || !BatchItemIdentity.isSupportedOutput(output) || amount == null
                || amount.length() > BatchQuantityInput.MAX_LENGTH || previewId == null
                || previewId.length() != 36 || page < 0) return;
        sendClientAction("DcpCookingPreview", previewId + "|" + BatchItemIdentity.token(output)
                + "|" + amount.strip() + "|" + page);
    }

    public void submitCooking(AEItemKey output, String amount, String previewId, String choiceId) {
        if (!isClientSide() || !BatchItemIdentity.isSupportedOutput(output) || amount == null
                || amount.length() > BatchQuantityInput.MAX_LENGTH || previewId == null
                || previewId.length() != 36 || choiceId == null || choiceId.length() != 36) return;
        sendClientAction("DcpCookingSubmit", previewId + "|" + BatchItemIdentity.token(output)
                + "|" + amount.strip() + "|" + choiceId);
    }

    public void requestCookingOrders(int page) {
        if (isClientSide() && page >= 0) sendClientAction("DcpCookingOrders", page);
    }

    public void sendCookingOrderAction(String snapshotId, String requestId, String action) {
        if (!isClientSide() || snapshotId == null || snapshotId.length() != 36
                || requestId == null || requestId.length() != 36
                || !java.util.List.of("resume", "cancel").contains(action)) return;
        sendClientAction("DcpCookingOrderAction", snapshotId + "|" + requestId + "|" + action);
    }

    public void closeCookingOrders() {
        if (isClientSide()) sendClientAction("DcpCookingOrdersClose");
        else {
            cookingSession.closeOrders();
            cookingOrdersJson = "";
        }
    }

    public String getCookingActionStatus() {
        int separator = cookingActionStatus.indexOf('|');
        return separator < 0 ? "" : cookingActionStatus.substring(separator + 1);
    }

    private void cookingResult(String status) {
        cookingActionStatus = ++cookingActionRevision + "|" + status;
    }

    private void previewCooking(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player)) return;
        if (!INSTANT_PROCESSING_ENABLED) {
            cookingSession.clear();
            cookingPlanJson = CookingProcessingPlanPage.error("deferred");
            return;
        }
        UUID terminal = terminalId();
        if (!canUseBatch(player) || terminal == null) {
            cookingSession.clear();
            cookingPlanJson = CookingProcessingPlanPage.error("network");
            return;
        }
        if (!allow(LAST_COOKING_PREVIEW_TICK, player)) {
            cookingPlanJson = CookingProcessingPlanPage.error("busy");
            return;
        }
        cookingPlanJson = cookingSession.preview(player.serverLevel(), getGridNode().getGrid(),
                player, terminal, payload, player.tickCount);
    }

    private void submitCooking(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player)) return;
        if (!INSTANT_PROCESSING_ENABLED) {
            cookingSession.clear();
            cookingResult("deferred");
            return;
        }
        UUID terminal = terminalId();
        if (!canUseBatch(player) || terminal == null) {
            cookingSession.clear();
            cookingResult("network");
            return;
        }
        if (!allow(LAST_COOKING_ACTION_TICK, player)) {
            cookingResult("busy");
            return;
        }
        cookingResult(cookingSession.submit(player.serverLevel(), getGridNode().getGrid(),
                getActionSource(), OreProcessingOrderJournal.get(player.serverLevel()),
                player, terminal, payload, player.tickCount).status());
    }

    private void openCookingOrders(int page) {
        if (!(getPlayer() instanceof ServerPlayer player) || page < 0) return;
        UUID terminal = terminalId();
        if (!canUseBatch(player) || terminal == null) {
            cookingSession.clear();
            cookingOrdersJson = CookingOrderPage.error("network");
            return;
        }
        if (!allow(LAST_COOKING_ORDERS_TICK, player)) {
            cookingOrdersJson = CookingOrderPage.error("busy");
            return;
        }
        var journal = OreProcessingOrderJournal.get(player.serverLevel());
        DysonCookingProcessingOrders.releaseConfirmed(player.serverLevel(), getGridNode().getGrid(), journal,
                player.getUUID(), terminal);
        cookingOrdersJson = cookingSession.orders(journal,
                player.getUUID(), terminal, getGridNode().getGrid(), page, player.tickCount);
    }

    private void refreshCookingOrders() {
        if (!(getPlayer() instanceof ServerPlayer player) || !canUseBatch(player) || terminalId() == null) {
            cookingSession.clear();
            cookingOrdersJson = CookingOrderPage.error("network");
            return;
        }
        var journal = OreProcessingOrderJournal.get(player.serverLevel());
        cookingOrdersJson = cookingSession.refreshOrders(journal,
                player.getUUID(), terminalId(), getGridNode().getGrid(), player.tickCount);
    }

    private void actOnCookingOrder(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player)) return;
        UUID terminal = terminalId();
        if (!canUseBatch(player) || terminal == null) {
            cookingSession.clear();
            cookingResult("network");
            return;
        }
        if (!allow(LAST_COOKING_ACTION_TICK, player)) {
            cookingResult("busy");
            return;
        }
        cookingResult(cookingSession.act(player.serverLevel(), getGridNode().getGrid(), getActionSource(),
                OreProcessingOrderJournal.get(player.serverLevel()), player, terminal, payload, player.tickCount).status());
        if (cookingSession.ordersOpen()) refreshCookingOrders();
    }

    public void sendBatchRequest(AEItemKey output, String amount, String previewId) {
        if (!isClientSide() || !BatchItemIdentity.isSupportedOutput(output) || amount == null
                || amount.length() > BatchQuantityInput.MAX_LENGTH || previewId == null || previewId.length() != 36) return;
        sendClientAction("DcpBatchSubmit", UUID.randomUUID() + "|" + BatchItemIdentity.token(output)
                + "|" + amount.strip() + "|" + previewId);
    }

    public void requestBatchPreview(AEItemKey output, String amount, String previewId, int page) {
        if (!isClientSide() || !BatchItemIdentity.isSupportedOutput(output) || amount == null
                || previewId == null || previewId.length() != 36
                || amount.length() > BatchQuantityInput.MAX_LENGTH || page < 0) return;
        sendClientAction("DcpBatchPreview", previewId + "|" + BatchItemIdentity.token(output)
                + "|" + amount.strip() + "|" + page);
    }

    private void previewBatch(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player) || payload == null
                || payload.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 300) return;
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 4) return;
        try {
            UUID.fromString(fields[0]);
            if (!canUseBatch(player)) {
                previewSession.clear();
                batchPlanJson = BatchPlanPreview.error(fields[0], fields[1], fields[2], "network");
                return;
            }
            if (!allow(LAST_PREVIEW_TICK, player)) {
                batchPlanJson = BatchPlanPreview.error(fields[0], fields[1], fields[2], "busy");
                return;
            }
            AEItemKey output = BatchItemIdentity.resolve(ResourceLocation.tryParse(fields[1]));
            CraftingQuantity requested = BatchQuantityInput.parse(fields[2]);
            int page = Integer.parseInt(fields[3]);
            var grid = getGridNode().getGrid();
            if (!previewSession.matches(fields[0], fields[1], fields[2], grid, player.tickCount)) {
                previewSession.clear();
                if (page != 0) {
                    batchPlanJson = BatchPlanPreview.error(fields[0], fields[1], fields[2], "stale");
                    return;
                }
                var plan = DysonWorkbenchBatchExecutor.preview(player.level(), grid, getActionSource(), output, requested);
                previewSession.remember(fields[0], fields[1], fields[2], grid, player.tickCount, plan);
            }
            batchPlanJson = previewSession.page(page);
        } catch (IllegalArgumentException invalid) {
            previewSession.clear();
            batchPlanJson = BatchPlanPreview.error(fields[0], fields[1], fields[2], "invalid");
        }
    }

    public void requestBatchOrders(int page) {
        if (isClientSide() && page >= 0) sendClientAction("DcpBatchOrders", page);
    }

    public void sendBatchOrderAction(String snapshotId, String requestId, String action) {
        if (!isClientSide() || snapshotId == null || snapshotId.length() != 36
                || requestId == null || requestId.length() != 36 || action == null
                || !java.util.List.of("resume", "cancel", "review").contains(action)) return;
        sendClientAction("DcpBatchOrderAction", snapshotId + "|" + requestId + "|" + action);
    }

    public void closeBatchOrders() {
        if (isClientSide()) sendClientAction("DcpBatchOrdersClose");
    }

    public void requestCpuOrders(int page) {
        if (isClientSide() && page >= 0) sendClientAction("DcpCpuOrders", page);
    }

    public void sendCpuOrderAction(String snapshotId, String cpu, String request, String action) {
        if (!isClientSide() || snapshotId == null || snapshotId.length() != 36
                || cpu == null || cpu.length() != 36 || request == null || request.length() != 36
                || action == null || !java.util.List.of("pause", "resume", "cancel").contains(action)) return;
        sendClientAction("DcpCpuOrderAction", snapshotId + "|" + cpu + "|" + request + "|" + action);
    }

    public void closeCpuOrders() {
        if (isClientSide()) sendClientAction("DcpCpuOrdersClose");
        else {
            cpuOrderSession.clear();
            cpuOrdersJson = "";
        }
    }

    public String getCpuOrderActionStatus() {
        int separator = cpuOrderActionStatus.indexOf('|');
        return separator < 0 ? "" : cpuOrderActionStatus.substring(separator + 1);
    }

    private void cpuOrderResult(String status) {
        cpuOrderActionStatus = ++cpuOrderActionRevision + "|" + status;
    }

    private void invalidateCpuOrders(String status) {
        cpuOrderSession.clear();
        cpuOrdersJson = CpuOrderPage.error(status);
    }

    private void openCpuOrders(int page) {
        if (!(getPlayer() instanceof ServerPlayer player) || page < 0) return;
        if (!canUseBatch(player) || terminalId() == null) {
            invalidateCpuOrders("network");
            return;
        }
        if (!allow(LAST_CPU_ORDERS_TICK, player)) {
            cpuOrderSession.invalidate();
            cpuOrdersJson = CpuOrderPage.error("busy");
            return;
        }
        cpuOrderSession.invalidate();
        cpuOrdersJson = cpuOrderSession.page(getGridNode().getGrid(), player.getUUID(),
                terminalId(), page, player.tickCount);
    }

    private void refreshCpuOrders() {
        if (!(getPlayer() instanceof ServerPlayer player) || !canUseBatch(player) || terminalId() == null) {
            invalidateCpuOrders("network");
            return;
        }
        cpuOrdersJson = cpuOrderSession.page(getGridNode().getGrid(), player.getUUID(), terminalId(),
                cpuOrderSession.page(), player.tickCount);
    }

    private void actOnCpuOrder(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player)) return;
        UUID terminal = terminalId();
        if (!canUseBatch(player) || terminal == null) {
            invalidateCpuOrders("network");
            cpuOrderResult("network");
            return;
        }
        if (!allow(LAST_CPU_ORDERS_TICK, player)) {
            cpuOrderResult("busy");
            return;
        }
        cpuOrderResult(performCpuOrderAction(getGridNode().getGrid(), player.getUUID(), terminal,
                cpuOrderSession, payload, player.tickCount));
        if (cpuOrderSession.isOpen()) refreshCpuOrders();
    }

    static String performCpuOrderAction(IGrid grid, UUID owner, UUID terminal,
                                        CpuOrderSession session, String payload, int tick) {
        if (session == null || payload == null || payload.length() > 128) return "invalid";
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 4 || fields[0].length() != 36 || fields[1].length() != 36
                || fields[2].length() != 36) return "invalid";
        try {
            UUID.fromString(fields[0]);
            return session.act(fields[0], UUID.fromString(fields[1]), UUID.fromString(fields[2]),
                    fields[3], grid, owner, terminal, tick);
        } catch (IllegalArgumentException invalid) {
            return "invalid";
        }
    }

    private void submitBatch(String payload) {
        Player player = getPlayer();
        if (!(player instanceof ServerPlayer serverPlayer) || !(player.level() instanceof ServerLevel level)) return;
        if (payload == null || payload.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 300) {
            actionResult("invalid");
            return;
        }
        UUID terminal = requestTerminal(serverPlayer);
        if (terminal == null) return;
        var result = submitPreviewedBatch(level, getGridNode().getGrid(), getActionSource(),
                DysonBatchRequestSavedData.get(level), serverPlayer.getUUID(), terminal,
                payload, previewSession, serverPlayer.tickCount);
        actionResult(result.status());
        tellResult(serverPlayer, result.status());
    }

    static DysonWorkbenchBatchExecutor.Result submitPreviewedBatch(
            net.minecraft.world.level.Level level, IGrid grid, IActionSource source,
            DysonBatchRequestSavedData journal, UUID owner, UUID terminal, String payload,
            BatchPreviewSession previewSession, int tick) {
        if (payload == null || payload.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 300) {
            return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        }
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 4 || previewSession == null
                || !previewSession.ready(fields[3], fields[1], fields[2], grid, tick)) {
            return DysonWorkbenchBatchExecutor.Result.rejected("stale");
        }
        previewSession.clear();
        return submitBatch(level, grid, source, journal, owner, terminal, payload);
    }

    static DysonWorkbenchBatchExecutor.Result submitBatch(
            net.minecraft.world.level.Level level, IGrid grid, IActionSource source,
            DysonBatchRequestSavedData journal, UUID owner, UUID terminal, String payload) {
        if (payload == null || payload.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 300) {
            return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        }
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 3 && fields.length != 4) return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        try {
            UUID requestId = UUID.fromString(fields[0]);
            if (fields.length == 4) UUID.fromString(fields[3]);
            ResourceLocation outputId = ResourceLocation.tryParse(fields[1]);
            AEItemKey output = BatchItemIdentity.resolve(outputId);
            if (output == null) {
                return DysonWorkbenchBatchExecutor.Result.rejected("unknown_item");
            }
            CraftingQuantity quantity = BatchQuantityInput.parse(fields[2]);
            return DysonWorkbenchBatchExecutor.execute(level, grid, source, journal, owner, terminal,
                    requestId, output, quantity);
        } catch (IllegalArgumentException failure) {
            return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        }
    }

    private void openBatchOrders(int page) {
        if (!(getPlayer() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level) || page < 0) return;
        UUID terminal = terminalId();
        if (!canUseBatch(player) || terminal == null) {
            invalidateOrders("network");
            return;
        }
        if (!allow(LAST_ORDERS_TICK, player)) {
            orderSession.invalidate();
            batchOrdersJson = BatchOrderPage.error("busy");
            return;
        }
        orderSession.invalidate();
        try {
            batchOrdersJson = orderSession.page(DysonBatchRequestSavedData.get(level), player.getUUID(),
                    terminal, getGridNode().getGrid(), page, player.tickCount);
        } catch (IllegalArgumentException invalid) {
            invalidateOrders("invalid");
        }
    }

    private void closeOrders() {
        orderSession.clear();
        batchOrdersJson = "";
    }

    private void invalidateOrders(String status) {
        orderSession.clear();
        batchOrdersJson = BatchOrderPage.error(status);
    }

    private void refreshBatchOrders(ServerPlayer player, ServerLevel level, UUID terminal) {
        if (!canUseBatch(player)) {
            invalidateOrders("network");
            return;
        }
        try {
            batchOrdersJson = orderSession.page(DysonBatchRequestSavedData.get(level), player.getUUID(),
                    terminal, getGridNode().getGrid(), orderSession.page(), player.tickCount);
        } catch (IllegalArgumentException invalid) {
            invalidateOrders("invalid");
        }
    }

    private void actOnBatchOrder(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)) return;
        UUID terminal = requestTerminal(player);
        if (terminal == null) {
            if (!canUseBatch(player)) invalidateOrders("network");
            return;
        }
        var result = performBatchOrderAction(level, getGridNode().getGrid(), getActionSource(),
                DysonBatchRequestSavedData.get(level), player.getUUID(), terminal,
                orderSession, payload, player.tickCount);
        actionResult(result.status());
        tellResult(player, result.status());
        if (orderSession.isOpen()) refreshBatchOrders(player, level, terminal);
    }

    static DysonWorkbenchBatchExecutor.Result performBatchOrderAction(
            net.minecraft.world.level.Level level, IGrid grid, IActionSource source,
            DysonBatchRequestSavedData journal, UUID owner, UUID terminal,
            BatchOrderSession session, String payload, int tick) {
        if (level == null || grid == null || source == null || journal == null || owner == null
                || terminal == null || session == null || payload == null || payload.length() > 90) {
            return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        }
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 3 || fields[0].length() != 36 || fields[1].length() != 36
                || !java.util.List.of("resume", "cancel", "review").contains(fields[2])) {
            return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        }
        UUID requestId;
        try {
            UUID.fromString(fields[0]);
            requestId = UUID.fromString(fields[1]);
        } catch (IllegalArgumentException invalid) {
            return DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        }
        if (session.select(fields[0], requestId, journal, owner, terminal, grid, tick) == null) {
            return DysonWorkbenchBatchExecutor.Result.rejected("stale_order");
        }
        session.invalidate();
        return switch (fields[2]) {
            case "resume" -> DysonWorkbenchBatchExecutor.resume(level, grid, source, journal,
                    owner, terminal, requestId);
            case "cancel" -> DysonWorkbenchBatchExecutor.cancel(level, grid, source, journal,
                    owner, terminal, requestId);
            case "review" -> journal.acknowledgeNeedsReview(owner, terminal, requestId)
                    ? new DysonWorkbenchBatchExecutor.Result("review_resolved", requestId, "")
                    : DysonWorkbenchBatchExecutor.Result.rejected("stale_order");
            default -> DysonWorkbenchBatchExecutor.Result.rejected("invalid");
        };
    }

    private boolean allowRequest(ServerPlayer player) {
        return allow(LAST_REQUEST_TICK, player);
    }

    private UUID requestTerminal(ServerPlayer player) {
        if (!canUseBatch(player)) {
            previewSession.clear();
            actionResult("network");
            return null;
        }
        UUID terminal = terminalId();
        if (terminal == null) {
            actionResult("network");
            return null;
        }
        if (!allowRequest(player)) {
            actionResult("busy");
            return null;
        }
        return terminal;
    }

    private static boolean allow(ConcurrentMap<UUID, Integer> requests, ServerPlayer player) {
        return allow(requests, player.getUUID(), player.tickCount);
    }

    static boolean allow(ConcurrentMap<UUID, Integer> requests, UUID player, int tick) {
        Integer previous = requests.get(player);
        if (previous != null && tick >= previous && tick - previous < REQUEST_COOLDOWN_TICKS) return false;
        requests.put(player, tick);
        return true;
    }

    private boolean canUseBatch(ServerPlayer player) {
        return player.containerMenu == this && stillValid(player) && isValidMenu() && canInteractWithGrid()
                && getGridNode() != null && getGridNode().isActive() && getGridNode().isOnline()
                && getHost() instanceof DysonAETerminalPart part && part.getBlockEntity() != null
                && Platform.hasPermissions(new DimensionalBlockPos(part.getBlockEntity()), player);
    }

    private UUID terminalId() {
        if (!(getHost() instanceof DysonAETerminalPart part) || part.getLevel() == null
                || part.getBlockEntity() == null) return null;
        String identity = part.getLevel().dimension().location() + "|"
                + part.getBlockEntity().getBlockPos().asLong() + "|" + part.getSide().get3DDataValue();
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    private static void tellResult(ServerPlayer player, String result) {
        tell(player, switch (result) {
            case "unknown_item" -> "unknown_item";
            case "committed" -> "request_complete";
            case "stocked" -> "request_already_stored";
            case "pending" -> "request_pending";
            case "refund_pending" -> "request_refund_pending";
            case "refunded" -> "request_refunded";
            case "review" -> "request_review";
            case "review_resolved" -> "request_review_acknowledged";
            case "units" -> "request_missing_units";
            case "power" -> "request_no_power";
            case "recipe" -> "request_no_recipe";
            case "inputs" -> "request_missing_inputs";
            case "network" -> "request_network_unavailable";
            case "stale_order" -> "orders.stale_order";
            default -> "invalid_request";
        });
    }

    private static void tell(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable("gui.dysoncubeproject.ae2.batch." + key));
    }
}

