package com.gugugaga233.dysoncubeprojectaddon.client;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientPacketDispatcher;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundCosmicMiningHubSnapshotPartPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.CosmicMiningHubSnapshotProtocol;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.DysonSphereSyncMessage;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.StarData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.CosmicHeartRewardScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.CosmicMiningHubScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.CosmicMiningHubSnapshotClientState;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.CosmicMiningAE2Screen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.OreProcessingHubScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.PrimordialQiChoiceScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.BiologicalHubScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render.StarTextureManager;
import com.gugugaga233.dysoncubeprojectaddon.world.ClientDysonSphere;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import net.minecraft.client.Minecraft;

/** Client-only implementations for common clientbound packet payloads. */
public final class ClientPacketHandlers {
    private static Object miningHubConnection;
    private static CosmicMiningHubSnapshotClientState openingMiningHub;
    private static long newestMiningHubSnapshotId;

    private ClientPacketHandlers() {
    }

    public static void register() {
        ClientPacketDispatcher.setDysonHubHandler(ClientPacketHandlers::openDysonHub);
        ClientPacketDispatcher.setMiningHubHandler(ClientPacketHandlers::receiveMiningHubSnapshotPart);
        ClientPacketDispatcher.setProcessingHubHandler(ClientPacketHandlers::openProcessingHub);
        ClientPacketDispatcher.setBiologicalHubHandler(ClientPacketHandlers::openBiologicalHub);
        ClientPacketDispatcher.setCosmicHeartRewardHandler(
                packet -> Minecraft.getInstance().setScreen(
                        new CosmicHeartRewardScreen(packet.appliedCounts, packet.requiredChoices)));
        ClientPacketDispatcher.setPrimordialQiChoiceHandler(packet ->
                Minecraft.getInstance().setScreen(new PrimordialQiChoiceScreen(packet.qiCount)));
        ClientPacketDispatcher.setDysonSphereSyncHandler(ClientPacketHandlers::syncDysonSphere);
    }

    private static void openDysonHub(ClientboundOpenDysonHubPacket packet) {
        ClientDysonSphere.rememberHubPacket(packet);
        DCPUiBridge.openDysonHub(packet);
    }

    private static void receiveMiningHubSnapshotPart(ClientboundCosmicMiningHubSnapshotPartPacket part) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!CosmicMiningHubSnapshotProtocol.isValidPart(part) || minecraft.level == null
                || !minecraft.level.dimension().location().toString().equals(part.dimension)) return;
        if (miningHubConnection != minecraft.getConnection()) {
            miningHubConnection = minecraft.getConnection();
            openingMiningHub = null;
            newestMiningHubSnapshotId = 0L;
        }
        if (minecraft.screen instanceof CosmicMiningAE2Screen screen) {
            if (screen.getBlockPos() == part.blockPos) {
                screen.acceptSnapshotPart(part);
                newestMiningHubSnapshotId = Math.max(newestMiningHubSnapshotId,
                        screen.getSnapshotState().newestSnapshotId());
            }
            return;
        }
        if (minecraft.screen instanceof CosmicMiningHubScreen screen) {
            if (screen.getBlockPos() == part.blockPos) {
                screen.acceptSnapshotPart(part);
                newestMiningHubSnapshotId = Math.max(newestMiningHubSnapshotId,
                        screen.getSnapshotState().newestSnapshotId());
            }
            return;
        }
        if (part.requestId != 0L) return;
        if (openingMiningHub == null || !openingMiningHub.matches(part.dimension, part.blockPos)) {
            if (part.snapshotId <= newestMiningHubSnapshotId) return;
            openingMiningHub = new CosmicMiningHubSnapshotClientState(
                    part.dimension, part.blockPos, newestMiningHubSnapshotId);
        }
        ClientboundOpenCosmicMiningHubPacket snapshot = openingMiningHub.accept(part);
        newestMiningHubSnapshotId = Math.max(newestMiningHubSnapshotId,
                openingMiningHub.newestSnapshotId());
        if (snapshot == null) return;
        CosmicMiningHubScreen screen = new CosmicMiningHubScreen(part.blockPos, openingMiningHub);
        screen.updateData(snapshot);
        openingMiningHub = null;
        minecraft.setScreen(screen);
    }

    private static void openProcessingHub(ClientboundOpenOreProcessingHubPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof OreProcessingHubScreen screen
                && screen.getBlockPos() == packet.blockPos) {
            screen.updateData(packet);
            return;
        }
        DCPUiBridge.openOreProcessingHub(packet);
    }

    private static void openBiologicalHub(ClientboundOpenBiologicalHubPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof BiologicalHubScreen screen && screen.getBlockPos() == packet.blockPos) {
            screen.updateData(packet);
            return;
        }
        BiologicalHubScreen screen = new BiologicalHubScreen(packet.blockPos, packet.processing);
        screen.updateData(packet);
        minecraft.setScreen(screen);
    }

    private static void syncDysonSphere(DysonSphereSyncMessage packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        ClientDysonSphere.DYSON_SPHERE_PROGRESS = DysonSphereProgressSavedData.load(
                minecraft.level.registryAccess(), packet.tag);
        DCPUiBridge.refreshOpenDysonHub();
    }
}

