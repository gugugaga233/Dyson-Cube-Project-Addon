package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public class ServerboundCosmicMiningHubPacket extends Message {
    public long blockPos;
    public String action;
    public String value;
    public int slot;
    public boolean ruleEnabled;
    public boolean hasRuleEnabled;
    public String amount;
    public long requestId;

    public ServerboundCosmicMiningHubPacket() {
        this(0, "refresh", "", -1);
    }

    public ServerboundCosmicMiningHubPacket(long blockPos, String action, String value, int slot) {
        this(blockPos, action, value, slot, "");
    }

    public ServerboundCosmicMiningHubPacket(long blockPos, String action, String value, int slot,
                                            String amount) {
        this(blockPos, action, value, slot, amount, 0L);
    }

    public ServerboundCosmicMiningHubPacket(long blockPos, String action, String value, int slot,
                                            String amount, long requestId) {
        this.blockPos = blockPos;
        this.action = action;
        this.value = value;
        boolean toggleAction = isRuleToggleAction(action);
        this.ruleEnabled = toggleAction && slot == 1;
        this.hasRuleEnabled = toggleAction && (slot == 0 || slot == 1);
        this.slot = toggleAction ? -1 : slot;
        this.amount = amount;
        this.requestId = requestId;
    }

    @Override
    protected void handleMessage(IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            BlockPos pos = BlockPos.of(blockPos);
            if (player.blockPosition().distSqr(pos) > 64.0
                    || !(player.level().getBlockEntity(pos) instanceof CosmicMiningHubBlockEntity hub)
                    || !hub.canUse(player)) {
                return;
            }
            try {
                switch (action) {
                    case "apply" -> hub.setLaserPower(value);
                    case "toggle" -> hub.toggleRunning();
                    case "next" -> {
                        if (!hub.selectNextTarget()) {
                            player.displayClientMessage(Component.translatable(
                                    "gui.dysoncubeproject.cosmic_mining.next_locked"), true);
                        }
                    }
                    case "tier" -> {
                        if (!hub.setStarTier(Integer.parseInt(value))) {
                            player.displayClientMessage(Component.translatable(
                                    "gui.dysoncubeproject.cosmic_mining.tier_locked"), true);
                        }
                    }
                    case "mass" -> {
                        if (!hub.setStarEndMass(value)) {
                            player.displayClientMessage(Component.translatable(
                                    "gui.dysoncubeproject.cosmic_mining.custom_mass_locked"), true);
                        }
                    }
                    case "energy_source" -> hub.setEnergySource(value);
                    case "energy_source_next" -> hub.cycleEnergySource();
                    case "ae2_combine_legacy_conflicts" -> {
                        if (!hub.combineAE2LegacyConflicts()) {
                            player.displayClientMessage(Component.translatable(
                                    "gui.dysoncubeproject.cosmic_mining.ae2.combine_legacy_failed"), true);
                        }
                    }
                    case "ae2_all_item_rules", "ae2_all_fluid_rules" -> {
                        boolean applied = hasRuleEnabled && hub.configureAllAE2Rules(
                                action.equals("ae2_all_fluid_rules"), ruleEnabled, amount);
                        player.displayClientMessage(Component.translatable(
                                "gui.dysoncubeproject.cosmic_mining.ae2."
                                        + (applied ? "apply_all_done" : "apply_all_failed")), true);
                    }
                    case "ae2_cell_mined_item", "ae2_cell_processed_item", "ae2_cell_fluid" -> {
                        var kind = switch (action) {
                            case "ae2_cell_processed_item" ->
                                    com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind.PROCESSED_ITEM;
                            case "ae2_cell_fluid" ->
                                    com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind.FLUID;
                            default ->
                                    com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind.MINED_ITEM;
                        };
                        if (!hub.configureAE2CellTarget(value, kind, amount)) {
                            player.displayClientMessage(Component.translatable(
                                    "gui.dysoncubeproject.cosmic_mining.ae2.cell_unavailable"), true);
                        }
                    }
                    case "ae2_mined_item_rule", "ae2_processed_item_rule", "ae2_fluid_rule" -> {
                        if (!hasRuleEnabled) return;
                        hub.configureAE2Rule(value, ruleKindForAction(action), ruleEnabled, amount);
                    }
                    case "ae2_reset_item" -> hub.resetAE2Count(value, false);
                    case "ae2_reset_processed_item" -> hub.resetAE2Count(value,
                            com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind.PROCESSED_ITEM);
                    case "ae2_reset_fluid" -> hub.resetAE2Count(value, true);
                    case "extract" -> hub.extractSlot(player, slot);
                    case "refresh" -> { }
                    default -> { return; }
                }
            } catch (IllegalArgumentException exception) {
                player.displayClientMessage(Component.translatable(action.equals("mass")
                        ? "gui.dysoncubeproject.cosmic_mining.invalid_custom_mass"
                        : "gui.dysoncubeproject.cosmic_mining.invalid_power"), true);
            }
            hub.sendSnapshot(player, requestId);
        });
    }

    static boolean isRuleToggleAction(String action) {
        if (action == null) return false;
        return switch (action) {
            case "ae2_mined_item_rule", "ae2_processed_item_rule", "ae2_fluid_rule",
                    "ae2_all_item_rules", "ae2_all_fluid_rules" -> true;
            default -> false;
        };
    }

    static OreProcessingExportSettings.Kind ruleKindForAction(String action) {
        if (action == null) return null;
        return switch (action) {
            case "ae2_mined_item_rule" -> OreProcessingExportSettings.Kind.MINED_ITEM;
            case "ae2_processed_item_rule" -> OreProcessingExportSettings.Kind.PROCESSED_ITEM;
            case "ae2_fluid_rule" -> OreProcessingExportSettings.Kind.FLUID;
            default -> null;
        };
    }
}

