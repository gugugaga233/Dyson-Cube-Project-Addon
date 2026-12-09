package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

public final class DysonCraftingUnitItem extends BlockItem {
    private final DysonCraftingUnitType.Capability capability;

    public DysonCraftingUnitItem(Block block, Properties properties,
                                 DysonCraftingUnitType.Capability capability) {
        super(block, properties);
        this.capability = capability;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (capability == DysonCraftingUnitType.Capability.CRAFTING) {
            tooltip.add(Component.translatable(
                    "tooltip.dysoncubeproject_addon.dyson_crafting_unit.capability",
                    DysonAlephSymbol.create()));
        } else {
            tooltip.add(Component.translatable(
                    "tooltip.dysoncubeproject_addon.dyson_parallel_unit.capability",
                    DysonAlephSymbol.create()));
        }
    }
}
