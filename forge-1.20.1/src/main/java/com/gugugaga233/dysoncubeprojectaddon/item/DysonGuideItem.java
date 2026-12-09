package com.gugugaga233.dysoncubeprojectaddon.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

public final class DysonGuideItem extends Item {
    private static Runnable clientOpenHandler = () -> { };

    public DysonGuideItem(Properties properties) {
        super(properties);
    }

    public static void setClientOpenHandler(Runnable handler) {
        clientOpenHandler = handler == null ? () -> { } : handler;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            clientOpenHandler.run();
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level context,
                                java.util.List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.translatable("item.dysoncubeproject.dyson_guidebook.hint"));
    }
}
