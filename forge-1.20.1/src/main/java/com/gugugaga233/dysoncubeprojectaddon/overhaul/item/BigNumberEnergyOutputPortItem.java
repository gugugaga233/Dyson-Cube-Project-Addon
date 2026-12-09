package com.gugugaga233.dysoncubeprojectaddon.overhaul.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;

import java.util.List;

public class BigNumberEnergyOutputPortItem extends BlockItem {
    public BigNumberEnergyOutputPortItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level context,
                                List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable(
                "tooltip.dysoncubeproject.bignumber_energy_output_port.placement")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
