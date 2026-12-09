package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.core.definitions.AEItems;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

final class DysonPatternItem extends Item {
    DysonPatternItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!player.isShiftKeyDown()) return super.use(level, player, hand);
        return InteractionResultHolder.sidedSuccess(level.isClientSide ? player.getItemInHand(hand)
                : AEItems.BLANK_PATTERN.stack(), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                 List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.dysoncubeproject_addon.dyson_pattern.provider"));
        var tag = stack.getTag();
        if (tag == null) return;
        ItemStack output = ItemStack.of(tag.getCompound("output"));
        if (!output.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.dysoncubeproject_addon.dyson_pattern.output",
                    output.getHoverName(), output.getCount()));
        }
    }
}
