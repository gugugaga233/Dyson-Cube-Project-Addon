package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeart;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeartRewardPlanCodec;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;

/**
 * 客户端 → 服务端：寰宇之心手动结算
 *
 * The semicolon-separated allocation is applied only after the player clicks Settle.
 */
public class ServerboundCosmicHeartRewardPacket extends Message {
    public String rewardPlan;

    public ServerboundCosmicHeartRewardPacket() {
        this.rewardPlan = "";
    }

    public ServerboundCosmicHeartRewardPacket(String rewardPlan) {
        this.rewardPlan = rewardPlan;
    }

    @Override
    protected void handleMessage(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.getSender();
            DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(player.level());
            if (data == null) {
                DysonCubeProject.endCosmicHeartSelection(player);
                return;
            }

            CosmicHeart heart = data.getCosmicHeart();
            if (!heart.isComplete()) {
                DysonCubeProject.endCosmicHeartSelection(player);
                return;
            }

            AbsoluteInteger[] counts = parsePlan(
                    rewardPlan, CosmicHeart.RuleModification.values().length,
                    heart.getBatchCountExact());
            if (counts == null || !heart.setRewardPlan(counts)) {
                DysonCubeProject.endCosmicHeartSelection(player);
                player.displayClientMessage(
                        Component.translatable("message.dysoncubeproject.cosmic_heart.reward_invalid"),
                        true);
                return;
            }

            String required = heart.getBatchCountDisplay();
            AbsoluteInteger[] claimed = heart.claimPlannedRewardBatch();
            AbsoluteInteger claimedCount = new AbsoluteInteger();
            for (AbsoluteInteger count : claimed) FluxMath8.addInPlace(claimedCount, count);
            if (claimedCount.isZero()) {
                DysonCubeProject.endCosmicHeartSelection(player);
                player.displayClientMessage(
                        Component.translatable("message.dysoncubeproject.cosmic_heart.reward_invalid"),
                        true);
                return;
            }
            data.applyCosmicHeartRewardBatch(claimed);
            DysonCubeProject.endCosmicHeartSelection(player);
            player.displayClientMessage(Component.translatable(
                    "message.dysoncubeproject.cosmic_heart.reward_batch_saved",
                    required, heart.getPlannedRewardCountDisplay()), true);
            data.setDirty();
        });
    }

    private static AbsoluteInteger[] parsePlan(String serialized, int size,
                                               AbsoluteInteger exactBatchCount) {
        return CosmicHeartRewardPlanCodec.parse(serialized, size, exactBatchCount);
    }
}

