package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.DimensionalBlockPos;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.common.MEStorageMenu;
import appeng.util.Platform;
import com.google.gson.Gson;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchMenuData.Row;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CompiledWorkbenchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.PlanningFallback;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;

public final class DysonAETerminalMenu extends MEStorageMenu {
    private static final String BATCH_ACTION = "dysonWorkbench";
    private static final Gson GSON = new Gson();
    private static final int ROWS_PER_PAGE = 5;
    private final DysonAETerminalPart terminal;
    private String exactAmountSignature = "";
    private String snapshot = "";
    private List<AEItemKey> options = List.of();
    private List<UUID> orders = List.of();
    private AEItemKey selected;
    private Preview preview;
    private int lastActionTick = -10;
    @GuiSync(21)
    public String workbenchData = "";

    public DysonAETerminalMenu(MenuType<DysonAETerminalMenu> menuType,
                               int containerId,
                               Inventory playerInventory,
                               DysonAETerminalPart host) {
        super(menuType, containerId, playerInventory, host);
        terminal = host;
        registerClientAction(BATCH_ACTION, String.class, this::onWorkbenchAction);
    }

    public void sendWorkbenchAction(String action) {
        sendClientAction(BATCH_ACTION, action);
    }

    public DysonBatchMenuData getWorkbenchData() {
        return workbenchData.isEmpty() ? null : GSON.fromJson(workbenchData, DysonBatchMenuData.class);
    }

    private void onWorkbenchAction(String action) {
        if (!(getPlayer() instanceof ServerPlayer player) || action == null
                || action.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 16
                || player.tickCount - lastActionTick < 3) return;
        lastActionTick = player.tickCount;
        var node = getNetworkNode();
        var host = terminal.getBlockEntity();
        if (player.containerMenu != this || !isValidMenu() || !stillValid(player)
                || !canInteractWithGrid() || node == null || !node.isActive()
                || host == null || host.isRemoved() || terminal.getSide() == null
                || host.getLevel() != player.level() || player.distanceToSqr(
                host.getBlockPos().getX() + 0.5, host.getBlockPos().getY() + 0.5,
                host.getBlockPos().getZ() + 0.5) > 64.0
                || !Platform.hasPermissions(new DimensionalBlockPos(host), player)) {
            publish("result", "network", 0, 1, false, List.of());
            return;
        }
        IGrid grid = node.getGrid();
        if (grid == null) return;
        UUID terminalId = UUID.nameUUIDFromBytes((player.level().dimension().location()
                + "|" + host.getBlockPos().asLong() + "|" + terminal.getSide().get3DDataValue())
                .getBytes(StandardCharsets.UTF_8));
        String[] args = action.split("\\|", 3);
        try {
            switch (args[0]) {
                case "catalog" -> catalog(player.level(), grid, Integer.parseInt(args[1]),
                        args.length == 3 ? args[2] : "");
                case "select" -> {
                    if (!snapshot.equals(args[1])) return;
                    selectOutput(options.get(Integer.parseInt(args[2])));
                }
                case "target" -> {
                    if (args.length != 2) throw new IllegalArgumentException("invalid output");
                    selectOutput(BatchItemIdentity.resolve(net.minecraft.resources.ResourceLocation.tryParse(args[1])));
                }
                case "preview" -> preview(player, grid, args[1], 0);
                case "materials" -> {
                    if (preview == null || preview.grid() != grid || !snapshot.equals(args[1])) return;
                    showPreview(Integer.parseInt(args[2]));
                }
                case "submit" -> {
                    if (preview == null || !snapshot.equals(args[1])) return;
                    submit(player, grid, terminalId);
                }
                case "orders" -> orders(player, terminalId, Integer.parseInt(args[1]));
                case "resume", "cancel" -> {
                    if (!snapshot.equals(args[1])) return;
                    UUID request = orders.get(Integer.parseInt(args[2]));
                    var result = args[0].equals("resume")
                            ? DysonWorkbenchBatchExecutor.resume(player.serverLevel(), grid, getActionSource(),
                                    player.getUUID(), terminalId, request)
                            : DysonWorkbenchBatchExecutor.cancel(player.serverLevel(), grid, getActionSource(),
                                    player.getUUID(), terminalId, request);
                    showResult(result);
                }
                default -> publish("result", "invalid", 0, 1, false, List.of());
            }
        } catch (PlanningFallback | ArithmeticException rejected) {
            publish("result", DysonWorkbenchBatchExecutor.planningFailureStatus(rejected), 0, 1, false, List.of());
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
            publish("result", "invalid", 0, 1, false, List.of());
        } catch (IllegalStateException unavailable) {
            publish("result", "network", 0, 1, false, List.of());
        }
    }

    private void selectOutput(AEItemKey output) {
        selected = null;
        preview = null;
        if (!BatchItemIdentity.supported(output)) throw new IllegalArgumentException("unsupported output");
        selected = output;
        publish("selection", "amount", 0, 1, false, List.of(row(selected, "")));
    }

    private void catalog(net.minecraft.world.level.Level level, IGrid grid, int requestedPage, String filter) {
        String query = filter.toLowerCase(Locale.ROOT);
        var filterPattern = DysonPatternProviderMenu.patternSearch(query);
        var matches = List.copyOf(DysonWorkbenchPatterns.loader(level, grid)
                .indexedPatterns(key -> filterPattern.test(key.getReadOnlyStack())));
        int pages = pages(matches);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        options = page(matches, page);
        orders = List.of();
        preview = null;
        selected = null;
        publish("catalog", matches.isEmpty() ? "no_patterns" : "select", page, pages, false,
                options.stream().map(key -> row(key, "")).toList());
    }

