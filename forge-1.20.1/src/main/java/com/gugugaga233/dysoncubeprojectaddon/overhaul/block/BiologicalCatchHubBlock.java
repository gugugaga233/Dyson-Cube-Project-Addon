package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public final class BiologicalCatchHubBlock extends Block implements EntityBlock {

    public BiologicalCatchHubBlock(BlockBehaviour.Properties properties) { super(properties); }


    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BiologicalCatchHubBlockEntity(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                                      LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer != null
                && level.getBlockEntity(pos) instanceof BiologicalCatchHubBlockEntity hub) {
            if (hub.ownerUuid() == null) hub.setOwner(placer.getUUID());
        }
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,
                                                                              BlockState state,
                                                                              BlockEntityType<T> type) {
        return level.isClientSide ? null : (tickLevel, pos, tickState, entity) -> {
            if (entity instanceof BiologicalCatchHubBlockEntity hub) hub.tick();
        };
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        return interact(level, pos, player, player.getItemInHand(hand)) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    private boolean interact(Level level, BlockPos pos, Player player, ItemStack stack) {
        if (level.getBlockEntity(pos) instanceof BiologicalCatchHubBlockEntity hub
                && hub.canUse(player)) {
            if (player.isShiftKeyDown()) hub.selectNextTarget();
            else hub.selectTargetFromEgg(stack);
            hub.openGui(player);
            return true;
        }
        return false;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos,
                                   BlockState newState, boolean moving) {
        if (state.is(newState.getBlock())) return;
        if (level.getBlockEntity(pos) instanceof BiologicalCatchHubBlockEntity hub) {
            hub.releaseOwnership();
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof BiologicalCatchHubBlockEntity hub) {
            return List.of(BiologicalHubPersistence.portableStack(this, hub));
        }
        return super.getDrops(state, builder);
    }

    @Override public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && (player.isCreative() || !state.canHarvestBlock(level, pos, player))
                && level.getBlockEntity(pos) instanceof BiologicalCatchHubBlockEntity hub) {
            popResource(level, pos, BiologicalHubPersistence.portableStack(this, hub));
        }
        super.playerWillDestroy(level, pos, state, player);
    }
}
