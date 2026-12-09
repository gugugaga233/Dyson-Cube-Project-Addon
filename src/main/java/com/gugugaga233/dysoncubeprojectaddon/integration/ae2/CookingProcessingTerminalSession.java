package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

final class CookingProcessingTerminalSession {
    private final CookingProcessingPreviewSession preview = new CookingProcessingPreviewSession();
    private final CookingOrderSession orders = new CookingOrderSession();

    String preview(ServerLevel level, IGrid grid, Player player, UUID terminal, String payload, int tick) {
        if (!available(level, grid, player, terminal)) {
            preview.clear();
            return CookingProcessingPlanPage.error("network");
        }
        if (payload == null || payload.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 300) {
            return CookingProcessingPlanPage.error("invalid");
        }
        String[] fields = payload.split("\\|", -1);
        try {
            if (fields.length != 4 || fields[0].length() != 36
                    || !UUID.fromString(fields[0]).toString().equals(fields[0])
                    || fields[2].length() > BatchQuantityInput.MAX_LENGTH) {
                return CookingProcessingPlanPage.error("invalid");
            }
            var output = BatchItemIdentity.resolve(ResourceLocation.tryParse(fields[1]));
            if (!BatchItemIdentity.isSupportedOutput(output)) return CookingProcessingPlanPage.error("invalid");
            var quantity = BatchQuantityInput.parse(fields[2]);
            int page = Integer.parseInt(fields[3]);
            if (page < 0) return CookingProcessingPlanPage.error("invalid");
            var plan = preview.plan(fields[0], fields[1], fields[2], player.getUUID(), terminal, grid, tick);
            if (plan == null) {
                preview.clear();
                if (page != 0) return CookingProcessingPlanPage.error("stale");
                var choices = CookingProcessingCatalog.find(level, grid, player, output, quantity);
                plan = CookingProcessingPlanPage.from(fields[1], fields[2], choices);
                if (!preview.remember(fields[0], fields[1], fields[2], player.getUUID(), terminal,
                        grid, tick, plan, choices)) return CookingProcessingPlanPage.error("invalid");
            }
            return plan.page(fields[0], page);
        } catch (IllegalArgumentException invalid) {
            preview.clear();
            return CookingProcessingPlanPage.error("invalid");
        }
    }

    DysonCookingProcessingOrders.Result submit(ServerLevel level, IGrid grid, IActionSource source,
                                                OreProcessingOrderJournal journal, Player player,
                                                UUID terminal, String payload, int tick) {
        if (!available(level, grid, player, terminal) || source == null || journal == null) {
            preview.clear();
            return DysonCookingProcessingOrders.Result.rejected("network");
        }
        if (payload == null || payload.length() > BatchItemIdentity.MAX_TOKEN_LENGTH + 400) {
            return DysonCookingProcessingOrders.Result.rejected("invalid");
        }
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 4) return DysonCookingProcessingOrders.Result.rejected("invalid");
        var selected = preview.select(fields[0], fields[1], fields[2], fields[3], player.getUUID(), terminal, grid, tick);
        if (selected == null) return DysonCookingProcessingOrders.Result.rejected("stale");
        preview.clear();
        return DysonCookingProcessingOrders.submit(level, grid, source, journal, player, terminal,
                selected.quote(), selected.pattern());
    }

    String orders(OreProcessingOrderJournal journal, UUID owner, UUID terminal,
                   IGrid grid, int page, int tick) {
        orders.invalidate();
        return orders.page(journal, owner, terminal, grid, page, tick);
    }

    String refreshOrders(OreProcessingOrderJournal journal, UUID owner, UUID terminal, IGrid grid, int tick) {
        return orders.page(journal, owner, terminal, grid, orders.page(), tick);
    }

    boolean ordersOpen() {
        return orders.isOpen();
    }

    void closeOrders() {
        orders.clear();
    }

    DysonCookingProcessingOrders.Result act(ServerLevel level, IGrid grid, IActionSource source,
                                             OreProcessingOrderJournal journal, Player player,
                                             UUID terminal, String payload, int tick) {
        if (!available(level, grid, player, terminal) || journal == null || source == null) {
            clear();
            return DysonCookingProcessingOrders.Result.rejected("network");
        }
        if (payload == null || payload.length() > 90) return DysonCookingProcessingOrders.Result.rejected("invalid");
        String[] fields = payload.split("\\|", -1);
        try {
            if (fields.length != 3 || fields[0].length() != 36 || fields[1].length() != 36
                    || !List.of("resume", "cancel").contains(fields[2])) {
                return DysonCookingProcessingOrders.Result.rejected("invalid");
            }
            UUID id = UUID.fromString(fields[1]);
            if (!id.toString().equals(fields[1])) return DysonCookingProcessingOrders.Result.rejected("invalid");
            var selected = orders.select(fields[0], id, journal, player.getUUID(), terminal, grid, tick);
            if (selected == null) return DysonCookingProcessingOrders.Result.rejected("stale");
            if (fields[2].equals("cancel") && selected.stage() != Stage.PREPARED
                    && selected.stage() != Stage.ACQUIRING) return DysonCookingProcessingOrders.Result.rejected("committed");
            orders.invalidate();
            return fields[2].equals("cancel")
                    ? DysonCookingProcessingOrders.cancel(level, grid, source, journal, player, terminal, id)
                    : DysonCookingProcessingOrders.resume(level, grid, source, journal, player, terminal, id);
        } catch (IllegalArgumentException invalid) {
            return DysonCookingProcessingOrders.Result.rejected("invalid");
        }
    }

    void clear() {
        preview.clear();
        orders.clear();
    }

    private static boolean available(ServerLevel level, IGrid grid, Player player, UUID terminal) {
        return level != null && grid != null && player != null && terminal != null
                && player.level() == level && grid.getEnergyService().isNetworkPowered();
    }
}
