package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;

final class DysonPatternEncodingMenus {
    private DysonPatternEncodingMenus() {
    }

    static MenuType<DysonPatternEncodingMenu> createMenuType() {
        return IForgeMenuType.create((id, inventory, buffer) -> {
            var locator = MenuLocators.readFromPacket(buffer);
            boolean returned = buffer.readBoolean();
            var part = locator.locate(inventory.player, DysonPatternEncodingTerminalPart.class);
            if (part == null) throw new IllegalStateException("Dyson encoding terminal host was not found");
            var menu = new DysonPatternEncodingMenu(AE2Integration.DYSON_PATTERN_ENCODING_MENU.get(),
                    id, inventory, part);
            menu.setLocator(locator);
            menu.setReturnedFromSubScreen(returned);
            return menu;
        });
    }

    static void registerOpener() {
        MenuOpener.addOpener(AE2Integration.DYSON_PATTERN_ENCODING_MENU.get(), (player, locator, returned) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) return false;
            var part = locator.locate(serverPlayer, DysonPatternEncodingTerminalPart.class);
            if (part == null) return false;
            Component title = part.hasCustomName() ? part.getCustomName() : Component.empty();
            NetworkHooks.openScreen(serverPlayer, new SimpleMenuProvider((id, inventory, ignored) -> {
                var menu = new DysonPatternEncodingMenu(AE2Integration.DYSON_PATTERN_ENCODING_MENU.get(),
                        id, inventory, part);
                menu.setLocator(locator);
                menu.setReturnedFromSubScreen(returned);
                return menu;
            }, title), buffer -> {
                MenuLocators.writeToPacket(buffer, locator);
                buffer.writeBoolean(returned);
            });
            return true;
        });
    }
}
