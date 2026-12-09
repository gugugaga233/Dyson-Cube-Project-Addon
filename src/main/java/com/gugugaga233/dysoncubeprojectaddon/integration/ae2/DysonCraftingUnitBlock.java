package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.block.crafting.CraftingUnitBlock;
import appeng.block.crafting.ICraftingUnitType;
import net.minecraft.world.level.block.state.BlockState;

/** AE2 CPU multiblock unit that keeps the official CraftingBlockEntity contract. */
public final class DysonCraftingUnitBlock extends CraftingUnitBlock {
    private final DysonCraftingUnitType dysonType;

    public DysonCraftingUnitBlock(DysonCraftingUnitType type) {
        super(type);
        this.dysonType = type;
    }

    public DysonCraftingUnitType dysonType() {
        return dysonType;
    }

    public static boolean isSymbolicUnit(BlockState state) {
        return state.getBlock() instanceof DysonCraftingUnitBlock;
    }

    public static boolean isSymbolicCraftingUnit(BlockState state) {
        return state.getBlock() instanceof DysonCraftingUnitBlock unit
                && unit.dysonType.isSymbolicCrafting();
    }

    public static boolean isSymbolicParallelUnit(BlockState state) {
        return state.getBlock() instanceof DysonCraftingUnitBlock unit
                && unit.dysonType.isSymbolicParallel();
    }
}
