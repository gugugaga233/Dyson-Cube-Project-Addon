package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.util.DimensionalBlockPos;
import appeng.block.crafting.PatternProviderBlock;
import appeng.util.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

final class DysonPatternProviderBlock extends PatternProviderBlock {
    @Override
    public InteractionResult onActivated(Level level, BlockPos pos, Player player, InteractionHand hand,
                                         ItemStack held, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof DysonPatternProviderBlockEntity provider)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!Platform.hasPermissions(new DimensionalBlockPos(provider), player)) return InteractionResult.FAIL;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.FAIL;
        DysonPatternProviderMenu.open(serverPlayer, provider, Component.translatable(getDescriptionId()));
        return InteractionResult.CONSUME;
    }
}
