package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.DysonHubBlockEntity;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public class ServerboundDysonHubPacket extends Message {
    public long blockPos;
    public String action;
    public String value;

    public ServerboundDysonHubPacket() {
        this(0L, "energy_source_next", "");
    }

    public ServerboundDysonHubPacket(long blockPos, String action, String value) {
        this.blockPos = blockPos;
        this.action = action;
        this.value = value;
    }

    @Override
    protected void handleMessage(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            BlockPos pos = BlockPos.of(blockPos);
            if (player.blockPosition().distSqr(pos) > 64.0
                    || !(player.level().getBlockEntity(pos) instanceof DysonHubBlockEntity hub)
                    || !hub.canUse(player)) {
                return;
            }
            if ("energy_source_next".equals(action)) {
                hub.cycleEnergySource();
            } else if ("energy_source".equals(action)) {
                hub.setEnergySource(value);
            } else {
                return;
            }
            hub.openGui(player);
        });
    }
}
