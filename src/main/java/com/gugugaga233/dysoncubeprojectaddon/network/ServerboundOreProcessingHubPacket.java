package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class ServerboundOreProcessingHubPacket extends Message {
    private static final long serialVersionUID = 1L;

    public long blockPos;
    public String action;
    public int slot;
    public String itemId;
    public String amount;
    public long requestId;

    public ServerboundOreProcessingHubPacket() {
        this(0, "refresh", -1);
    }

    public ServerboundOreProcessingHubPacket(long blockPos, String action, int slot) {
        this(blockPos, action, slot, "", "");
    }

    public ServerboundOreProcessingHubPacket(long blockPos, String action, int slot,
                                             String itemId, String amount) {
        this(blockPos, action, slot, itemId, amount, 0L);
    }

    public ServerboundOreProcessingHubPacket(long blockPos, String action, int slot,
                                             String itemId, String amount, long requestId) {
        this.blockPos = blockPos;
        this.action = action;
        this.slot = slot;
        this.itemId = itemId;
        this.amount = amount;
        this.requestId = requestId;
    }

    @Override
    protected void handleMessage(IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            BlockPos pos = BlockPos.of(blockPos);
            if (action == null || !player.level().hasChunkAt(pos)
                    || player.blockPosition().distSqr(pos) > 64.0
                    || !(player.level().getBlockEntity(pos) instanceof OreProcessingHubBlockEntity hub)
                    || !hub.canUse(player)) {
                return;
            }
            if ("extract".equals(action)) {
                hub.extractSlot(player, slot);
            } else if ("insert_processing_cell".equals(action)) {
                hub.insertProcessingCell(player, slot);
            } else if ("take_processing_cell".equals(action)) {
                hub.takeProcessingCell(player);
            } else if ("set_smelt_rule".equals(action)) {
                hub.configureSmelting(itemId, slot, amount);
            } else if ("set_all_smelt_rules".equals(action) || "set_tag_smelt_rules".equals(action)) {
                boolean allInputs = "set_all_smelt_rules".equals(action);
                int changed = !allInputs && (itemId == null || itemId.isBlank()) ? 0
                        : hub.configureSmeltingGroup(allInputs ? "" : itemId, slot, amount);
                player.displayClientMessage(Component.translatable(
                        "gui.dysoncubeproject.ore_processing.export."
                                + (changed > 0 ? "smelt_bulk_applied" : "smelt_bulk_failed"), changed), false);
                hub.sendSnapshot(player, requestId, changed);
                return;
            } else if ("reset_smelt_count".equals(action)) {
                hub.resetSmeltingCount(itemId);
            } else if ("allocate_evenly".equals(action)) {
                hub.allocateQiEvenly();
            } else if ("allocate_smart".equals(action)) {
                hub.allocateQiSmartly();
            } else if ("buy_replacement_qi".equals(action)) {
                hub.buyReplacementQiPoint(player, amount);
            } else if (action.startsWith("upgrade_")) {
                hub.applyQiUpgrade(action.substring("upgrade_".length()));
            } else if (!"refresh".equals(action)) {
                return;
            }
            hub.sendSnapshot(player, requestId);
        });
    }
}

