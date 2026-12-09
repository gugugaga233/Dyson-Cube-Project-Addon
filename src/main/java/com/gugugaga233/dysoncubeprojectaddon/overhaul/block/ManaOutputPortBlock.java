package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.ManaOutputPortBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class ManaOutputPortBlock extends Block implements EntityBlock {
    public static final MapCodec<ManaOutputPortBlock> CODEC = simpleCodec(ManaOutputPortBlock::new);

    public ManaOutputPortBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ManaOutputPortBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                BlockHitResult hitResult) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ManaOutputPortBlockEntity port) {
            player.displayClientMessage(Component.translatable(
                    port.isConnected() ? "message.dysoncubeproject.mana_output_port.connected"
                            : "message.dysoncubeproject.mana_output_port.disconnected",
                    port.getManaDisplay()), true);
        }
        return InteractionResult.SUCCESS;
    }
}
