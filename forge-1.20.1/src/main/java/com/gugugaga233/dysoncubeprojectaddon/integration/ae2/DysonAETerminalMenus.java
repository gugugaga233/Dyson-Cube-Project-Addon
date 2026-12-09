package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocator;
import appeng.menu.locator.MenuLocators;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;

/** AE2 15's locator protocol without registering an addon menu under AE2's namespace. */
final class DysonAETerminalMenus {
    private DysonAETerminalMenus() { }

    static MenuType<DysonAETerminalMenu> createMenuType() {
        return IForgeMenuType.create((id, inventory, buffer) -> {
            MenuLocator locator = MenuLocators.readFromPacket(buffer);
            boolean returned = buffer.readBoolean();
            DysonAETerminalPart part = locator.locate(inventory.player, DysonAETerminalPart.class);
            if (part == null) throw new IllegalStateException("Dyson terminal host was not found");
            DysonAETerminalMenu menu = new DysonAETerminalMenu(
                    AE2Integration.DYSON_AE_TERMINAL_MENU.get(), id, inventory, part);
            menu.setLocator(locator);
            menu.setReturnedFromSubScreen(returned);
            return menu;
        });
    }

    static void registerOpener() {
        MenuOpener.addOpener(AE2Integration.DYSON_AE_TERMINAL_MENU.get(), (player, locator, returned) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) return false;
            DysonAETerminalPart part = locator.locate(player, DysonAETerminalPart.class);
            if (part == null) return false;
            Component title = part.hasCustomName() ? part.getCustomName() : Component.empty();
            NetworkHooks.openScreen(serverPlayer, new SimpleMenuProvider((id, inventory, ignored) -> {
                DysonAETerminalMenu menu = new DysonAETerminalMenu(
                        AE2Integration.DYSON_AE_TERMINAL_MENU.get(), id, inventory, part);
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
