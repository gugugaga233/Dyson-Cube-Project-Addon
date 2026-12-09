package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public final class ServerboundOreProcessingHubPacket extends Message {
    private static final long serialVersionUID = 1L;

    public long blockPos;
    public String action;
    public int slot;
    public long revision;
    public long requestId;
    public String value = "";
    public String limit = "";

    public ServerboundOreProcessingHubPacket() {
        this(0, "refresh", -1);
    }

    public ServerboundOreProcessingHubPacket(long blockPos, String action, int slot) {
        this.blockPos = blockPos;
        this.action = action;
        this.slot = slot;
    }

    public ServerboundOreProcessingHubPacket(long blockPos, String action, int slot, String value, String limit) {
        this(blockPos, action, slot);
        this.value = value;
        this.limit = limit;
    }

    @Override
    protected void handleMessage(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || action == null || value == null || value.length() > 256
                    || limit == null || limit.length() > 256) return;
            BlockPos pos = BlockPos.of(blockPos);
            if (player.blockPosition().distSqr(pos) > 64.0
                    || !player.level().hasChunkAt(pos)
                    || !(player.level().getBlockEntity(pos) instanceof OreProcessingHubBlockEntity hub)
                    || !hub.canUse(player)) {
                return;
            }
            int bulkChanged = -1;
            switch (action) {
                case "extract" -> hub.extractProduct(player, value);
                case "refresh" -> { }
                case "insert_processing_cell" -> hub.insertProcessingCell(player, slot);
                case "take_processing_cell" -> hub.takeProcessingCell(player);
                case "set_smelt_rule" -> {
                    if (!value.isEmpty() && !value.startsWith("#")) hub.configureSmelt(player, value, slot, limit);
                }
                case "set_all_smelt_rules" -> bulkChanged = hub.configureSmelt(player, "", slot, limit);
                case "set_tag_smelt_rules" -> {
                    String tag = value.startsWith("#") ? value : "#" + value;
                    bulkChanged = hub.configureSmelt(player, tag, slot, limit);
                }
                case "reset_smelt_count" -> hub.resetSmeltCount(player, value);
                case "allocate_evenly" -> hub.applyUpgrade(player, "even", revision);
                case "allocate_smart" -> hub.applyUpgrade(player, "smart", revision);
                case "buy_replacement_qi" -> hub.applyUpgrade(player, "buy", revision);
                case "upgrade_parallel", "upgrade_parallel_max", "upgrade_output", "upgrade_output_max",
                        "upgrade_energy", "upgrade_energy_max" -> hub.applyUpgrade(player,
                        action.substring("upgrade_".length()), revision);
                case "buy", "parallel", "parallel_max", "output", "output_max", "energy", "energy_max",
                        "even", "smart" -> hub.applyUpgrade(player, action, revision);
                default -> { return; }
            }
            hub.sendSnapshot(player, requestId, bulkChanged);
        });
    }
}

