package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.parts.IPartItem;
import appeng.parts.encoding.PatternEncodingTerminalPart;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

public final class DysonPatternEncodingTerminalPart extends PatternEncodingTerminalPart {
    public DysonPatternEncodingTerminalPart(IPartItem<?> partItem) {
        super(partItem);
    }

    @Override
    public MenuType<?> getMenuType(Player player) {
        return AE2Integration.DYSON_PATTERN_ENCODING_MENU.get();
    }
}
