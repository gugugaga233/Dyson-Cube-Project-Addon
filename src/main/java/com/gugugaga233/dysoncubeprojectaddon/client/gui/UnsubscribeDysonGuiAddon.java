package com.gugugaga233.dysoncubeprojectaddon.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientSubscribeSphereMessage;
import com.hrznstudio.titanium.api.client.AssetTypes;
import com.hrznstudio.titanium.client.screen.addon.BasicScreenAddon;
import com.hrznstudio.titanium.client.screen.asset.IAssetProvider;
import com.hrznstudio.titanium.network.Message;
import com.hrznstudio.titanium.util.AssetUtil;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class UnsubscribeDysonGuiAddon extends BasicScreenAddon {
    private int guiX;
    private int guiY;

    public UnsubscribeDysonGuiAddon(int posX, int posY) {
        super(posX, posY);
    }

    @Override
    public int getXSize() {
        return 14;
    }

    @Override
    public int getYSize() {
        return 14;
    }

    @Override
    public void drawForegroundLayer(GuiGraphics guiGraphics, Screen screen, IAssetProvider assets,
                                    int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
    }

    @Override
    public void drawBackgroundLayer(GuiGraphics guiGraphics, Screen screen, IAssetProvider assets,
                                    int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
        int x = guiX + getPosX();
        int y = guiY + getPosY();
        AssetUtil.drawAsset(guiGraphics, screen, assets.getAsset(AssetTypes.BUTTON_SIDENESS_PUSH), x, y);
        this.guiX = guiX;
        this.guiY = guiY;
    }

    @Override
    public List<Component> getTooltipLines() {
        return List.of(Component.translatable("gui.dysoncubeproject.unsubscribe"));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (isMouseOver(mouseX - guiX, mouseY - guiY)) {
            SubscribeDysonGuiAddon.unsubscribeActive();
            DysonCubeProject.NETWORK.sendToServer(
                    (Message) new ClientSubscribeSphereMessage("-"));
            return true;
        }
        return false;
    }
}
