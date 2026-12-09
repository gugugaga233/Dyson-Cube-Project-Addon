package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.util.DimensionalBlockPos;
import appeng.core.definitions.AEItems;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.parts.encoding.EncodingMode;
import appeng.util.Platform;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

public final class DysonPatternEncodingMenu extends PatternEncodingTermMenu {
    private final DysonPatternEncodingTerminalPart terminal;

    public DysonPatternEncodingMenu(MenuType<?> type, int id, Inventory inventory,
                                     DysonPatternEncodingTerminalPart terminal) {
        super(type, id, inventory, terminal, true);
        this.terminal = terminal;
    }

    @Override
    public void encode() {
        if (isClientSide()) {
            sendClientAction("encode");
            return;
        }
        if (!(getPlayer() instanceof ServerPlayer player) || player.containerMenu != this || !isValidMenu()
                || !stillValid(player) || !canInteractWithGrid() || terminal.getBlockEntity() == null
                || !Platform.hasPermissions(new DimensionalBlockPos(terminal.getBlockEntity()), player)) return;
        var level = player.serverLevel();
        var logic = terminal.getLogic();
        if (logic.getMode() != EncodingMode.CRAFTING) {
            report(player, "invalid_recipe");
            return;
        }
        ItemStack[] slots = new ItemStack[9];
        var inputs = logic.getEncodedInputInv();
        for (int slot = 0; slot < slots.length; slot++) {
            var entry = inputs.getStack(slot);
            if (entry == null) {
                slots[slot] = ItemStack.EMPTY;
            } else if (entry.amount() == 1 && entry.what() instanceof appeng.api.stacks.AEItemKey key) {
                slots[slot] = key.toStack();
            } else {
                report(player, "invalid_recipe");
                return;
            }
        }
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,
                DysonWorkbenchPatterns.craftingGrid(slots), level).orElse(null);
        var proof = DysonWorkbenchPatterns.encode(recipe, slots, level.registryAccess(), level);
        if (proof == null) {
            report(player, "invalid_recipe");
            return;
        }
        var output = logic.getEncodedPatternInv();
        ItemStack previous = output.getStackInSlot(0);
        if (!previous.isEmpty() && !previous.is(AE2Integration.DYSON_PATTERN.get())) {
            report(player, "encoding_blocked");
            return;
        }
        if (previous.isEmpty()) {
            var blank = logic.getBlankPatternInv();
            if (!blank.getStackInSlot(0).is(AEItems.BLANK_PATTERN.asItem())
                    || blank.extractItem(0, 1, false).isEmpty()) {
                report(player, "encoding_blocked");
                return;
            }
        }
        ItemStack pattern = new ItemStack(AE2Integration.DYSON_PATTERN.get());
        pattern.setTag(proof);
        output.setItemDirect(0, pattern);
        terminal.markForSave();
        broadcastChanges();
    }

    private static void report(ServerPlayer player, String suffix) {
        player.displayClientMessage(Component.translatable(
                "gui.dysoncubeproject_addon.dyson_pattern." + suffix), false);
    }
}
