package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.util.DimensionalBlockPos;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.parts.encoding.EncodingMode;
import appeng.util.Platform;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

public final class DysonPatternEncodingMenu extends PatternEncodingTermMenu {
    private static final String SELECT_RECIPE = "dysonSelectRecipe";
    private final DysonPatternEncodingTerminalPart terminal;

    public DysonPatternEncodingMenu(MenuType<?> type, int id, Inventory inventory,
                                     DysonPatternEncodingTerminalPart terminal) {
        super(type, id, inventory, terminal, true);
        this.terminal = terminal;
        registerClientAction(SELECT_RECIPE, String.class, this::acceptRecipeSelection);
    }

    @Override
    public void encode() {
        if (isClientSide()) {
            sendClientAction("encode");
            return;
        }
        if (!(getPlayer() instanceof ServerPlayer player) || !canEncode(player)) return;
        ItemStack encoded = DysonPatternEncoder.encodeCurrent(
                player.serverLevel(), terminal.getLogic(), AE2Integration.DYSON_PATTERN.get());
        if (encoded.isEmpty()) {
            player.displayClientMessage(Component.translatable(
                    "gui.dysoncubeproject_addon.dyson_pattern.invalid_recipe"), false);
            return;
        }
        var logic = terminal.getLogic();
        if (DysonPatternEncoder.commitEncoding(player.serverLevel(), logic, encoded)) {
            broadcastChanges();
        } else {
            player.displayClientMessage(Component.translatable(
                    "gui.dysoncubeproject_addon.dyson_pattern.encoding_blocked"), false);
        }
    }

    public void selectRecipeForEncoding(ResourceLocation recipeId, List<ItemStack> selectedInputs) {
        if (!isClientSide()) return;
        String payload = DysonPatternRecipeSelection.encode(getPlayer().level(), recipeId, selectedInputs);
        if (payload != null) sendClientAction(SELECT_RECIPE, payload);
    }

    private void acceptRecipeSelection(String payload) {
        if (!(getPlayer() instanceof ServerPlayer player) || !canEncode(player)) return;
        var selection = DysonPatternRecipeSelection.decode(player.serverLevel(), payload);
        if (selection == null || !DysonPatternEncoder.selectRecipe(player.serverLevel(), terminal.getLogic(),
                selection.recipeId(), selection.inputs(), AE2Integration.DYSON_PATTERN.get())) {
            player.displayClientMessage(Component.translatable(
                    "gui.dysoncubeproject_addon.dyson_pattern.invalid_recipe"), false);
            return;
        }
        broadcastChanges();
    }

    @Override
    public void setMode(EncodingMode mode) {
        if (mode == EncodingMode.CRAFTING || mode == EncodingMode.PROCESSING) super.setMode(mode);
    }

    private boolean canEncode(ServerPlayer player) {
        return player.containerMenu == this && isValidMenu() && stillValid(player)
                && canInteractWithGrid() && getGridNode() != null && getGridNode().isActive()
                && getGridNode().isOnline() && getHost() == terminal
                && terminal.getBlockEntity() != null
                && Platform.hasPermissions(new DimensionalBlockPos(terminal.getBlockEntity()), player);
    }
}
