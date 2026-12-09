package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeart;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** 客户端 → 服务端：请求打开待结算的寰宇之心奖励界面。 */
public class ServerboundOpenCosmicHeartRewardPacket extends Message {
    public ServerboundOpenCosmicHeartRewardPacket() {
    }

    @Override
    protected void handleMessage(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;
            DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(player.level());
            if (data == null) return;

            CosmicHeart heart = data.getCosmicHeart();
            if (!heart.isComplete() || heart.getBatchCountExact().isZero()) {
                player.displayClientMessage(
                        Component.translatable("message.dysoncubeproject.cosmic_heart.reward_not_ready"),
                        true);
                return;
            }

            DysonCubeProject.beginCosmicHeartSelection(player);
            DysonCubeProject.sendTo(new ClientboundCosmicHeartRewardPacket(
                    heart.getAppliedRewardCounts(), heart.getBatchCountDisplay()), player);
        });
    }
}
