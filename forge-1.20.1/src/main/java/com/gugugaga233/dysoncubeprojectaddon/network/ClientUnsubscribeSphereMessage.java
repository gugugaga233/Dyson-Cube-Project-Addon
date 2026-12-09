package com.gugugaga233.dysoncubeprojectaddon.network;

import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.hrznstudio.titanium.network.Message;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Stops periodic Dyson snapshot delivery when the client closes its viewing screen. */
public class ClientUnsubscribeSphereMessage extends Message {
    public ClientUnsubscribeSphereMessage() {
    }

    @Override
    protected void handleMessage(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(player.level());
                if (data != null) data.unsubscribeFromClientSync(player.getStringUUID());
            }
        });
    }
}
