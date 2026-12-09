package com.gugugaga233.dysoncubeprojectaddon.client.gui;

import com.hrznstudio.titanium.api.IFactory;
import com.hrznstudio.titanium.api.client.IScreenAddon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.hrznstudio.titanium.client.screen.asset.IAssetProvider;

public final class DCPScreenAddonPolicy {
    private DCPScreenAddonPolicy() {
    }

    public static List<IFactory<? extends IScreenAddon>> replaceOriginalAddons(
            List<IFactory<? extends IScreenAddon>> original) {
        List<IFactory<? extends IScreenAddon>> result = new ArrayList<>(original.size() + 3);
        for (IFactory<? extends IScreenAddon> factory : original) {
            result.add(() -> suppressOriginal(factory.create()));
        }
        return result;
    }

    private static IScreenAddon suppressOriginal(IScreenAddon addon) {
        if (addon == null) return new NoopAddon();
        String name = addon.getClass().getName();
        if (name.equals("com.buuz135.dysoncubeproject.client.gui.DysonProgressGuiAddon")
                || name.equals("com.buuz135.dysoncubeproject.client.gui.SubscribeDysonGuiAddon")
                || name.equals("com.buuz135.dysoncubeproject.client.gui.UnsubscribeDysonGuiAddon")) {
            return new NoopAddon();
        }
        return addon;
    }

    private static final class NoopAddon implements IScreenAddon {
        private boolean focused;

        @Override
        public void drawBackgroundLayer(GuiGraphics graphics, Screen screen, IAssetProvider assets,
                                        int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
        }

        @Override
        public void drawForegroundLayer(GuiGraphics graphics, Screen screen, IAssetProvider assets,
                                        int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
        }

        @Override
        public boolean isFocused() {
            return focused;
        }

        @Override
        public void setFocused(boolean focused) {
            this.focused = focused;
        }

    }
}
