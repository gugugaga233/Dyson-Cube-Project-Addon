package com.gugugaga233.dysoncubeprojectaddon.client;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.StarData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DCPSettingsScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DysonGuideScreen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DysonHubScreen;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.SubscribeDysonGuiAddon;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render.StarTextureManager;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class DCPUiBridge {
    private static final Logger LOGGER = LogUtils.getLogger();

    private DCPUiBridge() {
    }

    public static void openGuide() {
        if (!openLdLib2Screen(
                "com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DysonGuideLDLib2Screen",
                new Class<?>[0], new Object[0])) {
            Minecraft.getInstance().setScreen(new DysonGuideScreen());
        }
    }

    public static void openDysonHub(ClientboundOpenDysonHubPacket packet) {
        if (Minecraft.getInstance().screen != null) {
            SubscribeDysonGuiAddon.preserveSubscriptionOnNextClose();
        }
        if (openLdLib2Screen(
                "com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DysonHubLDLib2Screen",
                new Class<?>[]{ClientboundOpenDysonHubPacket.class}, new Object[]{packet})) {
            SubscribeDysonGuiAddon.markRealtimeSubscriptionActive();
            return;
        }
        StarData star = StarData.deserializeFromString(packet.serializedStar);
        DysonHubScreen screen = new DysonHubScreen();
        screen.updateData(
                star,
                packet.totalPower,
                packet.totalWrappedExact,
                packet.hierarchyLevel,
                packet.hierarchyBatchDisplay,
                packet.hierarchyNextThresholdDisplay,
                packet.hierarchyBatchCapped,
                packet.universeAwakened,
                packet.darkMatterResonanceExact,
                packet.cosmicHeartActive,
                packet.cosmicHeartProgress,
                packet.cosmicHeartComplete,
                packet.cosmicHeartBatchDisplay,
                packet.queuedCosmicHeartDisplay,
                packet.cosmicHeartBeamDisplay,
                packet.cosmicHeartSailDisplay,
                packet.powerDisplay,
                packet.storedEnergyDisplay,
                packet.powerCalculation,
                packet.storedEnergyCalculation,
                StarTextureManager.getTexture(star));
        Minecraft.getInstance().setScreen(screen);
        SubscribeDysonGuiAddon.markRealtimeSubscriptionActive();
    }

    public static void refreshOpenDysonHub() {
        Minecraft minecraft = Minecraft.getInstance();
        Screen current = minecraft.screen;
        if (current == null) return;

        if ("com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DysonHubLDLib2Screen"
                .equals(current.getClass().getName())) {
            try {
                Class<?> screenClass = current.getClass();
                screenClass.getMethod("refreshOpenFromClientSnapshot").invoke(null);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
                LOGGER.warn("LDLib2 Dyson Hub refresh failed", exception);
            }
            return;
        }
        if (current instanceof DysonHubScreen screen) {
            screen.refreshFromClientSnapshot();
        }
    }

    public static void setScreenPreservingDysonSync(Screen screen) {
        SubscribeDysonGuiAddon.preserveSubscriptionOnNextClose();
        Minecraft.getInstance().setScreen(screen);
    }

    public static void openSettings(@Nullable Screen parent) {
        if (!openLdLib2Screen(
                "com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DCPSettingsLDLib2Screen",
                new Class<?>[]{Screen.class}, new Object[]{parent})) {
            Minecraft.getInstance().setScreen(new DCPSettingsScreen(parent));
        }
    }

    private static boolean openLdLib2Screen(String className, Class<?>[] parameterTypes,
                                            Object[] arguments) {
        // These page trees have a bundled Forge 1.20.1 backend; no LDLib2
        // runtime is required to reach their original controls and scrollers.
        try {
            Class<?> screenClass = Class.forName(className);
            Object value = screenClass.getConstructor(parameterTypes).newInstance(arguments);
            if (!(value instanceof Screen screen)) return false;
            Minecraft.getInstance().setScreen(screen);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            LOGGER.warn("Modular UI failed to open {}; using native fallback UI.",
                    className, exception);
            return false;
        }
    }
}
