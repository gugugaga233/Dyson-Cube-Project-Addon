package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;
import sonar.fluxnetworks.api.energy.BigNumber;

public class MiningFluidOutputPortBlockEntity extends BlockEntity {
    private static final String AE2_NODE_TAG = "ae2GridNode";
    private final IFluidHandler outputHandler = new PortFluidHandler();
    private CompoundTag ae2NodeData = new CompoundTag();
    private MiningPortGridBridge ae2GridBridge;
    private final MiningHubLookupCache<CosmicMiningHubBlockEntity> hubCache = new MiningHubLookupCache<>();

    public MiningFluidOutputPortBlockEntity(BlockPos pos, BlockState state) {
        super(OverhaulContent.getMiningFluidOutputPortBEType(), pos, state);
    }

    public IFluidHandler getOutputHandler() {
        return outputHandler;
    }

    public void refreshExternalStorage() {
        invalidateHubCache();
        invalidateCapabilities();
        if (ae2GridBridge != null) ae2GridBridge.refreshStorage();
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
    }

    public void setAE2GridBridge(MiningPortGridBridge bridge) {
        if (bridge == null || ae2GridBridge != null) return;
        ae2GridBridge = bridge;
        bridge.load(ae2NodeData.copy());
        if (level != null && !level.isClientSide) bridge.onLoad();
    }

    public MiningPortGridBridge getAE2GridBridge() {
        return ae2GridBridge;
    }

    public Object getAE2GridNodeHost() {
        return ae2GridBridge == null ? null : ae2GridBridge.capability();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.onLoad();
        else AE2GridBridgeLifecycle.initialize(this);
    }

    @Override
    public void onChunkUnloaded() {
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.setRemoved();
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.clearRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        CompoundTag savedNode = ae2GridBridge == null ? ae2NodeData.copy() : ae2GridBridge.save();
        if (!savedNode.isEmpty()) tag.put(AE2_NODE_TAG, savedNode);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        ae2NodeData = tag.contains(AE2_NODE_TAG, Tag.TAG_COMPOUND)
                ? tag.getCompound(AE2_NODE_TAG).copy() : new CompoundTag();
        if (ae2GridBridge != null) ae2GridBridge.load(ae2NodeData.copy());
    }

    public boolean isConnected() {
        return findHub() != null;
    }

    public CosmicMiningHubBlockEntity findHubForOwner(java.util.UUID ownerUuid) {
        if (level == null) return null;
        return hubCache.get(level.getGameTime(), ownerUuid,
                requestedOwner -> MiningConnectionResolver.findHub(this, requestedOwner));
    }

    private void invalidateHubCache() {
        hubCache.invalidate();
    }

    public String getStoredFluidAmount() {
        CosmicMiningHubBlockEntity hub = findHub();
        return hub == null ? "0" : display(hub.getStoredFluidAmount());
    }

    private static String display(BigNumber amount) {
        return NumberUtils.getCompactBigNumber(amount);
    }

    @Nullable
    public CosmicMiningHubBlockEntity findHub() {
        return findHubForOwner(null);
    }

    @Nullable
    private IFluidHandler findHandler() {
        CosmicMiningHubBlockEntity hub = findHub();
        return hub == null ? null : hub.getOutputFluids();
    }

    private final class PortFluidHandler implements IFluidHandler {
        @Override
        public int getTanks() {
            IFluidHandler handler = findHandler();
            return handler == null ? 0 : handler.getTanks();
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            IFluidHandler handler = findHandler();
            return handler == null || tank < 0 || tank >= handler.getTanks()
                    ? FluidStack.EMPTY : handler.getFluidInTank(tank);
        }

        @Override
        public int getTankCapacity(int tank) {
            IFluidHandler handler = findHandler();
            return handler == null || tank < 0 || tank >= handler.getTanks() ? 0 : handler.getTankCapacity(tank);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return false;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return 0;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            IFluidHandler handler = findHandler();
            return handler == null || resource.isEmpty() ? FluidStack.EMPTY : handler.drain(resource, action);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            IFluidHandler handler = findHandler();
            return handler == null || maxDrain <= 0 ? FluidStack.EMPTY : handler.drain(maxDrain, action);
        }
    }
}

