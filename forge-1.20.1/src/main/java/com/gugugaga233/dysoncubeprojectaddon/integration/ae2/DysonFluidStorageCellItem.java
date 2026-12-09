package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class DysonFluidStorageCellItem extends DysonCellItem {
    public DysonFluidStorageCellItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context,
                                List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        DysonStorageCellInventory inventory = new DysonStorageCellInventory(
                stack, null, DysonStorageCellInventory.Kind.FLUID);
        tooltip.add(Component.translatable("item.dysoncubeproject.dyson_fluid_storage_cell.types",
                inventory.getStoredTypeCount(), DysonStorageCellInventory.MAX_TYPES)
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.dysoncubeproject.dyson_fluid_storage_cell.total",
                inventory.getTotalDisplay()).withStyle(ChatFormatting.GOLD));
    }
}
