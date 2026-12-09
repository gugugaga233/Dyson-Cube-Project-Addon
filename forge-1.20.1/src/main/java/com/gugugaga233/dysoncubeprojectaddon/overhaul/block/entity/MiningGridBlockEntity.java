package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class MiningGridBlockEntity extends BlockEntity {
    private static final String GRID_DATA = "dysonMiningGrid";
    private static Function<MiningGridBlockEntity, GridBridge> gridFactory = owner -> null;
    private GridBridge gridBridge;
    private CompoundTag savedGrid;

    protected MiningGridBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static void setGridFactory(Function<MiningGridBlockEntity, GridBridge> factory) {
        gridFactory = factory;
    }

    public final GridBridge gridBridge() {
        if (gridBridge == null) {
            gridBridge = gridFactory.apply(this);
            if (gridBridge != null && savedGrid != null) {
                gridBridge.load(savedGrid);
                savedGrid = null;
            }
        }
        return gridBridge;
    }

    protected final void refreshGridStorage() {
        if (gridBridge != null) gridBridge.refreshStorage();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            GridBridge bridge = gridBridge();
            if (bridge != null) bridge.scheduleCreation();
        }
    }

    @Override
    public void onChunkUnloaded() {
        if (gridBridge != null) gridBridge.destroy();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (gridBridge != null) gridBridge.destroy();
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        reviveCaps();
        if (gridBridge != null && level != null && !level.isClientSide) gridBridge.scheduleCreation();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        CompoundTag data = gridBridge == null ? savedGrid : gridBridge.save();
        if (data != null && !data.isEmpty()) tag.put(GRID_DATA, data);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        CompoundTag data = tag.getCompound(GRID_DATA);
        if (gridBridge == null) savedGrid = data;
        else gridBridge.load(data);
    }

    public interface GridBridge {
        void scheduleCreation();

        void destroy();

        void refreshStorage();

        void load(CompoundTag tag);

        CompoundTag save();
    }
}
