package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class DysonPatternItem extends Item {
    public DysonPatternItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable(
                "tooltip.dysoncubeproject_addon.dyson_pattern.provider"));
        var binding = DysonPatternCodec.binding(stack);
        if (binding != null) {
            tooltip.add(Component.translatable(
                    "tooltip.dysoncubeproject_addon.dyson_pattern.recipe", binding.recipeId()));
        }
        var output = DysonPatternCodec.displayOutput(stack);
        if (!output.isEmpty()) {
            tooltip.add(Component.translatable(
                    "tooltip.dysoncubeproject_addon.dyson_pattern.output",
                    output.getHoverName(), output.getCount()));
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(player.getItemInHand(hand));
        ItemStack result = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            result = appeng.core.definitions.AEItems.BLANK_PATTERN.stack(result.getCount());
            player.setItemInHand(hand, result);
        }
        return InteractionResultHolder.sidedSuccess(result, level.isClientSide());
    }
}
