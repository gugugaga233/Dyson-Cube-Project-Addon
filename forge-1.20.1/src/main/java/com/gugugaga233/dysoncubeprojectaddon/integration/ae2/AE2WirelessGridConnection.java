package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGridNode;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

interface AE2WirelessGridConnection extends IGridTickable {
    boolean connectWireless(IGridNode target);

    boolean hasWirelessConnection();

    void disconnectWireless();

    @Override
    default TickingRequest getTickingRequest(IGridNode node) {
        return new TickingRequest(10, 10, false, false);
    }

    @Override
    default TickRateModulation tickingRequest(IGridNode node, int ticksSinceLastCall) {
        if (node.getOwner() instanceof BlockEntity owner
                && owner.getLevel() instanceof ServerLevel level
                && !owner.isRemoved()) {
            AE2WirelessTargetResolver.resolveNetwork(level, owner.getBlockPos());
        }
        return TickRateModulation.SAME;
    }
}
