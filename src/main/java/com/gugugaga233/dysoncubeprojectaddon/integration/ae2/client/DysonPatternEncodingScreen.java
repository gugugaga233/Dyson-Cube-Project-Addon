package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.client.gui.style.ScreenStyle;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternEncodingMenu;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonPatternScreenAccessor;
import appeng.parts.encoding.EncodingMode;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class DysonPatternEncodingScreen extends PatternEncodingTermScreen<DysonPatternEncodingMenu> {
    public DysonPatternEncodingScreen(DysonPatternEncodingMenu menu, Inventory inventory,
                                      Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        var tabs = ((DysonPatternScreenAccessor) (Object) this).dcpAddon$getModeTabs();
        for (EncodingMode mode : new EncodingMode[]{EncodingMode.SMITHING_TABLE, EncodingMode.STONECUTTING}) {
            tabs.get(mode).visible = false;
            tabs.get(mode).active = false;
        }
    }
}
