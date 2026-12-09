package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenOreProcessingHubPacket;

public final class OreProcessingHubLDLib2Screen extends OreProcessingHubScreen {
    public OreProcessingHubLDLib2Screen(ClientboundOpenOreProcessingHubPacket packet) {
        super(packet.blockPos);
        updateData(packet);
    }
}
