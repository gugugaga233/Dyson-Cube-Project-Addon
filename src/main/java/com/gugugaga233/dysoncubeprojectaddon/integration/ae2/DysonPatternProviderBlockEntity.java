package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.helpers.patternprovider.PatternProviderLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public final class DysonPatternProviderBlockEntity extends PatternProviderBlockEntity {
    public DysonPatternProviderBlockEntity(BlockPos position, BlockState state) {
        super(AE2Integration.DYSON_PATTERN_PROVIDER_BLOCK_ENTITY.get(), position, state);
    }

    @Override
    protected PatternProviderLogic createLogic() {
        return new DysonPatternProviderLogic(getMainNode(), this);
    }

    @Override
    public AEItemKey getTerminalIcon() {
        return AEItemKey.of(AE2Integration.DYSON_PATTERN_PROVIDER_ITEM.get());
    }

    @Override
    public ItemStack getMainMenuIcon() {
        return new ItemStack(AE2Integration.DYSON_PATTERN_PROVIDER_ITEM.get());
    }
}
