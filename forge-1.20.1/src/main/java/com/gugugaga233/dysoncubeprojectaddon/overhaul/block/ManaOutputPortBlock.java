package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.ManaOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class ManaOutputPortBlock extends Block implements EntityBlock {
    public ManaOutputPortBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ManaOutputPortBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ManaOutputPortBlockEntity port) {
            var hub = port.findHub();
            player.displayClientMessage(hub == null
                    ? Component.translatable("message.dysoncubeproject.mana_output_port.disconnected")
                    : Component.translatable("message.dysoncubeproject.mana_output_port.connected",
                            NumberUtils.getCompactBigNumber(hub.getStoredMana())), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