    private void preview(ServerPlayer player, IGrid grid, String requestedAmount, int requestedPage) {
        if (selected == null) throw new IllegalArgumentException("missing selected item");
        var amount = BatchQuantityInput.parse(requestedAmount);
        preview = null;
        if (!grid.getEnergyService().isNetworkPowered()) {
            publish("selection", "power", 0, 1, false, List.of(row(selected, "")));
            return;
        }
        if (!DysonWorkbenchBatchExecutor.hasBatchUnits(grid)) {
            publish("selection", "units", 0, 1, false, List.of(row(selected, "")));
            return;
        }
        var stocks = DysonNetworkBatchSources.snapshot(grid, getActionSource());
        var material = DysonWorkbenchBatchExecutor.planMaterials(
                selected, amount, stocks.available(), DysonWorkbenchPatterns.loader(player.level(), grid));
        var rows = material.materials().stream().map(entry -> new Row(BatchItemIdentity.token(entry.key()).toString(),
                "", new DysonBatchMenuData.Material(display(entry.needed()), display(entry.available()),
                        display(entry.missing()), display(entry.craftable()), !entry.missing().isZero()))).toList();
        preview = new Preview(UUID.randomUUID(), grid, amount, player.tickCount,
                material.plan().isComplete() ? material.plan().compile() : null, rows,
                new DysonBatchMenuData.Request(BatchItemIdentity.token(selected).toString(), requestedAmount));
        showPreview(requestedPage);
    }

    private void showPreview(int requestedPage) {
        int pages = pages(preview.rows());
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        boolean ready = preview.plan() != null;
        publish("preview", ready ? "ready" : "inputs", page, pages, ready, page(preview.rows(), page), preview.request());
    }

    private void submit(ServerPlayer player, IGrid grid, UUID terminalId) {
        Preview confirmed = preview;
        preview = null;
        if (confirmed.plan() == null || confirmed.grid() != grid || player.tickCount - confirmed.tick() > 600) {
            publish("selection", "stale", 0, 1, false, List.of(row(selected, "")));
            return;
        }
        if (!grid.getEnergyService().isNetworkPowered()) {
            publish("selection", "power", 0, 1, false, List.of(row(selected, "")));
            return;
        }
        if (!DysonWorkbenchBatchExecutor.hasBatchUnits(grid)) {
            publish("selection", "units", 0, 1, false, List.of(row(selected, "")));
            return;
        }
        var stocks = DysonNetworkBatchSources.snapshot(grid, getActionSource());
        var latest = DysonWorkbenchBatchExecutor.planNewOutput(
                selected, confirmed.amount(), stocks.available(), DysonWorkbenchPatterns.loader(player.level(), grid));
        if (!latest.inputDebits().equals(confirmed.plan().inputDebits())
                || !latest.finalOutputs().equals(confirmed.plan().finalOutputs())) {
            publish("selection", "stale", 0, 1, false, List.of(row(selected, "")));
            return;
        }
        showResult(DysonWorkbenchBatchExecutor.executePrepared(grid, getActionSource(),
                com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.get(player.serverLevel()),
                player.getUUID(), terminalId, confirmed.id(), latest, stocks));
    }

    private void orders(ServerPlayer player, UUID terminalId, int requestedPage) {
        var pending = DysonWorkbenchBatchExecutor.pending(player.serverLevel(), player.getUUID(), terminalId);
        int pages = pages(pending);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        var visible = page(pending, page);
        orders = visible.stream().map(request -> request.id()).toList();
        options = List.of();
        preview = null;
        publish("orders", pending.isEmpty() ? "no_orders" : "orders", page, pages, false, visible.stream()
                .map(request -> new Row(request.output().toString(), display(request.requested()) + "  ·  "
                        + request.state().name())).toList());
    }

    private void showResult(DysonWorkbenchBatchExecutor.Result result) {
        var rows = result.requestId() == null ? List.<Row>of() : List.of(new Row("", result.remaining()));
        publish("result", result.status(), 0, 1, false, rows);
    }

    private void publish(String view, String status, int page, int pages, boolean ready, List<Row> rows) {
        publish(view, status, page, pages, ready, rows, null);
    }

    private void publish(String view, String status, int page, int pages, boolean ready, List<Row> rows,
                         DysonBatchMenuData.Request request) {
        snapshot = UUID.randomUUID().toString();
        workbenchData = GSON.toJson(new DysonBatchMenuData(view, snapshot, status, page, pages, ready, rows, request));
    }

    private static Row row(AEItemKey key, String text) {
        return new Row(BatchItemIdentity.token(key).toString(), text);
    }

    private static String display(CraftingQuantity amount) {
        return NumberUtils.getCompactCraftingAmount(amount.toFluxValue());
    }

    private static int pages(List<?> rows) {
        return Math.max(1, (rows.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
    }

    private static <T> List<T> page(List<T> rows, int page) {
        int start = page * ROWS_PER_PAGE;
        return rows.subList(start, Math.min(start + ROWS_PER_PAGE, rows.size()));
    }

    private record Preview(UUID id, IGrid grid, CraftingQuantity amount, int tick,
                           CompiledWorkbenchPlan<AEItemKey> plan, List<Row> rows, DysonBatchMenuData.Request request) {
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (getPlayer().tickCount % 10 == 0) {
            exactAmountSignature = AE2ExactAmountSync.synchronize(this, exactAmountSignature);
        }
    }
}

