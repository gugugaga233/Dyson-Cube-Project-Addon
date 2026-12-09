package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalJointControllerBlockEntity;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public final class ServerboundBiologicalHubPacket extends Message {
    private static final long serialVersionUID = 1L;

    public long blockPos;
    public String action;
    public String targetId;
    public long requestId;
    public int selectionIndex;

    public ServerboundBiologicalHubPacket() {
        this(0L, "refresh", "", 0L);
    }

    public ServerboundBiologicalHubPacket(long blockPos, String action, String targetId) {
        this(blockPos, action, targetId, 0L);
    }

    public ServerboundBiologicalHubPacket(long blockPos, String action, String targetId, long requestId) {
        this(blockPos, action, targetId, requestId, -1);
    }

    public ServerboundBiologicalHubPacket(long blockPos, String action, String targetId,
                                           long requestId, int selectionIndex) {
        this.blockPos = blockPos;
        this.action = action;
        this.targetId = targetId;
        this.requestId = requestId;
        this.selectionIndex = selectionIndex;
    }

    @Override
    protected void handleMessage(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;
            BlockPos pos = BlockPos.of(blockPos);
            if (player.blockPosition().distSqr(pos) > 64.0 || !player.level().hasChunkAt(pos)
                    || action == null || action.length() > 64 || targetId == null || targetId.length() > 512) return;
            if (player.level().getBlockEntity(pos) instanceof BiologicalJointControllerBlockEntity controller
                    && controller.canUse(player)) {
                controller.handleAction(player, action, targetId, selectionIndex);
                controller.sendSnapshot(player, requestId);
                return;
            }
            if (player.level().getBlockEntity(pos) instanceof BiologicalCatchHubBlockEntity hub
                    && hub.canUse(player)) {
                if ("select".equals(action)) {
                    ResourceLocation id = ResourceLocation.tryParse(targetId);
                    if (id != null) hub.selectTarget(id);
                } else if ("next".equals(action)) hub.selectNextTarget();
                else if ("toggle".equals(action)) hub.toggleRunning();
                else if ("ascension".equals(action)) hub.setAscensionEnabled(!hub.ascensionEnabled());
                else if (action != null && action.startsWith("upgrade_")) hub.purchaseUpgrade(action.substring(8));
                else if ("take_output".equals(action)) hub.takeOutput(player);
                else if ("leave_joint".equals(action) && canLeaveJoint(player, hub)) {
                    hub.bindJointController(null);
                }
                hub.sendSnapshot(player, requestId);
            } else if (player.level().getBlockEntity(pos) instanceof BiologicalProcessingHubBlockEntity hub
                    && hub.canUse(player)) {
                if ("toggle".equals(action)) hub.toggleRunning();
                else if ("ascension".equals(action)) hub.setAscensionEnabled(!hub.ascensionEnabled());
                else if (action != null && action.startsWith("upgrade_")) hub.purchaseUpgrade(action.substring(8));
                else if ("select_output".equals(action)) {
                    ResourceLocation expectedTarget = ResourceLocation.tryParse(targetId);
                    if (expectedTarget != null) hub.selectOutput(expectedTarget, selectionIndex);
                }
                else if ("take_output".equals(action)) hub.takeOutput(player);
                else if ("leave_joint".equals(action) && canLeaveJoint(player, hub)) {
                    hub.bindJointController(null);
                }
                hub.sendSnapshot(player, requestId);
            }
        });
    }

    private static boolean canLeaveJoint(ServerPlayer player, BiologicalHubBlockEntity hub) {
        BlockPos controllerPos = hub.jointControllerPosition();
        if (controllerPos == null || !hub.isActiveHub()) return false;
        if (!player.level().hasChunkAt(controllerPos)) return false;
        if (player.level().getBlockEntity(controllerPos)
                instanceof BiologicalJointControllerBlockEntity controller) {
            return controller.canUse(player) && controller.canCoordinateWith(hub)
                    && (controller.capture() == hub || controller.processor() == hub);
        }
        return player.getUUID().equals(hub.ownerUuid());
    }
}
